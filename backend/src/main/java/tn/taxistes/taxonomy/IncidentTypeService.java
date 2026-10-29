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
	public List<IncidentTypeDto> listActive(Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		Map<String, IncidentTypeTranslation> wanted = new HashMap<>();
		Map<String, IncidentTypeTranslation> english = new HashMap<>();
		for (IncidentTypeTranslation t : translations.findByIdLocaleIn(List.of(lang, "en"))) {
			(t.getId().locale().equals(lang) ? wanted : english).put(t.getId().typeCode(), t);
		}
		return types.findByActiveTrueOrderBySortOrder().stream().map(type -> {
			IncidentTypeTranslation t = wanted.getOrDefault(type.getCode(), english.get(type.getCode()));
			String label = t == null ? type.getCode() : t.getLabel();
			String description = t == null ? null : t.getDescription();
			return new IncidentTypeDto(type.getCode(), type.getSeverity(), label, description);
		}).toList();
	}

	@Transactional(readOnly = true)
	public void requireActive(String code) {
		if (!types.existsByCodeAndActiveTrue(code)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "report.type.unknown", code);
		}
	}
}
