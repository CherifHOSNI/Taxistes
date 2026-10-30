package tn.taxistes.taxi;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.geo.AdminArea;
import tn.taxistes.geo.AreaDto;

@Service
public class TaxiService {

	private final TaxiRepository taxis;
	private final TaxiStatsRepository stats;

	public TaxiService(TaxiRepository taxis, TaxiStatsRepository stats) {
		this.taxis = taxis;
		this.stats = stats;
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
	}

	@Transactional
	public void uncountReport(Taxi taxi) {
		taxis.decrementReportCount(taxi.getId());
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

	private Optional<TaxiSummaryDto> summary(Taxi taxi, String lang) {
		return stats.statsFor(taxi.getId()).map(s -> new TaxiSummaryDto(taxi.getId(), taxi.getPlateNormalized(),
				taxi.getTaxiNumber(), AreaDto.of(taxi.getGovernorate(), lang), s.total(), s.byIncidentType(),
				s.firstReportedAt(), s.lastReportedAt()));
	}
}
