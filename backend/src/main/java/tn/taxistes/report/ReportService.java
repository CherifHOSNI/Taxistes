package tn.taxistes.report;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.locationtech.jts.geom.Point;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.account.PublicPseudonyms;
import tn.taxistes.attestation.AttestationResult;
import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.evidence.EvidenceDtos.EvidenceUploadGrant;
import tn.taxistes.evidence.EvidenceService;
import tn.taxistes.geo.AdminAreaLevel;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.geo.AreaLocator;
import tn.taxistes.geo.BoundingBox;
import tn.taxistes.geo.GeoUtils;
import tn.taxistes.geo.LatLon;
import tn.taxistes.geo.Placement;
import tn.taxistes.privacy.PersonalData;
import tn.taxistes.privacy.TextMasker;
import tn.taxistes.report.ReportDtos.AreaStat;
import tn.taxistes.report.ReportDtos.AreaStatsResponse;
import tn.taxistes.report.ReportDtos.CreateReportRequest;
import tn.taxistes.report.ReportDtos.Feature;
import tn.taxistes.report.ReportDtos.FeatureCollection;
import tn.taxistes.report.ReportDtos.HeatmapCell;
import tn.taxistes.report.ReportDtos.HeatmapResponse;
import tn.taxistes.report.ReportDtos.OwnReportDto;
import tn.taxistes.report.ReportDtos.OwnReportPage;
import tn.taxistes.report.ReportDtos.PointGeometry;
import tn.taxistes.report.ReportDtos.ReportCardDto;
import tn.taxistes.report.ReportDtos.ReportCreatedResponse;
import tn.taxistes.report.ReportDtos.ReportFeatureProperties;
import tn.taxistes.report.ReportDtos.ReportLocation;
import tn.taxistes.report.ReportDtos.TaxiReportPage;
import tn.taxistes.security.Hashing;
import tn.taxistes.taxi.PlateNormalizer;
import tn.taxistes.taxi.Taxi;
import tn.taxistes.taxi.TaxiRefDto;
import tn.taxistes.taxi.TaxiService;
import tn.taxistes.taxonomy.IncidentTypeService;
import tn.taxistes.taxonomy.Polarity;
import tn.taxistes.taxonomy.VehicleKind;

@Service
public class ReportService {

	/** Clock skew tolerated on client-supplied timestamps. */
	private static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(5);
	private static final int MAX_INSTALL_ID_LENGTH = 64;

	/** Per-request facts that are not part of the JSON body. */
	public record Context(UUID reporterUserId, String installId, ClientPlatform platform, Locale locale,
			AttestationResult attestation) {
	}

	private final ReportRepository reports;
	private final ReportQueryRepository queries;
	private final AreaLocator locator;
	private final TaxiService taxiService;
	private final IncidentTypeService incidentTypes;
	private final Hashing hashing;
	private final TaxistesProperties props;
	private final PublicPseudonyms pseudonyms;
	private final TextMasker masker;
	private final EvidenceService evidence;

	public ReportService(ReportRepository reports, ReportQueryRepository queries, AreaLocator locator,
			TaxiService taxiService, IncidentTypeService incidentTypes, Hashing hashing, TaxistesProperties props,
			PublicPseudonyms pseudonyms, TextMasker masker, EvidenceService evidence) {
		this.evidence = evidence;
		this.reports = reports;
		this.queries = queries;
		this.locator = locator;
		this.taxiService = taxiService;
		this.incidentTypes = incidentTypes;
		this.hashing = hashing;
		this.props = props;
		this.pseudonyms = pseudonyms;
		this.masker = masker;
	}

