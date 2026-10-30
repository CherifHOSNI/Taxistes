package tn.taxistes.taxonomy;

import java.util.Locale;

import org.springframework.http.HttpStatus;

import tn.taxistes.common.ApiException;

/** Whether a report type describes a problem or praises a taxi. */
public enum Polarity {
	NEGATIVE, POSITIVE;

	/** A {@code polarity} request parameter: NEGATIVE, POSITIVE, or ALL (null); 400 for anything else. */
	public static Polarity parseFilter(String polarity) {
		if ("ALL".equalsIgnoreCase(polarity)) {
			return null;
		}
		try {
			return valueOf(polarity.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "taxonomy.polarity.unknown", polarity);
		}
	}
}
