package tn.taxistes.moderation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface StaffAccountRepository extends JpaRepository<StaffAccount, UUID> {

	Optional<StaffAccount> findByEmail(String email);

	Optional<StaffAccount> findBySetupTokenHash(String setupTokenHash);

	List<StaffAccount> findAllByOrderByCreatedAtAsc();
}
