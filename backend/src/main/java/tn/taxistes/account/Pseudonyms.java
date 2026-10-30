package tn.taxistes.account;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import tn.taxistes.common.ApiException;

/**
 * Random "noun + adjective + number" pseudonyms that sound familiar in Tunisia: jasmine, harissa,
 * bambalouni, chéchia, darbouka, the chhili wind, a fennec or a goldfinch, "rayek" or "zahwani".
 * The database stores a language-neutral key such as {@code relaxed-jasmine-42}, rendered on the way
 * out in the caller's language with grammatical gender agreement, words joined by {@code _} since
 * profile names hold no spaces:
 * <ul>
 * <li>en: {@code Relaxed_Jasmine_42}</li>
 * <li>fr: {@code Jasmin_Tranquille_42}, {@code Harissa_Piquante_7}</li>
 * <li>ar-TN: {@code ياسمينة_رايقة_42}, {@code هريسة_حارّة_7}</li>
 * </ul>
 * Words are never removed from these lists, or existing keys would no longer render: a word that
 * should not be drawn any more goes to {@link #RETIRED} instead.
 * <p>
 * A user may also choose their own pseudonym, checked by {@link #normalizeCustom}. Pseudonyms are public.
 */
final class Pseudonyms {

	static final int MAX_NUMBER = 9999;
	static final int CUSTOM_MIN_LENGTH = 3;
	static final int CUSTOM_MAX_LENGTH = 24;

	enum Gender {
		M, F
	}

	record Noun(String key, String en, String fr, Gender frGender, String ar, Gender arGender) {
	}

	record Adjective(String key, String en, String frM, String frF, String arM, String arF) {
	}

	static final List<Noun> NOUNS = List.of(
			// the first generation: animals
			new Noun("dolphin", "Dolphin", "Dauphin", Gender.M, "دلفين", Gender.M),
			new Noun("gazelle", "Gazelle", "Gazelle", Gender.F, "غزالة", Gender.F),
			new Noun("falcon", "Falcon", "Faucon", Gender.M, "صقر", Gender.M),
			new Noun("camel", "Camel", "Chameau", Gender.M, "جمل", Gender.M),
			new Noun("owl", "Owl", "Chouette", Gender.F, "بومة", Gender.F),
			new Noun("fox", "Fox", "Renard", Gender.M, "ثعلب", Gender.M),
			new Noun("turtle", "Turtle", "Tortue", Gender.F, "فكرونة", Gender.F),
			new Noun("hedgehog", "Hedgehog", "Hérisson", Gender.M, "قنفود", Gender.M),
			new Noun("stork", "Stork", "Cigogne", Gender.F, "بلّارج", Gender.M),
			new Noun("flamingo", "Flamingo", "Flamant", Gender.M, "بشروش", Gender.M),
			new Noun("lion", "Lion", "Lion", Gender.M, "سبع", Gender.M),
			new Noun("eagle", "Eagle", "Aigle", Gender.M, "نسر", Gender.M),
			new Noun("sparrow", "Sparrow", "Moineau", Gender.M, "عصفور", Gender.M),
			new Noun("octopus", "Octopus", "Pieuvre", Gender.F, "قرنيط", Gender.M),
			new Noun("rabbit", "Rabbit", "Lapin", Gender.M, "أرنب", Gender.M),
			new Noun("horse", "Horse", "Cheval", Gender.M, "حصان", Gender.M),
			new Noun("bee", "Bee", "Abeille", Gender.F, "نحلة", Gender.F),
			new Noun("seagull", "Seagull", "Mouette", Gender.F, "نورس", Gender.M),
			new Noun("tuna", "Tuna", "Thon", Gender.M, "تن", Gender.M),
			new Noun("fennec", "Fennec", "Fennec", Gender.M, "فنك", Gender.M),
			new Noun("cat", "Cat", "Chat", Gender.M, "قطوس", Gender.M),
			new Noun("swallow", "Swallow", "Hirondelle", Gender.F, "خطّيفة", Gender.F),
			new Noun("goldfinch", "Goldfinch", "Chardonneret", Gender.M, "مقنين", Gender.M),
			// Tunisian everyday life: flowers, food, music, objects, weather
			new Noun("jasmine", "Jasmine", "Jasmin", Gender.M, "ياسمينة", Gender.F),
			new Noun("machmoum", "Machmoum", "Machmoum", Gender.M, "مشموم", Gender.M),
			new Noun("chechia", "Chechia", "Chéchia", Gender.F, "شاشية", Gender.F),
			new Noun("fouta", "Fouta", "Fouta", Gender.F, "فوطة", Gender.F),
			new Noun("harissa", "Harissa", "Harissa", Gender.F, "هريسة", Gender.F),
			new Noun("brik", "Brik", "Brik", Gender.F, "بريكة", Gender.F),
			new Noun("bambalouni", "Bambalouni", "Bambalouni", Gender.M, "بمبالوني", Gender.M),
			new Noun("makroudh", "Makroudh", "Makroudh", Gender.M, "مقروض", Gender.M),
			new Noun("fricasse", "Fricassé", "Fricassé", Gender.M, "فريكاسي", Gender.M),
			new Noun("lablabi", "Lablabi", "Lablabi", Gender.M, "لبلابي", Gender.M),
			new Noun("bsissa", "Bsissa", "Bsissa", Gender.F, "بسيسة", Gender.F),
			new Noun("zgougou", "Zgougou", "Zgougou", Gender.M, "زقوقو", Gender.M),
			new Noun("date", "Date", "Datte", Gender.F, "دقلة", Gender.F),
			new Noun("olive", "Olive", "Olive", Gender.F, "زيتونة", Gender.F),
			new Noun("fig", "Fig", "Figue", Gender.F, "كرموسة", Gender.F),
			new Noun("pomegranate", "Pomegranate", "Grenade", Gender.F, "رمّانة", Gender.F),
			new Noun("palm", "Palm", "Palmier", Gender.M, "نخلة", Gender.F),
			new Noun("sardine", "Sardine", "Sardine", Gender.F, "سردينة", Gender.F),
			new Noun("darbouka", "Darbouka", "Darbouka", Gender.F, "دربوكة", Gender.F),
			new Noun("bendir", "Bendir", "Bendir", Gender.M, "بندير", Gender.M),
			new Noun("mezoued", "Mezoued", "Mezoued", Gender.M, "مزود", Gender.M),
			new Noun("chhili", "Chhili", "Chhili", Gender.M, "شهيلي", Gender.M));