	@Transactional
	public ReportCreatedResponse create(CreateReportRequest req, Context ctx) {
		VehicleKind vehicleKind = req.vehicleKind() == null ? VehicleKind.TAXI : req.vehicleKind();
		Polarity polarity = incidentTypes.requireActive(req.incidentType(), vehicleKind);
		if (IncidentTypeService.OTHER.equals(req.incidentType()) && isBlank(req.description())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.otherDescription.required");
		}
		Instant now = Instant.now();
		Instant occurredAt = req.occurredAt() == null ? now : req.occurredAt();
		if (occurredAt.isAfter(now.plus(FUTURE_TOLERANCE))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.occurredAt.future");
		}

		ReportLocation location = req.location();
		LocationMode mode = location == null ? null : location.mode();
		Point stored = mode == null ? null : storedPoint(location);
		Placement placement = mode == null ? Placement.NONE
				: mode == LocationMode.AREA ? locator.of(locator.require(location.areaCode().strip()))
				: locator.locate(stored);

		Optional<String> plate = PlateNormalizer.normalizePlate(req.plate());
		Optional<String> number = PlateNormalizer.normalizeNumber(req.taxiNumber());
		Taxi taxi = taxiService.resolve(plate, number, placement.governorate()).orElse(null);
		if (polarity == Polarity.POSITIVE && taxi == null) {
			// praise only makes sense for a taxi it can be counted on: a plate, or a number with a place
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.positive.taxiRequired");
		}

		String lang = SupportedLocales.contentLocale(ctx.locale());
		// contact data is removed before anything is stored: moderators have no use for it (Phase 8)
		PersonalData.Masked description = masker.mask(trim(req.description()), ctx.locale(),
				Report.DESCRIPTION_LENGTH);
		ReportStatus status = initialStatus(ctx);
		Report report = new Report(ctx.reporterUserId(), installHash(ctx.installId()), taxi,
				trim(req.taxiNumber()), trim(req.plate()), req.incidentType(), description.text(), occurredAt,
				stored, mode, placement, status, lang, ctx.platform(), ctx.attestation(), vehicleKind);
		reports.saveAndFlush(report);
		if (taxi != null) {
			taxiService.countReport(taxi);
		}
		EvidenceUploadGrant upload = evidence.grantFor(report.getId(), ctx.platform(), ctx.attestation()).orElse(null);
		return new ReportCreatedResponse(report.getId(), status, mode, AreaDto.of(placement.area(), lang),
				AreaDto.of(placement.governorate(), lang), report.getCreatedAt(), List.copyOf(description.kinds()),
				upload);
	}

	/**
	 * Only reports from a genuine app go straight to the map (plan §9.10). A CAPTCHA proves little and the
	 * web has no attestation, so those always wait for a moderator. NONE happens only while attestation is
	 * not required (development), where app clients keep the auto-publish behaviour.
	 */
	private ReportStatus initialStatus(Context ctx) {
		boolean trusted = ctx.attestation().isApp()
				|| (ctx.attestation() == AttestationResult.NONE && ctx.platform() != ClientPlatform.WEB);
		return props.reports().autoPublish() && trusted ? ReportStatus.PUBLISHED : ReportStatus.PENDING;
	}

