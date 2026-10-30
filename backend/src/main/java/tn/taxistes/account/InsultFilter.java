package tn.taxistes.account;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Refuses public names that contain an insult, in French, English or Tunisian derja (Arabizi or Arabic script).
 * The words live in {@code moderation/insults.txt}, which explains the matching rules.
 */
final class InsultFilter {

	private static final String LIST = "/moderation/insults.txt";

	/** Look-alike digits; Arabizi digits (3, 5, 7, 9) keep their meaning in the other reading. */
	private static final String LEET_FROM = "0134578";
	private static final String LEET_TO = "oieastb";

	private static final Pattern FRAGMENTS;
	private static final Pattern WORDS;

	static {
		List<String> fragments = new ArrayList<>();
		List<String> words = new ArrayList<>();
		for (String line : lines()) {
			String entry = line.strip();
			if (entry.isEmpty() || entry.startsWith("#")) {
				continue;
			}
			if (entry.startsWith("=")) {
				words.add(regex(fold(entry.substring(1))));
			}
			else {
				fragments.add(regex(fold(entry)));
			}
		}
		FRAGMENTS = Pattern.compile(String.join("|", fragments));
		WORDS = Pattern.compile(String.join("|", words));
	}

	private InsultFilter() {
	}

	static boolean isOffensive(String name) {
		String folded = fold(name);
		return Stream.of(folded, leet(folded)).anyMatch(InsultFilter::matches);
	}

	private static boolean matches(String text) {
		List<String> tokens = List.of(text.split("[^\\p{L}\\p{Nd}]+"));
		String joined = String.join("", tokens);
		if (FRAGMENTS.matcher(joined).find()) {
			return true;
		}
		// whole words: each token, the token without its digits around ("pd92"), and all tokens glued ("p_d")
		return Stream.concat(Stream.of(joined), tokens.stream().flatMap(t -> Stream.of(t, t.replaceAll("^\\p{Nd}+|\\p{Nd}+$", ""))))
				.anyMatch(t -> !t.isEmpty() && WORDS.matcher(t).matches());
	}

	/** Lower case, no accents, harakat or tatweel; أ إ آ → ا, ة → ه, ى → ي. */
	static String fold(String s) {
		return Normalizer.normalize(s, Normalizer.Form.NFD)
				.toLowerCase(Locale.ROOT)
				.replaceAll("[\\p{M}\\u0640]", "")
				.replace('ة', 'ه')
				.replace('ى', 'ي');
	}

	private static String leet(String s) {
		StringBuilder b = new StringBuilder(s.length());
		for (char c : s.toCharArray()) {
			int i = LEET_FROM.indexOf(c);
			b.append(i < 0 ? c : LEET_TO.charAt(i));
		}
		return b.toString();
	}

	/** Each letter may be repeated: "fuck" also catches "fuuuck". */
	private static String regex(String entry) {
		return entry.codePoints()
				.mapToObj(cp -> Character.toString(cp) + "+") // entries are letters and digits only
				.collect(Collectors.joining("", "(?:", ")"));
	}

	private static List<String> lines() {
		try (InputStream in = InsultFilter.class.getResourceAsStream(LIST)) {
			if (in == null) {
				throw new IllegalStateException(LIST + " is missing");
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
