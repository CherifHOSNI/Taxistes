package tn.taxistes.report;

import java.util.Locale;

public enum ClientPlatform {
	IOS, ANDROID, WEB;

	/** Lenient parse of the {@code X-Client-Platform} header; unknown values are simply dropped. */
	public static ClientPlatform fromHeader(String value) {
		if (value == null) {
			return null;
		}
		try {
			return valueOf(value.trim().toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			return null;
		}
	}
}
