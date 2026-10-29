package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class PseudonymsTest {

	@Test
	void rendersWithWordOrderAndGenderAgreementPerLanguage() {
		assertThat(Pseudonyms.render("calm-dolphin-42", "en")).isEqualTo("Calm Dolphin 42");
		assertThat(Pseudonyms.render("calm-dolphin-42", "fr")).isEqualTo("Dauphin Calme 42");
		assertThat(Pseudonyms.render("calm-dolphin-42", "ar-TN")).isEqualTo("دلفين هادي 42");

		assertThat(Pseudonyms.render("cheerful-owl-7", "fr")).isEqualTo("Chouette Joyeuse 7");
		assertThat(Pseudonyms.render("calm-gazelle-7", "ar-TN")).isEqualTo("غزالة هادية 7");
		// the stork is feminine in French, masculine in Tunisian
		assertThat(Pseudonyms.render("proud-stork-3", "fr")).isEqualTo("Cigogne Fière 3");
		assertThat(Pseudonyms.render("proud-stork-3", "ar-TN")).isEqualTo("بلّارج فخور 3");
	}

	@Test
	void unknownKeysAreShownAsIs() {
		assertThat(Pseudonyms.render("legacy-name", "fr")).isEqualTo("legacy-name");
		assertThat(Pseudonyms.render("calm-unicorn-1", "en")).isEqualTo("calm-unicorn-1");
	}

	@Test
	void randomKeysAreWellFormedAndVaried() {
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			String key = Pseudonyms.randomKey();
			assertThat(key).matches("[a-z]+-[a-z]+-\\d{1,4}").hasSizeLessThanOrEqualTo(64);
			assertThat(Pseudonyms.render(key, "en")).isNotEqualTo(key);
			seen.add(key);
		}
		assertThat(seen).hasSizeGreaterThan(190);
	}

	@Test
	void wordKeysAreUniqueAndHyphenFree() {
		assertThat(Pseudonyms.ANIMALS.stream().map(Pseudonyms.Animal::key).distinct().count())
				.isEqualTo(Pseudonyms.ANIMALS.size());
		assertThat(Pseudonyms.ADJECTIVES.stream().map(Pseudonyms.Adjective::key).distinct().count())
				.isEqualTo(Pseudonyms.ADJECTIVES.size());
		Pseudonyms.ANIMALS.forEach(a -> assertThat(a.key()).doesNotContain("-"));
		Pseudonyms.ADJECTIVES.forEach(a -> assertThat(a.key()).doesNotContain("-"));
	}
}
