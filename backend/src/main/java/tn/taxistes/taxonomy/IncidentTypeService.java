package tn.taxistes.taxonomy;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;

@Service
public class IncidentTypeService {

	public static final String OTHER = "OTHER";

	private final IncidentTypeRepository types;
	private final IncidentTypeTranslationRepository translations;

	public IncidentTypeService(IncidentTypeRepository types, IncidentTypeTranslationRepository translations) {
		this.types = types;
		this.translations = translations;
	}

	/** Active types in display order, labelled in {@code locale} with English as fallback. */
	@Transactional(readOnly = true)
	public List<IncidentTypeDto> listActive(Locale locale, Polarity polarity, VehicleKind vehicleKind) {
		String lang = SupportedLocales.contentLocale(locale);
		Map<String, IncidentTypeTranslation> wanted = new HashMap<>();
		Map<String, IncidentTypeTranslation> english = new HashMap<>();
		for (IncidentTypeTranslation t : translations.findByIdLocaleIn(List.of(lang, "en"))) {
			(t.getId().locale().equals(lang) ? wanted : english).put(t.getId().typeCode(), t);
		}
		return types.findByActiveTrueOrderBySortOrder().stream()
				.filter(type -> polarity == null || type.getPolarity() == polarity)
				.filter(type -> vehicleKind == null || type.appliesTo(vehicleKind))
				.map(type -> {
			IncidentTypeTranslation t = wanted.getOrDefault(type.getCode(), english.get(type.getCode()));
			String label = t == null ? type.getCode() : t.getLabel();
			String description = t == null ? null : t.getDescription();
			return new IncidentTypeDto(type.getCode(), type.getSeverity(), type.getPolarity(), label, description,
					type.getVehicleKinds());
		}).toList();
	}

	/**
	 * The polarity of an active type that applies to {@code vehicleKind}; a 400 for an unknown or retired type,
	 * or one about another kind of vehicle (a meter in a louage).
	 */
	@Transactional(readOnly = true)
	public Polarity requireActive(String code, VehicleKind vehicleKind) {
		IncidentType type = types.findByCodeAndActiveTrue(code)
				.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "report.type.unknown", code));
		if (!type.appliesTo(vehicleKind)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.type.notForVehicle");
		}
		return type.getPolarity();
	}
}
