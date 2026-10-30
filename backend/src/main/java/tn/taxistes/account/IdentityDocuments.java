package tn.taxistes.account;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tn.taxistes.account.AccountDtos.IdentityDocumentStatus;
import tn.taxistes.account.AccountDtos.IdentityDocumentType;
import tn.taxistes.common.ApiException;
import tn.taxistes.security.Hashing;

/**
 * The identity document an account may declare (CIN or student card) to make its reports more credible.
 * Only a keyed hash of the normalised number is stored: the number is not verified and cannot be read back,
 * the hash only stops one document from vouching for several accounts.
 */
@Component
class IdentityDocuments {

	private static final Pattern CIN = Pattern.compile("\\d{8}");
	private static final Pattern STUDENT_CARD = Pattern.compile("[A-Z0-9]{4,20}");

	private final JdbcClient jdbc;
	private final Hashing hashing;

	IdentityDocuments(JdbcClient jdbc, Hashing hashing) {
		this.jdbc = jdbc;
		this.hashing = hashing;
	}

	Optional<IdentityDocumentStatus> find(UUID userId) {
		return jdbc.sql("SELECT doc_type, declared_at FROM user_identity_document WHERE user_id = :id")
				.param("id", userId)
				.query((rs, i) -> new IdentityDocumentStatus(IdentityDocumentType.valueOf(rs.getString("doc_type")),
						rs.getObject("declared_at", OffsetDateTime.class).toInstant()))
				.optional();
	}

	/** Replaces the account's document. 409 when another account already declared the same one. */
	void declare(UUID userId, IdentityDocumentType type, String number) {
		String hash = hashing.stable("identity-document:" + type + ":" + normalize(type, number));
		boolean taken = jdbc.sql("SELECT count(*) FROM user_identity_document WHERE doc_hash = :hash AND user_id <> :id")
				.param("hash", hash).param("id", userId).query(Long.class).single() > 0;
		if (taken) {
			throw new ApiException(HttpStatus.CONFLICT, "identity.document.taken");
		}
		jdbc.sql("""
				INSERT INTO user_identity_document (user_id, doc_type, doc_hash, declared_at)
				VALUES (:id, :type, :hash, :now)
				ON CONFLICT (user_id) DO UPDATE SET doc_type = :type, doc_hash = :hash, declared_at = :now
				""")
				.param("id", userId).param("type", type.name()).param("hash", hash)
				.param("now", java.sql.Timestamp.from(Instant.now()))
				.update();
	}

	void remove(UUID userId) {
		jdbc.sql("DELETE FROM user_identity_document WHERE user_id = :id").param("id", userId).update();
	}

	/** CIN: 8 digits. Student card: 4 to 20 letters or digits. Spaces and dashes are ignored. */
	static String normalize(IdentityDocumentType type, String number) {
		String n = number == null ? "" : number.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
		boolean valid = switch (type) {
			case CIN -> CIN.matcher(n).matches();
			case STUDENT_CARD -> STUDENT_CARD.matcher(n).matches();
		};
		if (!valid) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "identity.document.invalid");
		}
		return n;
	}
}