	static final List<Adjective> ADJECTIVES = List.of(
			new Adjective("calm", "Calm", "Calme", "Calme", "هادي", "هادية"),
			new Adjective("brave", "Brave", "Courageux", "Courageuse", "شجاع", "شجاعة"),
			new Adjective("swift", "Swift", "Rapide", "Rapide", "سريع", "سريعة"),
			new Adjective("wise", "Wise", "Sage", "Sage", "حكيم", "حكيمة"),
			new Adjective("cheerful", "Cheerful", "Joyeux", "Joyeuse", "فرحان", "فرحانة"),
			new Adjective("curious", "Curious", "Curieux", "Curieuse", "فضولي", "فضولية"),
			new Adjective("gentle", "Gentle", "Doux", "Douce", "لطيف", "لطيفة"),
			new Adjective("clever", "Clever", "Malin", "Maligne", "فاهم", "فاهمة"),
			new Adjective("proud", "Proud", "Fier", "Fière", "فخور", "فخورة"),
			new Adjective("free", "Free", "Libre", "Libre", "حرّ", "حرّة"),
			new Adjective("patient", "Patient", "Patient", "Patiente", "صبور", "صبورة"),
			new Adjective("honest", "Honest", "Honnête", "Honnête", "صادق", "صادقة"),
			new Adjective("lucky", "Lucky", "Chanceux", "Chanceuse", "مزهور", "مزهورة"),
			new Adjective("noble", "Noble", "Noble", "Noble", "أصيل", "أصيلة"),
			new Adjective("composed", "Composed", "Serein", "Sereine", "رزين", "رزينة"),
			new Adjective("kind", "Kind", "Gentil", "Gentille", "ظريف", "ظريفة"),
			new Adjective("strong", "Strong", "Fort", "Forte", "قوي", "قوية"),
			new Adjective("smiling", "Smiling", "Souriant", "Souriante", "مبتسم", "مبتسمة"),
			new Adjective("nimble", "Nimble", "Agile", "Agile", "خفيف", "خفيفة"),
			new Adjective("loyal", "Loyal", "Loyal", "Loyale", "وفي", "وفية"),
			new Adjective("relaxed", "Relaxed", "Tranquille", "Tranquille", "رايق", "رايقة"),
			new Adjective("festive", "Festive", "Festif", "Festive", "زهواني", "زهوانية"),
			new Adjective("friendly", "Friendly", "Sympa", "Sympa", "باهي", "باهية"),
			new Adjective("spicy", "Spicy", "Piquant", "Piquante", "حارّ", "حارّة"),
			new Adjective("sweet", "Sweet", "Sucré", "Sucrée", "حلو", "حلوة"),
			new Adjective("golden", "Golden", "Doré", "Dorée", "مذهّب", "مذهّبة"),
			new Adjective("blue", "Blue", "Bleu", "Bleue", "أزرق", "زرقاء"),
			new Adjective("sunny", "Sunny", "Ensoleillé", "Ensoleillée", "مشمّس", "مشمّسة"),
			new Adjective("fragrant", "Fragrant", "Parfumé", "Parfumée", "معطّر", "معطّرة"),
			new Adjective("crispy", "Crispy", "Croustillant", "Croustillante", "مقرمش", "مقرمشة"));

	/** Words still rendered for old keys but no longer drawn: they do not evoke Tunisia much. */
	static final Set<String> RETIRED = Set.of("dolphin", "owl", "eagle", "sparrow", "rabbit", "horse", "bee",
			"seagull");

	private static final List<Noun> DRAWN_NOUNS = NOUNS.stream().filter(n -> !RETIRED.contains(n.key())).toList();

