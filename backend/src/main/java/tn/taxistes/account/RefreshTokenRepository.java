package tn.taxistes.account;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

	Optional<RefreshToken> findByTokenHash(String tokenHash);

	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :now where t.deviceId = :deviceId and t.revokedAt is null")
	int revokeAllForDevice(@Param("deviceId") UUID deviceId, @Param("now") Instant now);

	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
	int revokeAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);

	/** Retention: expired tokens and tokens revoked before the cutoff serve no purpose. */
	@Modifying
	@Query("delete from RefreshToken t where t.expiresAt < :cutoff or t.revokedAt < :cutoff")
	int deleteStale(@Param("cutoff") Instant cutoff);
}
