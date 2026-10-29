package tn.taxistes.report;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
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

import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.geo.AdminArea;
import tn.taxistes.geo.AdminAreaRepository;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.geo.BoundingBox;
import tn.taxistes.geo.GeoUtils;
import tn.taxistes.report.ReportDtos.CreateReportRequest;
import tn.taxistes.report.ReportDtos.Feature;
import tn.taxistes.report.ReportDtos.FeatureCollection;
import tn.taxistes.report.ReportDtos.HeatmapCell;
import tn.taxistes.report.ReportDtos.HeatmapResponse;
import tn.taxistes.report.ReportDtos.LatLon;
import tn.taxistes.report.ReportDtos.OwnReportDto;
import tn.taxistes.report.ReportDtos.OwnReportPage;
import tn.taxistes.report.ReportDtos.PointGeometry;
import tn.taxistes.report.ReportDtos.ReportCardDto;
import tn.taxistes.report.ReportDtos.ReportCreatedResponse;
import tn.taxistes.security.Hashing;
import tn.taxistes.taxi.PlateNormalizer;
import tn.taxistes.taxi.Taxi;
import tn.taxistes.taxi.TaxiService;
import tn.taxistes.taxonomy.IncidentTypeService;

@Service
public class ReportService {

	/** Clock skew tolerated on client-supplied timestamps. */
	private static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(5);
	private static final int MAX_INSTALL_ID_LENGTH = 64;

	/** Per-request facts that are not part of the JSON body. */
	public record Context(UUID reporterUserId, String installId, ClientPlatform platform, Locale locale) {
	}

	private final ReportRepository reports;
	private final ReportQueryRepository queries;
	private final AdminAreaRepository areas;
	private final TaxiService taxiService;
	private final IncidentTypeService incidentTypes;
	private final Hashing hashing;
	private final TaxistesProperties props;

	public ReportService(ReportRepository reports, ReportQueryRepository queries, AdminAreaRepository areas,
			TaxiService taxiService, IncidentTypeService incidentTypes, Hashing hashing, TaxistesProperties props) {
		this.reports = reports;
		this.queries = queries;
		this.areas = areas;
		this.taxiService = taxiService;
		this.incidentTypes = incidentTypes;
		this.hashing = hashing;
		this.props = props;
	}

	@Transactional
	public ReportCreatedResponse create(CreateReportRequest req, Context ctx) {
		incidentTypes.requireActive(req.incidentType());
		if (IncidentTypeService.OTHER.equals(req.incidentType()) && isBlank(req.description())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.otherDescription.required");
		}
		Instant now = Instant.now();
		Instant occurredAt = req.occurredAt() == null ? now : req.occurredAt();
		if (occurredAt.isAfter(now.plus(FUTURE_TOLERANCE))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.occurredAt.future");
		}

		// Location: derive the governorate server-side, then keep only what the user agreed to share.
		Point stored = null;
		LocationPrecision precision = LocationPrecision.AREA_ONLY;
		AdminArea governorate = null;
		if (req.location() != null) {
			Point exact = GeoUtils.point(req.location().lon(), req.location().lat());
			governorate = areas.findGovernorateContaining(exact.getX(), exact.getY()).orElse(null);
			boolean shareExact = Boolean.TRUE.equals(req.shareExactLocation()); // absent = false
			stored = shareExact ? exact : GeoUtils.coarsen(exact);
			precision = shareExact ? LocationPrecision.EXACT : LocationPrecision.APPROX_100M;
		}
		if (governorate == null && !isBlank(req.governorateCode())) {
			governorate = taxiService.requireGovernorate(req.governorateCode());
		}

		Optional<String> plate = PlateNormalizer.normalizePlate(req.plate());
		Optional<String> number = PlateNormalizer.normalizeNumber(req.taxiNumber());
		Taxi taxi = taxiService.resolve(plate, number, governorate).orElse(null);

		String lang = SupportedLocales.contentLocale(ctx.locale());
		ReportStatus status = props.reports().autoPublish() ? ReportStatus.PUBLISHED : ReportStatus.PENDING;
		Report report = new Report(ctx.reporterUserId(), installHash(ctx.installId()), taxi,
				trim(req.taxiNumber()), trim(req.plate()), req.incidentType(), trim(req.description()), occurredAt,
				stored, precision, governorate, status, lang, ctx.platform());
		reports.save(report);
		if (taxi != null) {
			taxiService.countReport(taxi);
		}
		return new ReportCreatedResponse(report.getId(), status, precision, AreaDto.of(governorate, lang),
				report.getCreatedAt());
	}

	@Transactional(readOnly = true)
	public ReportCardDto card(UUID id, Locale locale) {
		Report r = reports.findById(id)
				.filter(x -> x.getStatus() == ReportStatus.PUBLISHED)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "report.notFound"));
		LatLon coarse = r.getLocation() == null ? null
				: new LatLon(GeoUtils.snap(r.getLocation().getY()), GeoUtils.snap(r.getLocation().getX()));
		return new ReportCardDto(r.getId(), r.getIncidentTypeCode(), r.getOccurredAt(),
				AreaDto.of(r.getGovernorate(), SupportedLocales.contentLocale(locale)), coarse,
				r.getLocationPrecision(), r.getCreatedAt());
	}

	@Transactional(readOnly = true)
	public FeatureCollection mapFeatures(BoundingBox box, Instant since, List<String> types, int limit) {
		List<Feature> features = queries.findPublishedInBox(box, since, types, limit).stream().map(p -> {
			Map<String, Object> properties = new LinkedHashMap<>();
			properties.put("id", p.id());
			properties.put("incidentType", p.incidentType());
			properties.put("occurredAt", p.occurredAt());
			properties.put("governorate", p.governorateCode());
			properties.put("precision", p.precision());
			return new Feature("Feature", PointGeometry.of(p.lon(), p.lat()), properties);
		}).toList();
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

	@Transactional(readOnly = true)
	public OwnReportPage ownReports(UUID userId, int page, int size, Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		Page<Report> result = reports.findByReporterUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
		List<OwnReportDto> items = result.stream().map(r -> new OwnReportDto(r.getId(), r.getIncidentTypeCode(),
				r.getStatus(), r.getOccurredAt(), r.getCreatedAt(), r.getRawTaxiNumber(), r.getRawPlate(),
				r.getOtherDescription(), AreaDto.of(r.getGovernorate(), lang),
				r.getLocation() == null ? null : new LatLon(r.getLocation().getY(), r.getLocation().getX()),
				r.getLocationPrecision())).toList();
		return new OwnReportPage(items, page, size, result.getTotalElements());
	}

	/** The author takes a report back: it disappears from the map and from taxi statistics. */
	@Transactional
	public void withdraw(UUID userId, UUID reportId) {
		Report report = reports.findByIdAndReporterUserId(reportId, userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "report.notFound"));
		withdraw(report);
	}

	/** Used when an account is erased with "withdraw my reports". */
	@Transactional
	public void withdrawAll(UUID userId) {
		reports.findByReporterUserIdAndStatusIn(userId, List.of(ReportStatus.PENDING, ReportStatus.PUBLISHED))
				.forEach(this::withdraw);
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
