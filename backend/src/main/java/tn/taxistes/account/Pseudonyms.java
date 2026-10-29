package tn.taxistes.account;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Random "adjective + animal + number" pseudonyms. The database stores a language-neutral key
 * such as {@code calm-dolphin-42}, rendered on the way out in the caller's language with
 * grammatical gender agreement:
 * <ul>
 * <li>en: {@code Calm Dolphin 42}</li>
 * <li>fr: {@code Dauphin Calme 42}, {@code Chouette Joyeuse 7}</li>
 * <li>ar-TN: {@code دلفين هادي 42}, {@code غزالة هادية 7}</li>
 * </ul>
 * Words are never removed from these lists, or existing keys would no longer render.
 */
final class Pseudonyms {

	static final int MAX_NUMBER = 9999;

	enum Gender {
		M, F
	}

	record Animal(String key, String en, String fr, Gender frGender, String ar, Gender arGender) {
	}

	record Adjective(String key, String en, String frM, String frF, String arM, String arF) {
	}

	static final List<Animal> ANIMALS = List.of(
			new Animal("dolphin", "Dolphin", "Dauphin", Gender.M, "دلفين", Gender.M),
			new Animal("gazelle", "Gazelle", "Gazelle", Gender.F, "غزالة", Gender.F),
			new Animal("falcon", "Falcon", "Faucon", Gender.M, "صقر", Gender.M),
			new Animal("camel", "Camel", "Chameau", Gender.M, "جمل", Gender.M),
			new Animal("owl", "Owl", "Chouette", Gender.F, "بومة", Gender.F),
			new Animal("fox", "Fox", "Renard", Gender.M, "ثعلب", Gender.M),
			new Animal("turtle", "Turtle", "Tortue", Gender.F, "فكرونة", Gender.F),
			new Animal("hedgehog", "Hedgehog", "Hérisson", Gender.M, "قنفود", Gender.M),
			new Animal("stork", "Stork", "Cigogne", Gender.F, "بلّارج", Gender.M),
			new Animal("flamingo", "Flamingo", "Flamant", Gender.M, "بشروش", Gender.M),
			new Animal("lion", "Lion", "Lion", Gender.M, "سبع", Gender.M),
			new Animal("eagle", "Eagle", "Aigle", Gender.M, "نسر", Gender.M),
			new Animal("sparrow", "Sparrow", "Moineau", Gender.M, "عصفور", Gender.M),
			new Animal("octopus", "Octopus", "Pieuvre", Gender.F, "قرنيط", Gender.M),
			new Animal("rabbit", "Rabbit", "Lapin", Gender.M, "أرنب", Gender.M),
			new Animal("horse", "Horse", "Cheval", Gender.M, "حصان", Gender.M),
			new Animal("bee", "Bee", "Abeille", Gender.F, "نحلة", Gender.F),
			new Animal("seagull", "Seagull", "Mouette", Gender.F, "نورس", Gender.M),
			new Animal("tuna", "Tuna", "Thon", Gender.M, "تن", Gender.M),
			new Animal("fennec", "Fennec", "Fennec", Gender.M, "فنك", Gender.M),
			new Animal("cat", "Cat", "Chat", Gender.M, "قطوس", Gender.M),
			new Animal("swallow", "Swallow", "Hirondelle", Gender.F, "خطّيفة", Gender.F),
			new Animal("goldfinch", "Goldfinch", "Chardonneret", Gender.M, "مقنين", Gender.M));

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
			new Adjective("loyal", "Loyal", "Loyal", "Loyale", "وفي", "وفية"));

	private static final Map<String, Animal> ANIMAL_BY_KEY = ANIMALS.stream()
			.collect(Collectors.toUnmodifiableMap(Animal::key, Function.identity()));
	private static final Map<String, Adjective> ADJECTIVE_BY_KEY = ADJECTIVES.stream()
			.collect(Collectors.toUnmodifiableMap(Adjective::key, Function.identity()));

	private static final SecureRandom RANDOM = new SecureRandom();

	private Pseudonyms() {
	}

	/** A fresh random key; uniqueness is checked by the caller against the database. */
	static String randomKey() {
		Adjective adj = ADJECTIVES.get(RANDOM.nextInt(ADJECTIVES.size()));
		Animal animal = ANIMALS.get(RANDOM.nextInt(ANIMALS.size()));
		return adj.key() + "-" + animal.key() + "-" + (1 + RANDOM.nextInt(MAX_NUMBER));
	}

	/** Renders a stored key in one of the content locales ({@code en | fr | ar-TN}). */
	static String render(String key, String contentLocale) {
		String[] parts = key.split("-");
		if (parts.length != 3 || !ADJECTIVE_BY_KEY.containsKey(parts[0]) || !ANIMAL_BY_KEY.containsKey(parts[1])) {
			return key;
		}
		Adjective adj = ADJECTIVE_BY_KEY.get(parts[0]);
		Animal animal = ANIMAL_BY_KEY.get(parts[1]);
		String number = parts[2];
		return switch (contentLocale) {
			case "fr" -> animal.fr() + " " + (animal.frGender() == Gender.F ? adj.frF() : adj.frM()) + " " + number;
			case "ar-TN" -> animal.ar() + " " + (animal.arGender() == Gender.F ? adj.arF() : adj.arM()) + " " + number;
			default -> adj.en() + " " + animal.en() + " " + number;
		};
	}
}
