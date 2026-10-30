package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import tn.taxistes.common.ApiException;

class PseudonymsTest {

	@Test
	void rendersWithWordOrderAndGenderAgreementPerLanguageWithoutSpaces() {
		assertThat(Pseudonyms.render("calm-dolphin-42", "en")).isEqualTo("Calm_Dolphin_42");
		assertThat(Pseudonyms.render("calm-dolphin-42", "fr")).isEqualTo("Dauphin_Calme_42");
		assertThat(Pseudonyms.render("calm-dolphin-42", "ar-TN")).isEqualTo("دلفين_هادي_42");

		assertThat(Pseudonyms.render("cheerful-owl-7", "fr")).isEqualTo("Chouette_Joyeuse_7");
		assertThat(Pseudonyms.render("calm-gazelle-7", "ar-TN")).isEqualTo("غزالة_هادية_7");
		// the stork is feminine in French, masculine in Tunisian
		assertThat(Pseudonyms.render("proud-stork-3", "fr")).isEqualTo("Cigogne_Fière_3");
		assertThat(Pseudonyms.render("proud-stork-3", "ar-TN")).isEqualTo("بلّارج_فخور_3");

		assertThat(Pseudonyms.render("relaxed-jasmine-42", "en")).isEqualTo("Relaxed_Jasmine_42");
		assertThat(Pseudonyms.render("relaxed-jasmine-42", "fr")).isEqualTo("Jasmin_Tranquille_42");
		assertThat(Pseudonyms.render("relaxed-jasmine-42", "ar-TN")).isEqualTo("ياسمينة_رايقة_42");
		assertThat(Pseudonyms.render("spicy-harissa-7", "fr")).isEqualTo("Harissa_Piquante_7");
		assertThat(Pseudonyms.render("festive-palm-9", "fr")).isEqualTo("Palmier_Festif_9");
		assertThat(Pseudonyms.render("festive-palm-9", "ar-TN")).isEqualTo("نخلة_زهوانية_9");
	}

	@Test
	void retiredWordsStillRenderButAreNoLongerDrawn() {
		assertThat(Pseudonyms.render("calm-owl-1", "fr")).isEqualTo("Chouette_Calme_1");
		for (int i = 0; i < 2000; i++) {
			String noun = Pseudonyms.randomKey().split("-")[1];
			assertThat(Pseudonyms.RETIRED).doesNotContain(noun);
		}
		assertThat(Pseudonyms.combinations()).isGreaterThan(10_000_000);
	}

	@Test
	void customPseudonymsAreTidiedUpWithUnderscoresForSpaces() {
		assertThat(Pseudonyms.normalizeCustom("  Yasmine   de Bizerte ")).isEqualTo("Yasmine_de_Bizerte");
		assertThat(Pseudonyms.normalizeCustom("ولد الحومة")).isEqualTo("ولد_الحومة");
		assertThat(Pseudonyms.normalizeCustom("Sami__92_")).isEqualTo("Sami_92");
		assertThat(Pseudonyms.normalizeCustom("L'Ariana 2025")).isEqualTo("L'Ariana_2025");
		// NFC: a decomposed è is stored composed
		assertThat(Pseudonyms.normalizeCustom("Rade\u0300s")).isEqualTo("Radès").hasSize(5);
		// harmless words that contain an insult or a reserved word in passing
		for (String ok : List.of("Député_de_Sfax", "Technique_Pro", "Nazih_Tounsi", "Habite_Tunis", "Zbidi_Mahdia",
				"Montenegro_Fan", "Retardataire", "Scunthorpe", "كسكسي_بنين")) {
			assertThat(Pseudonyms.normalizeCustom(ok)).as(ok).isEqualTo(ok);
		}
	}

	@Test
	void customPseudonymsAreRejectedWhenUnfit() {
		for (String bad : List.of("ab", "x".repeat(25), "99", "a1", "Sami 22123456", "Sami_22_12_34", "moi@mail.tn",
				"https://x", "<b>Ali</b>", "Équipe Taxistes", "ADMIN 1", "Modérateur", "Taxi Police", "مشرف تونس")) {
			assertThatThrownBy(() -> Pseudonyms.normalizeCustom(bad)).as(bad)
					.isInstanceOf(ApiException.class).extracting("messageKey")
					.isIn("pseudonym.invalid", "pseudonym.reserved");
		}
	}

	@Test
	void customPseudonymsCannotPassForGeneratedOnes() {
		for (String fake : List.of("Jasmin Tranquille 42", "relaxed_jasmine_7", "ياسمينة_رايقة_42", "Harissa-Piquante-1")) {
			assertThatThrownBy(() -> Pseudonyms.normalizeCustom(fake)).as(fake)
					.isInstanceOf(ApiException.class).extracting("messageKey").isEqualTo("pseudonym.reserved");
		}
		assertThat(Pseudonyms.normalizeCustom("Jasmin_de_Nabeul")).isEqualTo("Jasmin_de_Nabeul");
	}

	@Test
	void insultsAreRefused() {
		for (String bad : List.of("Salope_92", "s4l0pe", "SALOOOPE", "f_u_c_k", "Fuuuck", "Ali_PD", "pd92",
				"Zebi", "zeb1_tounsi", "9a7ba", "Kahba_Sfax", "nik_omek", "Miboun", "قحبة", "قحـــبة", "يا_زبي",
				"ولد_القحبه", "Connard", "Enculé", "Bâtard", "Fils_de_pute", "Nique_ta_mère")) {
			assertThatThrownBy(() -> Pseudonyms.normalizeCustom(bad)).as(bad)
					.isInstanceOf(ApiException.class).extracting("messageKey").isEqualTo("pseudonym.offensive");
		}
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
		assertThat(Pseudonyms.NOUNS.stream().map(Pseudonyms.Noun::key).distinct().count())
				.isEqualTo(Pseudonyms.NOUNS.size());
		assertThat(Pseudonyms.ADJECTIVES.stream().map(Pseudonyms.Adjective::key).distinct().count())
				.isEqualTo(Pseudonyms.ADJECTIVES.size());
		Pseudonyms.NOUNS.forEach(a -> assertThat(a.key()).doesNotContain("-"));
		Pseudonyms.ADJECTIVES.forEach(a -> assertThat(a.key()).doesNotContain("-"));
		assertThat(Pseudonyms.NOUNS.stream().map(Pseudonyms.Noun::key)).containsAll(Pseudonyms.RETIRED);
	}
}
