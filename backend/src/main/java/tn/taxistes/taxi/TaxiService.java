package tn.taxistes.taxi;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.geo.AdminArea;
import tn.taxistes.geo.AreaDto;

@Service
public class TaxiService {

	/** Longest list {@link #ranking} can return. */
	static final int MAX_RANKING = 10;

	private final TaxiRepository taxis;
	private final TaxiStatsRepository stats;
	private final Duration rankingCache;
	private volatile RankedIds ranked;

	public TaxiService(TaxiRepository taxis, TaxiStatsRepository stats, TaxistesProperties properties) {
		this.taxis = taxis;
		this.stats = stats;
		this.rankingCache = properties.taxis().rankingCache();
	}

	/**
	 * Finds or creates the taxi a report refers to. A plate is a global identity; a taxi
	 * number only identifies a vehicle inside one governorate, so without a governorate the
	 * report keeps its raw number but is not aggregated.
	 */
	@Transactional
	public Optional<Taxi> resolve(Optional<String> plate, Optional<String> number, AdminArea governorate) {
		if (plate.isPresent()) {
			Taxi taxi = taxis.findByPlateNormalized(plate.get())
					.orElseGet(() -> taxis.save(new Taxi(plate.get(), number.orElse(null), governorate)));
			if (taxi.getTaxiNumber() == null && number.isPresent()) {
				taxi.setTaxiNumber(number.get());
			}
			if (taxi.getGovernorate() == null && governorate != null) {
				taxi.setGovernorate(governorate);
			}
			return Optional.of(taxi);
		}
		if (number.isPresent() && governorate != null) {
			return Optional.of(taxis
					.findByPlateNormalizedIsNullAndTaxiNumberAndGovernorate_Id(number.get(), governorate.getId())
					.orElseGet(() -> taxis.save(new Taxi(null, number.get(), governorate))));
		}
		return Optional.empty();
	}

	@Transactional
	public void countReport(Taxi taxi) {
		taxis.incrementReportCount(taxi.getId());
		taxis.recomputeVehicleKind(taxi.getId());
	}

	@Transactional
	public void uncountReport(Taxi taxi) {
		taxis.decrementReportCount(taxi.getId());
		taxis.recomputeVehicleKind(taxi.getId());
	}

	/** Above the visibility threshold (plan §9.12): only then are its summary and reports public. */
	@Transactional(readOnly = true)
	public boolean isVisible(UUID taxiId) {
		return stats.statsFor(taxiId).isPresent();
	}

	@Transactional(readOnly = true)
	public List<TaxiSummaryDto> lookup(String rawPlate, String rawNumber, String governorateCode, Locale locale) {
		Optional<String> plate = PlateNormalizer.normalizePlate(rawPlate);
		Optional<String> number = PlateNormalizer.normalizeNumber(rawNumber);
		if (plate.isEmpty() && number.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "taxi.lookup.criteria");
		}
		String lang = SupportedLocales.contentLocale(locale);

		List<Taxi> matches;
		if (plate.isPresent()) {
			matches = taxis.findByPlateNormalized(plate.get()).map(List::of).orElse(List.of());
		}
		else {
			matches = taxis.findByTaxiNumberOrderByReportCountDesc(number.get());
			if (governorateCode != null && !governorateCode.isBlank()) {
				matches = matches.stream()
						.filter(t -> t.getGovernorate() != null && governorateCode.equalsIgnoreCase(t.getGovernorate().getCode()))
						.toList();
			}
		}
		// a taxi below the visibility threshold is left out entirely, as if it had never been reported
		return matches.stream().flatMap(t -> summary(t, lang).stream()).toList();
	}

	/**
	 * The best and the worst taxis among those above the visibility threshold; a taxi is never in both.
	 * Taxis are ordered by the share of their reports that are positive (or negative): the lower bound of
	 * the 95 % Wilson interval, so a taxi needs several concordant reports to outrank one with a single
	 * report. The order is computed over every report, so it is kept for {@code taxistes.taxis.ranking-cache}.
	 */
	@Transactional(readOnly = true)
	public Ranking ranking(int limit, Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		RankedIds ranked = rankedIds();
		List<UUID> best = ranked.best().stream().limit(limit).toList();
		List<UUID> worst = ranked.worst().stream().filter(id -> !best.contains(id)).limit(limit).toList();
		return new Ranking(summaries(best, lang), summaries(worst, lang));
	}

	record RankedIds(List<UUID> best, List<UUID> worst, Instant computedAt) {
	}

	private RankedIds rankedIds() {
		RankedIds cached = ranked;
		if (cached != null && cached.computedAt().plus(rankingCache).isAfter(Instant.now())) {
			return cached;
		}
		return refreshRanking();
	}

	/**
	 * Recomputes the order in the background (a few seconds over every report), shortly before the cached one
	 * expires, so visitors are not the ones waiting for it.
	 */
	@Scheduled(initialDelayString = "${taxistes.taxis.ranking-refresh-initial-delay:15s}",
			fixedDelayString = "${taxistes.taxis.ranking-refresh:4m}")
	@Transactional(readOnly = true)
	public RankedIds refreshRanking() {
		List<TaxiStatsRepository.Score> scores = stats.visibleScores();
		RankedIds fresh = new RankedIds(top(scores, s -> s.positive()), top(scores, s -> s.total() - s.positive()),
				Instant.now());
		ranked = fresh;
		return fresh;
	}

	private static List<UUID> top(List<TaxiStatsRepository.Score> scores,
			ToDoubleFunction<TaxiStatsRepository.Score> wanted) {
		return scores.stream()
				.filter(s -> wanted.applyAsDouble(s) > 0)
				.sorted(Comparator.comparingDouble((TaxiStatsRepository.Score s) -> -wilsonLowerBound(wanted.applyAsDouble(s), s.total()))
						.thenComparing(s -> -s.total())
						.thenComparing(TaxiStatsRepository.Score::taxiId))
				.limit(MAX_RANKING)
				.map(TaxiStatsRepository.Score::taxiId)
				.toList();
	}

	/**
	 * Lower bound of the 95 % Wilson score interval for {@code k} successes out of {@code n}. Both are weighted by
	 * reliability, so a reliable report counts as up to three.
	 */
	static double wilsonLowerBound(double k, double n) {
		double z = 1.96;
		double p = k / n;
		return (p + z * z / (2 * n) - z * Math.sqrt(p * (1 - p) / n + z * z / (4.0 * n * n))) / (1 + z * z / n);
	}

	public record Ranking(List<TaxiSummaryDto> best, List<TaxiSummaryDto> worst) {
	}

	private List<TaxiSummaryDto> summaries(List<UUID> ids, String lang) {
		Map<UUID, Taxi> byId = taxis.findAllById(ids).stream().collect(Collectors.toMap(Taxi::getId, t -> t));
		return ids.stream().map(byId::get).flatMap(t -> summary(t, lang).stream()).toList();
	}

	private Optional<TaxiSummaryDto> summary(Taxi taxi, String lang) {
		return stats.statsFor(taxi.getId()).map(s -> new TaxiSummaryDto(taxi.getId(), taxi.getPlateNormalized(),
				taxi.getTaxiNumber(), taxi.getVehicleKind(), AreaDto.of(taxi.getGovernorate(), lang), s.total(), s.positive(),
				s.total() - s.positive(), new TaxiSummaryDto.ReliabilityCounts(s.low(), s.medium(), s.high()),
				s.weightedPositiveShare(), s.byIncidentType(), stats.liked(taxi.getId()), s.firstReportedAt(), s.lastReportedAt()));
	}
}