	private static final Map<String, Noun> NOUN_BY_KEY = NOUNS.stream()
			.collect(Collectors.toUnmodifiableMap(Noun::key, Function.identity()));
	private static final Map<String, Adjective> ADJECTIVE_BY_KEY = ADJECTIVES.stream()
			.collect(Collectors.toUnmodifiableMap(Adjective::key, Function.identity()));

	/** Letters of any script (with their accents and harakat), digits and . _ - ' */
	private static final Pattern CUSTOM_CHARS = Pattern.compile("[\\p{L}\\p{M}\\p{Nd}._'-]+");
	/** A phone, CIN or plate number has no place in a pseudonym, even cut up: at most 4 digits in all. */
	static final int CUSTOM_MAX_DIGITS = 4;
	/** Every word of every language a generated pseudonym can show, folded like {@link InsultFilter#fold}. */
	private static final Set<String> GENERATED_WORDS = Stream.concat(
			NOUNS.stream().flatMap(n -> Stream.of(n.en(), n.fr(), n.ar())),
			ADJECTIVES.stream().flatMap(a -> Stream.of(a.en(), a.frM(), a.frF(), a.arM(), a.arF())))
			.map(InsultFilter::fold)
			.collect(Collectors.toUnmodifiableSet());

	/** Names that would look official, compared without accents, spaces, punctuation or case. */
	private static final List<String> RESERVED = List.of("taxistes", "admin", "moderat", "staff", "support",
			"officiel", "official", "police", "مشرف", "ادارة", "إدارة");

	private static final SecureRandom RANDOM = new SecureRandom();

	private Pseudonyms() {
	}

	/** A fresh random key; uniqueness is checked by the caller against the database. */
	static String randomKey() {
		Adjective adj = ADJECTIVES.get(RANDOM.nextInt(ADJECTIVES.size()));
		Noun noun = DRAWN_NOUNS.get(RANDOM.nextInt(DRAWN_NOUNS.size()));
		return adj.key() + "-" + noun.key() + "-" + (1 + RANDOM.nextInt(MAX_NUMBER));
	}

	/** Number of distinct keys {@link #randomKey()} can draw. */
	static long combinations() {
		return (long) ADJECTIVES.size() * DRAWN_NOUNS.size() * MAX_NUMBER;
	}

	/** Renders a stored key in one of the content locales ({@code en | fr | ar-TN}). */
	static String render(String key, String contentLocale) {
		String[] parts = key.split("-");
		if (parts.length != 3 || !ADJECTIVE_BY_KEY.containsKey(parts[0]) || !NOUN_BY_KEY.containsKey(parts[1])) {
			return key;
		}
		Adjective adj = ADJECTIVE_BY_KEY.get(parts[0]);
		Noun noun = NOUN_BY_KEY.get(parts[1]);
		String number = parts[2];
		return switch (contentLocale) {
			case "fr" -> noun.fr() + "_" + (noun.frGender() == Gender.F ? adj.frF() : adj.frM()) + "_" + number;
			case "ar-TN" -> noun.ar() + "_" + (noun.arGender() == Gender.F ? adj.arF() : adj.arM()) + "_" + number;
			default -> adj.en() + "_" + noun.en() + "_" + number;
		};
	}

	/**
	 * A pseudonym chosen by the user, tidied up (NFC, spaces turned into single {@code _}) or rejected with
	 * 400: 3 to 24 characters among letters, digits and {@code _ . - '}, at least two letters, at most four
	 * digits, no insult, nothing that looks like the service, its staff or a generated pseudonym.
	 */
	static String normalizeCustom(String raw) {
		String name = Normalizer.normalize(raw, Normalizer.Form.NFC).strip()
				.replaceAll("[\\s_]+", "_")
				.replaceAll("^_+|_+$", "");
		int length = name.codePointCount(0, name.length());
		if (length < CUSTOM_MIN_LENGTH || length > CUSTOM_MAX_LENGTH || !CUSTOM_CHARS.matcher(name).matches()
				|| name.codePoints().filter(Character::isLetter).count() < 2
				|| name.codePoints().filter(Character::isDigit).count() > CUSTOM_MAX_DIGITS) {
			throw ApiException.badRequest("pseudonym.invalid", CUSTOM_MIN_LENGTH, CUSTOM_MAX_LENGTH);
		}
		if (InsultFilter.isOffensive(name)) {
			throw ApiException.badRequest("pseudonym.offensive");
		}
		// without accents, harakat, digits or punctuation: "Modé-rateur" is "moderateur"
		String bare = InsultFilter.fold(name).replaceAll("[^\\p{L}]", "");
		if (RESERVED.stream().anyMatch(bare::contains) || looksGenerated(name)) {
			throw ApiException.badRequest("pseudonym.reserved");
		}
		return name;
	}

	/** "Jasmin_Tranquille_42", in any language and order: it could pass for someone else's generated name. */
	private static boolean looksGenerated(String name) {
		String[] parts = InsultFilter.fold(name).split("[_ .'-]+");
		if (parts.length != 3 || !parts[2].matches("\\p{Nd}+")) {
			return false;
		}
		return GENERATED_WORDS.contains(parts[0]) && GENERATED_WORDS.contains(parts[1]);
	}
}
