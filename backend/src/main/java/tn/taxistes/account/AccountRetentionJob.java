package tn.taxistes.account;

import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Hourly purge of expired challenges and of refresh tokens that can no longer be used. */
@Component
class AccountRetentionJob {

	/** Rotated tokens are kept this long so that re-use of a leaked token is still detected. */
	static final Duration REVOKED_TOKEN_RETENTION = Duration.ofDays(30);

	private static final Logger log = LoggerFactory.getLogger(AccountRetentionJob.class);

	private final ChallengeStore challenges;
	private final RefreshTokenRepository refreshTokens;

	AccountRetentionJob(ChallengeStore challenges, RefreshTokenRepository refreshTokens) {
		this.challenges = challenges;
		this.refreshTokens = refreshTokens;
	}

	@Scheduled(cron = "0 17 * * * *", zone = "UTC")
	@Transactional
	public void purge() {
		int challengesPurged = challenges.purgeExpired();
		int tokensPurged = refreshTokens.deleteStale(Instant.now().minus(REVOKED_TOKEN_RETENTION));
		log.debug("Retention: {} challenges, {} refresh tokens purged", challengesPurged, tokensPurged);
	}
}