	/**
	 * EXACT keeps the pin, APPROXIMATE is snapped again (never trust the client's snapping), AREA must not
	 * carry coordinates at all: refusing them makes a client bug visible instead of silently storing them.
	 */
	private static Point storedPoint(ReportLocation location) {
		boolean hasPoint = location.point() != null;
		boolean hasArea = !isBlank(location.areaCode());
		if (location.mode() == LocationMode.AREA) {
			if (hasPoint || !hasArea) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "report.location.area");
			}
			return null;
		}
		if (!hasPoint || hasArea) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.location.point");
		}
		Point p = GeoUtils.point(location.point().lon(), location.point().lat());
		return location.mode() == LocationMode.EXACT ? p : GeoUtils.coarsen(p);
	}

	@Transactional(readOnly = true)
	public ReportCardDto card(UUID id, Locale locale) {
		Report r = reports.findById(id)
				.filter(x -> x.getStatus() == ReportStatus.PUBLISHED)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "report.notFound"));
		String lang = SupportedLocales.contentLocale(locale);
		Taxi taxi = r.getTaxi();
		TaxiRefDto taxiRef = taxi != null && taxiService.isVisible(taxi.getId()) ? TaxiRefDto.of(taxi) : null;
		return card(r, lang, queries.reliabilityOf(List.of(r.getId())),
				pseudonyms.of(r.getReporterUserId(), lang).map(name -> Map.of(r.getReporterUserId(), name)).orElse(Map.of()),
				taxiRef);
	}

	/**
	 * The published reports of a taxi, as public cards. A taxi below the visibility threshold answers 404,
	 * like its summary, so the list cannot reveal what the summary hides.
	 *
	 * @param polarity NEGATIVE for problems, POSITIVE for praise, null for both
	 */
	@Transactional(readOnly = true)
	public TaxiReportPage taxiReports(UUID taxiId, Polarity polarity, int page, int size, Locale locale) {
		if (!taxiService.isVisible(taxiId)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "taxi.notFound");
		}
		String lang = SupportedLocales.contentLocale(locale);
		Page<Report> result = reports.findPublishedForTaxi(taxiId,
				polarity == null ? EnumSet.allOf(Polarity.class) : EnumSet.of(polarity), PageRequest.of(page, size));
		Map<UUID, Reliability> reliability = queries.reliabilityOf(result.stream().map(Report::getId).toList());
		Map<UUID, String> authors = pseudonyms.of(result.stream().map(Report::getReporterUserId).toList(), lang);
		return new TaxiReportPage(result.stream()
				.map(r -> card(r, lang, reliability, authors, r.getTaxi() == null ? null : TaxiRefDto.of(r.getTaxi())))
				.toList(), page, size,
				result.getTotalElements());
	}

	private static ReportCardDto card(Report r, String lang, Map<UUID, Reliability> reliability,
			Map<UUID, String> authors, TaxiRefDto taxi) {
		LatLon coarse = r.getLocation() == null ? null
				: new LatLon(GeoUtils.snap(r.getLocation().getY()), GeoUtils.snap(r.getLocation().getX()));
		return new ReportCardDto(r.getId(), r.getIncidentTypeCode(), r.getOccurredAt(),
				AreaDto.of(r.getGovernorate(), lang), AreaDto.of(r.getPlacement().publicArea(), lang), coarse,
				r.getLocationMode(), r.getCreatedAt(), reliability.get(r.getId()),
				r.getReporterUserId() == null ? null : authors.get(r.getReporterUserId()), r.getVehicleKind(), taxi);
	}

	@Transactional(readOnly = true)
	public FeatureCollection mapFeatures(BoundingBox box, Instant since, List<String> types, int limit) {
		List<Feature> features = queries.findPublishedInBox(box, since, types, limit).stream()
				.map(p -> new Feature("Feature", PointGeometry.of(p.lon(), p.lat()),
						new ReportFeatureProperties(p.id(), p.incidentType(), p.occurredAt(), p.governorateCode(), p.mode())))
				.toList();
		return FeatureCollection.of(features);
	}

	@Transactional(readOnly = true)
	public HeatmapResponse heatmap(BoundingBox box, int zoom, Instant since, List<String> types) {
		// one cell = 1/16 of a web-mercator tile at this zoom, never finer than the privacy grid
		double cell = Math.max(GeoUtils.COARSE_GRID_DEG, 360.0 / (Math.pow(2, zoom) * 16));
		List<HeatmapCell> cells = queries.heatmap(box, cell, since, types).stream()
				.map(c -> new HeatmapCell(c.lon(), c.lat(), c.count()))
				.toList();
		return new HeatmapResponse(cell, cells);
	}

	/** Counts per area of one level; AREA reports count in their area and its ancestors. */
	@Transactional(readOnly = true)
	public AreaStatsResponse areaStats(AdminAreaLevel level, BoundingBox box, Instant since, List<String> types,
			Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		List<AreaStat> stats = queries.countByArea(level, box, since, types).stream()
				.map(c -> new AreaStat(c.code(), switch (lang) {
					case "fr" -> c.nameFr();
					case "ar-TN" -> c.nameAr();
					default -> c.nameEn();
				}, c.lat() == null ? null : new LatLon(c.lat(), c.lon()), c.count()))
				.toList();
		return new AreaStatsResponse(level, stats);
	}

	@Transactional(readOnly = true)
	public OwnReportPage ownReports(UUID userId, int page, int size, Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		Page<Report> result = reports.findByReporterUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
		Map<UUID, Reliability> reliability = queries.reliabilityOf(result.stream().map(Report::getId).toList());
		Map<UUID, Integer> files = evidence.countByReport(result.stream().map(Report::getId).toList());
		List<OwnReportDto> items = result.stream().map(r -> new OwnReportDto(r.getId(), r.getIncidentTypeCode(),
				r.getStatus(), r.getOccurredAt(), r.getCreatedAt(), r.getRawTaxiNumber(), r.getRawPlate(),
				r.getOtherDescription(), AreaDto.of(r.getGovernorate(), lang), AreaDto.of(r.getPlacement().area(), lang),
				r.getLocation() == null ? null : new LatLon(r.getLocation().getY(), r.getLocation().getX()),
				r.getLocationMode(), r.isWithdrawable() && withdrawalOpen(r), reliability.get(r.getId()),
				r.getVehicleKind(), files.getOrDefault(r.getId(), 0))).toList();
		return new OwnReportPage(items, page, size, result.getTotalElements());
	}

	/** The author takes a report back: it disappears from the map and from taxi statistics. */
	@Transactional
	public void withdraw(UUID userId, UUID reportId) {
		Report report = reports.findByIdAndReporterUserId(reportId, userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "report.notFound"));
		if (report.getStatus() != ReportStatus.WITHDRAWN && !withdrawalOpen(report)) {
			throw new ApiException(HttpStatus.CONFLICT, "report.withdraw.expired",
					props.reports().withdrawWindow().toDays());
		}
		withdraw(report);
	}

	/** A report can be taken back only during the first days after it was sent (taxistes.reports.withdraw-window). */
	private boolean withdrawalOpen(Report report) {
		return report.getCreatedAt().isAfter(Instant.now().minus(props.reports().withdrawWindow()));
	}

	/**
	 * Used when an account is erased with "withdraw my reports". Reports past the withdrawal window stay
	 * published; the erasure still unlinks them from the account.
	 */
	@Transactional
	public void withdrawAll(UUID userId) {
		reports.findByReporterUserIdAndStatusIn(userId, List.of(ReportStatus.PENDING, ReportStatus.PUBLISHED))
				.stream().filter(this::withdrawalOpen).forEach(this::withdraw);
	}

	/** Account erasure: drops the install hash too, so the unlinked reports can't be tied together again. */
	@Transactional
	public void forgetInstallHashes(UUID userId) {
		reports.forgetInstallHashes(userId);
	}

	private void withdraw(Report report) {
		if (!report.isWithdrawable()) {
			return; // idempotent; moderator decisions (HIDDEN / REMOVED) are not overridden
		}
		report.withdraw();
		if (report.getTaxi() != null) {
			taxiService.uncountReport(report.getTaxi());
		}
	}

	private String installHash(String installId) {
		if (isBlank(installId)) {
			return null;
		}
		String id = installId.strip();
		return hashing.stable(id.length() > MAX_INSTALL_ID_LENGTH ? id.substring(0, MAX_INSTALL_ID_LENGTH) : id);
	}

	private static boolean isBlank(String s) {
		return s == null || s.isBlank();
	}

	private static String trim(String s) {
		return isBlank(s) ? null : s.strip();
	}
}
