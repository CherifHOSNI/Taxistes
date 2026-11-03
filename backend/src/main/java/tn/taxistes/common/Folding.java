package tn.taxistes.common;

import java.text.Normalizer;
import java.util.Locale;

/** How word lists are compared with what people type, in Latin and Arabic script. */
public final class Folding {

	private Folding() {
	}

	/** Lower case, no accents, harakat or tatweel; أ إ آ → ا, ة → ه, ى → ي. */
	public static String fold(String s) {
		return Normalizer.normalize(s, Normalizer.Form.NFD)
				.toLowerCase(Locale.ROOT)
				.replaceAll("[\\p{M}\\u0640]", "")
				.replace('ة', 'ه')
				.replace('ى', 'ي');
	}
}
