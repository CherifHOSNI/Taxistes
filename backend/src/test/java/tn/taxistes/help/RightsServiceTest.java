package tn.taxistes.help;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;
import tools.jackson.databind.json.JsonMapper;

class RightsServiceTest {

	static RightsService service(boolean published) {
		TaxistesProperties props = new TaxistesProperties(null, null, null, null, null, null, null, null,
				new TaxistesProperties.Rights(published), null);
		return new RightsService(props, JsonMapper.builder().build());
	}

	@Test
	void unpublishedTextAnswersNotFound() {
		assertThatThrownBy(() -> service(false).rights(Locale.FRENCH))
				.isInstanceOfSatisfying(ApiException.class, e -> {
					assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
					assertThat(e.messageKey()).isEqualTo("rights.unavailable");
				});
	}

	@Test
	void everyLanguageHasTheSameSectionsAndNoEmptyParagraph() {
		RightsService service = service(true);
		List<String> english = ids(service.rights(Locale.ENGLISH));
		for (Locale locale : List.of(Locale.FRENCH, Locale.forLanguageTag("ar-TN"))) {
			RightsDto rights = service.rights(locale);
			assertThat(ids(rights)).isEqualTo(english);
			assertThat(rights.sections()).allSatisfy(s -> {
				assertThat(s.title()).isNotBlank();
				assertThat(s.paragraphs()).isNotEmpty().allSatisfy(p -> assertThat(p).isNotBlank());
			});
		}
	}

	@Test
	void unknownLanguageFallsBackToEnglish() {
		assertThat(service(true).rights(Locale.GERMAN).locale()).isEqualTo("en");
	}

	private static List<String> ids(RightsDto rights) {
		return rights.sections().stream().map(RightsDto.Section::id).toList();
	}
}
