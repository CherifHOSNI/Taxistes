package tn.taxistes.help;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tools.jackson.databind.ObjectMapper;

/**
 * Serves {@code resources/content/rights.<locale>.json}. The text lives on the server so it can be corrected
 * without an app release once a lawyer has reviewed it; the files are read once at startup.
 */
@Service
class RightsService {

	private static final List<String> LOCALES = List.of("en", "fr", "ar-TN");

	private final boolean published;
	private final Map<String, RightsDto> byLocale = new LinkedHashMap<>();

	RightsService(TaxistesProperties props, ObjectMapper json) {
		this.published = props.rights() != null && props.rights().published();
		for (String locale : LOCALES) {
			byLocale.put(locale, load(json, locale));
		}
	}

	RightsDto rights(Locale locale) {
		if (!published) {
			throw ApiException.notFound("rights.unavailable");
		}
		return byLocale.get(SupportedLocales.contentLocale(locale));
	}

	private static RightsDto load(ObjectMapper json, String locale) {
		try (InputStream in = new ClassPathResource("content/rights." + locale + ".json").getInputStream()) {
			RightsDto file = json.readValue(in, RightsDto.class);
			return new RightsDto(locale, file.title(), file.intro(), file.provisional(), file.updatedOn(),
					List.copyOf(file.sections()));
		}
		catch (IOException e) {
			throw new UncheckedIOException("Missing rights text for " + locale, e);
		}
	}
}
