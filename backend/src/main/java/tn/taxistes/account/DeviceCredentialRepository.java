package tn.taxistes.account;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface DeviceCredentialRepository extends JpaRepository<DeviceCredential, UUID> {

	Optional<DeviceCredential> findByKeyThumbprint(String keyThumbprint);

	List<DeviceCredential> findByUserIdAndRevokedAtIsNullOrderByCreatedAt(UUID userId);

	@Modifying
	@Query("update DeviceCredential d set d.revokedAt = :now where d.userId = :userId and d.revokedAt is null")
	int revokeAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);
}
