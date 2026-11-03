package tn.taxistes.help;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "General information on a taxi passenger's rights, in the caller's language. Not legal advice.")
public record RightsDto(
		@Schema(example = "fr") String locale,
		String title,
		String intro,
		@Schema(description = "True while the text has not been validated by a lawyer: clients show a warning")
		boolean provisional,
		@Schema(description = "Last change of the text") LocalDate updatedOn,
		List<Section> sections) {

	public record Section(@Schema(example = "meter") String id, String title, List<String> paragraphs) {
	}
}
