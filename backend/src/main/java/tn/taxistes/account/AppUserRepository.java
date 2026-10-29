package tn.taxistes.account;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface AppUserRepository extends JpaRepository<AppUser, UUID> {

	int PSEUDONYM_ATTEMPTS = 20;

	boolean existsByPseudonym(String pseudonym);

	/** A random pseudonym key not used by anyone yet (~4.6 M combinations). */
	default String allocatePseudonym() {
		for (int i = 0; i < PSEUDONYM_ATTEMPTS; i++) {
			String key = Pseudonyms.randomKey();
			if (!existsByPseudonym(key)) {
				return key;
			}
		}
		throw new IllegalStateException("Pseudonym space exhausted — add words to Pseudonyms");
	}
}
