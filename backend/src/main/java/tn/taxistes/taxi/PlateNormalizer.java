package tn.taxistes.taxi;

import java.util.Locale;
import java.util.Optional;

/**
 * Canonical forms for the two ways a citizen can identify a taxi.
 *
 * <p>Tunisian plates read {@code 123 تونس 4567} or {@code 123 TU 4567}; both become
 * {@code 123TU4567}. Digits may be typed in Arabic-Indic ({@code ١٢٣}) or Extended
 * Arabic-Indic ({@code ۱۲۳}) form. Nothing is rejected here beyond garbage — a wrong plate
 * is still a useful report, it just does not aggregate onto a taxi.
 */
public final class PlateNormalizer {

	private static final int MIN_PLATE = 3;
	private static final int MAX_PLATE = 16;
	private static final int MAX_NUMBER = 6;

	private PlateNormalizer() {
	}

	public static Optional<String> normalizePlate(String raw) {
		if (raw == null || raw.isBlank()) {
			return Optional.empty();
		}
		String s = asciiDigits(raw)
				.replace("تونس", "TU")
				.toUpperCase(Locale.ROOT)
				.replaceAll("[^A-Z0-9]", "");
		return s.length() < MIN_PLATE || s.length() > MAX_PLATE ? Optional.empty() : Optional.of(s);
	}

	public static Optional<String> normalizeNumber(String raw) {
		if (raw == null || raw.isBlank()) {
			return Optional.empty();
		}
		String s = asciiDigits(raw).replaceAll("[^0-9]", "").replaceFirst("^0+(?=\\d)", "");
		return s.isEmpty() || s.length() > MAX_NUMBER ? Optional.empty() : Optional.of(s);
	}

	/** Arabic digits to ASCII, one char for one char, so indices in the result are indices in {@code s}. */
	public static String asciiDigits(String s) {
		StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= '٠' && c <= '٩') {           // Arabic-Indic
				out.append((char) ('0' + (c - '٠')));
			}
			else if (c >= '۰' && c <= '۹') {      // Extended Arabic-Indic
				out.append((char) ('0' + (c - '۰')));
			}
			else {
				out.append(c);
			}
		}
		return out.toString();
	}
}
