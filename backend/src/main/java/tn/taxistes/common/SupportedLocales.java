package tn.taxistes.common;

import java.util.List;
import java.util.Locale;

/**
 * The three UI languages. Tunisian dialect is tagged {@code ar-TN}; any Arabic request
 * ({@code ar}, {@code ar-TN}, …) is served the Tunisian strings.
 */
public final class SupportedLocales {

	public static final Locale ENGLISH = Locale.ENGLISH;
	public static final Locale FRENCH = Locale.FRENCH;
	public static final Locale TUNISIAN = Locale.forLanguageTag("ar-TN");

	public static final List<Locale> ALL = List.of(ENGLISH, FRENCH, TUNISIAN, Locale.forLanguageTag("ar"));

	private SupportedLocales() {
	}

	/** Collapses any resolved locale onto one of the three content locales stored in the DB. */
	public static String contentLocale(Locale locale) {
		if (locale == null) {
			return "en";
		}
		return switch (locale.getLanguage()) {
			case "fr" -> "fr";
			case "ar" -> "ar-TN";
			default -> "en";
		};
	}
}
