package tn.taxistes.privacy;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import tn.taxistes.common.Folding;
import tn.taxistes.taxi.PlateNormalizer;

/**
 * Personal data in the free text of reports and flags (plan Phase 8).
 *
 * <p>Contact data has no use for moderators and is often the author's own, so it is replaced before the text is
 * stored, for good: phone and identity card numbers (both 8 digits in Tunisia, so they are told apart by nobody
 * and masked alike), e-mail addresses, links and {@code @accounts}. First names cannot be told from ordinary words
 * reliably ("Salem", "Nour", "Amel"), so they are only pointed out to moderators ({@link #nameHints}).
 */
public final class PersonalData {

	public enum Kind {
		/** A phone or identity card number. */
		NUMBER,
		EMAIL,
		LINK,
		/** A social network handle such as {@code @someone}. */
		ACCOUNT
	}

	public record Masked(String text, Set<Kind> kinds) {
	}

	/** A part of the text, {@code start} inclusive and {@code end} exclusive, in UTF-16 units like JavaScript. */
	public record Span(int start, int end) {
	}

	private static final String NAMES = "/moderation/first-names.txt";

	private static final Pattern EMAIL = Pattern.compile("[\\p{L}\\p{Nd}._%+-]+@[\\p{L}\\p{Nd}-]+(?:\\.[\\p{L}\\p{Nd}-]+)*\\.\\p{L}{2,}");

	private static final Pattern LINK = Pattern.compile("(?i)(?:https?://|www\\.)\\S+"
			+ "|(?<![\\p{L}\\p{Nd}@.-])[\\p{L}\\p{Nd}-]+(?:\\.[\\p{L}\\p{Nd}-]+)*\\.(?:com|tn|net|org|fr|me|io|ly|gl|info|biz)"
			+ "(?![\\p{L}\\p{Nd}])(?:/\\S*)?");

	private static final Pattern ACCOUNT = Pattern.compile("(?<![\\p{L}\\p{Nd}])@[\\p{L}\\p{Nd}_.]{3,}");

	/**
	 * Eight digits, run together or grouped as people write phone numbers (98 123 456, 98.12.34.56), with an
	 * optional +216 / 00216 / 216. Dates (12.03.2025) and prices (1 500 000) group differently, and plates have
	 * at most seven digits. Applied to {@link PlateNormalizer#asciiDigits}, so Arabic digits count too.
	 */
	private static final Pattern NUMBER = Pattern.compile("(?<!\\d)(?:(?:(?:\\+|00)\\s?)?216[\\s.-]?)?"
			+ "(?:\\d{8}|\\d{2}[\\s.-]\\d{3}[\\s.-]\\d{3}|\\d{2}[\\s.-]\\d{2}[\\s.-]\\d{2}[\\s.-]\\d{2})(?!\\d)");

	/** The word after one of these is a name, whatever it is: "il s'appelle Kaïs", "esmou Hamdi". */
	private static final Set<String> NAME_CUES = Set.of("appelle", "appele", "appellait", "nomme", "prenom", "named",
			"esmou", "esmo", "ismou", "ismo", "esmha", "ismha", "اسمو", "اسمه", "اسمها");

	private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{Nd}]*\\p{L}[\\p{L}\\p{M}\\p{Nd}]*");

	private static final Set<String> FIRST_NAMES = firstNames();

	private PersonalData() {
	}

	/**
	 * Replaces contact data with the placeholder of its kind. The placeholders hold no digit, @ or dot, so
	 * masking a masked text changes nothing.
	 */
	public static Masked mask(String text, Function<Kind, String> placeholder) {
		if (text == null || text.isEmpty()) {
			return new Masked(text, Set.of());
		}
		Set<Kind> kinds = EnumSet.noneOf(Kind.class);
		String out = text;
		// e-mails before links ("ali@gmail.com" ends like a link), links before numbers (wa.me/21698123456)
		out = replace(out, out, EMAIL, Kind.EMAIL, placeholder, kinds);
		out = replace(out, out, LINK, Kind.LINK, placeholder, kinds);
		out = replace(out, out, ACCOUNT, Kind.ACCOUNT, placeholder, kinds);
		out = replace(out, PlateNormalizer.asciiDigits(out), NUMBER, Kind.NUMBER, placeholder, kinds);
		return new Masked(out, kinds);
	}

	/** Matches in {@code searched}, which has the same length and indices as {@code text}, replaced in {@code text}. */
	private static String replace(String text, String searched, Pattern pattern, Kind kind,
			Function<Kind, String> placeholder, Set<Kind> kinds) {
		Matcher m = pattern.matcher(searched);
		StringBuilder out = new StringBuilder(text.length());
		int last = 0;
		while (m.find()) {
			out.append(text, last, m.start()).append(placeholder.apply(kind));
			last = m.end();
			kinds.add(kind);
		}
		return last == 0 ? text : out.append(text, last, text.length()).toString();
	}

	/** Words that look like a first name, for moderators to check. Nothing is changed. */
	public static List<Span> nameHints(String text) {
		if (text == null || text.isEmpty()) {
			return List.of();
		}
		List<Span> hints = new ArrayList<>();
		Matcher m = WORD.matcher(text);
		boolean afterCue = false;
		while (m.find()) {
			String word = Folding.fold(m.group());
			if (afterCue || FIRST_NAMES.contains(word)) {
				hints.add(new Span(m.start(), m.end()));
			}
			afterCue = NAME_CUES.contains(word);
		}
		return hints;
	}

	private static Set<String> firstNames() {
		try (InputStream in = PersonalData.class.getResourceAsStream(NAMES)) {
			if (in == null) {
				throw new IllegalStateException(NAMES + " is missing");
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
					.map(String::strip)
					.filter(line -> !line.isEmpty() && !line.startsWith("#"))
					.map(Folding::fold)
					.collect(Collectors.toUnmodifiableSet());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
