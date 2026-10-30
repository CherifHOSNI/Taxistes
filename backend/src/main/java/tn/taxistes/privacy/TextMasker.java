package tn.taxistes.privacy;

import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import tn.taxistes.common.SupportedLocales;
import tn.taxistes.privacy.PersonalData.Masked;

/** {@link PersonalData#mask} with placeholders in one of the three content languages. */
@Component
public class TextMasker {

	private final MessageSource messages;

	TextMasker(MessageSource messages) {
		this.messages = messages;
	}

	/**
	 * @param maxLength the column size: a placeholder can be longer than what it replaces
	 */
	public Masked mask(String text, Locale locale, int maxLength) {
		Locale content = Locale.forLanguageTag(SupportedLocales.contentLocale(locale));
		Masked masked = PersonalData.mask(text,
				kind -> messages.getMessage("text.masked." + kind.name(), null, content));
		String out = masked.text();
		if (out != null && out.length() > maxLength) {
			out = out.substring(0, Character.isHighSurrogate(out.charAt(maxLength - 1)) ? maxLength - 1 : maxLength);
		}
		return new Masked(out, masked.kinds());
	}
}
