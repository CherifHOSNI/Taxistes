package tn.taxistes.account;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tn.taxistes.common.TaxistesProperties;

/** Single-use login nonces, kept in the database so any instance can verify them. */
@Repository
class ChallengeStore {

	record Challenge(String value, Instant expiresAt) {
	}

	private final JdbcClient jdbc;
	private final TaxistesProperties props;

	ChallengeStore(JdbcClient jdbc, TaxistesProperties props) {
		this.jdbc = jdbc;
		this.props = props;
	}

	Challenge issue() {
		Challenge challenge = new Challenge(Secrets.token(), Instant.now().plus(props.auth().challengeTtl()));
		jdbc.sql("INSERT INTO auth_challenge (nonce, expires_at) VALUES (:nonce, :expires)")
				.param("nonce", challenge.value())
				.param("expires", Timestamp.from(challenge.expiresAt()))
				.update();
		return challenge;
	}

	/** True exactly once per issued, unexpired challenge — the row is deleted either way. */
	boolean consume(String nonce) {
		if (nonce == null || nonce.length() > 64) {
			return false;
		}
		return jdbc.sql("DELETE FROM auth_challenge WHERE nonce = :nonce AND expires_at > now()")
				.param("nonce", nonce)
				.update() == 1;
	}

	int purgeExpired() {
		return jdbc.sql("DELETE FROM auth_challenge WHERE expires_at <= now()").update();
	}
}
