package tn.taxistes.privacy;

import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.report.Report;

/**
 * Masks contact data in the free text saved before masking existed, or before a rule was added, at every start
 * (like the pseudonym cleanup). Masking is idempotent, and a cheap SQL test skips the texts that cannot hold any.
 */
@Component
class PersonalDataBackfill implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(PersonalDataBackfill.class);

	/** Every text {@link PersonalData#mask} could change matches this, and few others do. */
	private static final String CANDIDATE = "'[0-9٠-٩۰-۹@]|www\\.|https?://|\\.(com|tn|net|org|fr|me|io|ly|gl|info|biz)'";

	/** {@code report_flag.comment} (V6). */
	private static final int FLAG_COMMENT_LENGTH = 500;

	private final JdbcClient jdbc;
	private final TextMasker masker;

	PersonalDataBackfill(JdbcClient jdbc, TextMasker masker) {
		this.jdbc = jdbc;
		this.masker = masker;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		int descriptions = backfill("report", "other_description", "language", Report.DESCRIPTION_LENGTH);
		int comments = backfill("report_flag", "comment", null, FLAG_COMMENT_LENGTH);
		if (descriptions + comments > 0) {
			log.info("Contact data masked in {} report descriptions and {} flag comments", descriptions, comments);
		}
	}

	/** @param languageColumn the language of the placeholders; English when null */
	private int backfill(String table, String column, String languageColumn, int maxLength) {
		var rows = jdbc.sql("SELECT id, %s AS text, %s AS lang FROM %s WHERE %s ~* %s"
				.formatted(column, languageColumn == null ? "'en'" : languageColumn, table, column, CANDIDATE))
				.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("text"), rs.getString("lang")))
				.list();
		int changed = 0;
		for (Row row : rows) {
			String masked = masker.mask(row.text(), Locale.forLanguageTag(row.lang()), maxLength).text();
			if (!masked.equals(row.text())) {
				jdbc.sql("UPDATE %s SET %s = :text WHERE id = :id".formatted(table, column))
						.param("text", masked)
						.param("id", row.id())
						.update();
				changed++;
			}
		}
		return changed;
	}

	private record Row(UUID id, String text, String lang) {
	}
}
