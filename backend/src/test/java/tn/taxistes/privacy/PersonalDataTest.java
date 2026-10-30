package tn.taxistes.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import tn.taxistes.privacy.PersonalData.Kind;
import tn.taxistes.privacy.PersonalData.Masked;
import tn.taxistes.privacy.PersonalData.Span;

class PersonalDataTest {

	private static Masked mask(String text) {
		return PersonalData.mask(text, kind -> "[" + kind.name() + "]");
	}

	private static List<String> hinted(String text) {
		return PersonalData.nameHints(text).stream().map(s -> text.substring(s.start(), s.end())).toList();
	}

	@Test
	void masksPhoneNumbersAsPeopleWriteThem() {
		assertThat(mask("appelez-moi au 98123456").text()).isEqualTo("appelez-moi au [NUMBER]");
		assertThat(mask("mon num 98 123 456 merci").text()).isEqualTo("mon num [NUMBER] merci");
		assertThat(mask("tel: 22.12.34.56").text()).isEqualTo("tel: [NUMBER]");
		assertThat(mask("+216 98-123-456").text()).isEqualTo("[NUMBER]");
		assertThat(mask("00216 98123456").text()).isEqualTo("[NUMBER]");
		assertThat(mask("21698123456").text()).isEqualTo("[NUMBER]");
		// Arabic-Indic digits, in derja
		assertThat(mask("كلمني ٩٨١٢٣٤٥٦").text()).isEqualTo("كلمني [NUMBER]");
		assertThat(mask("98123456").kinds()).containsExactly(Kind.NUMBER);
	}

	@Test
	void masksIdentityCardNumbersLikePhones() {
		assertThat(mask("ma CIN 01234567").text()).isEqualTo("ma CIN [NUMBER]");
	}

	@Test
	void keepsPlatesDatesTimesAndPrices() {
		for (String kept : List.of("taxi 123 تونس 4567", "plaque 245 TU 1234", "le 12.03.2025 à 14h30",
				"le 12/03/2025", "il a demandé 15 000 millimes", "1 500 000", "vers 23h, 2 personnes",
				"numéro de taxi 4521", "1234567")) {
			assertThat(mask(kept).text()).as(kept).isEqualTo(kept);
			assertThat(mask(kept).kinds()).as(kept).isEmpty();
		}
	}

	@Test
	void doesNotMaskLongerDigitRuns() {
		assertThat(mask("123456789").text()).isEqualTo("123456789");
	}

	@Test
	void masksEmailsLinksAndAccounts() {
		assertThat(mask("écrivez à ali.ben-salah@gmail.com").text()).isEqualTo("écrivez à [EMAIL]");
		assertThat(mask("voir https://facebook.com/someone?id=3 svp").text()).isEqualTo("voir [LINK] svp");
		assertThat(mask("www.example.tn").text()).isEqualTo("[LINK]");
		assertThat(mask("sur facebook.com/ali.taxi").text()).isEqualTo("sur [LINK]");
		// the phone number inside the link goes with the link
		assertThat(mask("wa.me/21698123456").text()).isEqualTo("[LINK]");
		assertThat(mask("insta @ali_taxi_tn").text()).isEqualTo("insta [ACCOUNT]");
		assertThat(mask("mail a@b.co, tel 98123456").kinds()).containsExactly(Kind.NUMBER, Kind.EMAIL);
	}

	@Test
	void keepsOrdinaryPunctuationAndAbbreviations() {
		for (String kept : List.of("M.Ben a refusé.", "il était 3h.", "Av. Bourguiba, puis rue de Marseille",
				"un @ tout seul", "ok...merci")) {
			assertThat(mask(kept).text()).as(kept).isEqualTo(kept);
		}
	}

	@Test
	void maskingIsIdempotent() {
		String once = PersonalData.mask("98123456 ali@x.tn www.a.com @abc", kind -> "[numéro]").text();
		assertThat(PersonalData.mask(once, kind -> "[numéro]").text()).isEqualTo(once);
		String ar = PersonalData.mask("98123456", kind -> "[نومرو]").text();
		assertThat(PersonalData.mask(ar, kind -> "[نومرو]").kinds()).isEmpty();
	}

	@Test
	void nullAndEmptyStayAsTheyAre() {
		assertThat(mask(null).text()).isNull();
		assertThat(mask("").text()).isEmpty();
		assertThat(PersonalData.nameHints(null)).isEmpty();
	}

	@Test
	void pointsOutFirstNamesInEveryScript() {
		assertThat(hinted("Le chauffeur, Mohamed, a refusé")).containsExactly("Mohamed");
		assertThat(hinted("سايق اسمو محمد")).containsExactly("محمد");
		assertThat(hinted("FATMA était avec lui")).containsExactly("FATMA");
		assertThat(hinted("Kaïs ou Kais")).containsExactly("Kaïs", "Kais");
		// ة and ى fold: حمزة is listed as حمزه
		assertThat(hinted("حمزة")).containsExactly("حمزة");
	}

	@Test
	void theWordAfterANameCueIsAHintWhateverItIs() {
		assertThat(hinted("il s'appelle Zorglub")).containsExactly("Zorglub");
		assertThat(hinted("esmou Hmida")).containsExactly("Hmida");
		assertThat(hinted("اسمو فلان")).containsExactly("فلان");
	}

	@Test
	void ordinaryWordsAreNotHints() {
		assertThat(hinted("Il a refusé de me prendre à la gare, très agressif.")).isEmpty();
		assertThat(hinted("ما حبش يهزني على خاطر الثنية بعيدة")).isEmpty();
		assertThat(hinted("He said the meter was broken")).isEmpty();
	}

	@Test
	void spansAreUtf16IndicesLikeJavaScript() {
		assertThat(PersonalData.nameHints("😀 Ali")).containsExactly(new Span(3, 6));
	}
}
