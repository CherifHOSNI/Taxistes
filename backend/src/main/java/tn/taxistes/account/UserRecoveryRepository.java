package tn.taxistes.account;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface UserRecoveryRepository extends JpaRepository<UserRecovery, UUID> {

	Optional<UserRecovery> findByRecoveryCodeHash(String recoveryCodeHash);

	Optional<UserRecovery> findByEmailHash(String emailHash);
}
