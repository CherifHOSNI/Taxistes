package tn.taxistes.account;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AppUserRepository extends JpaRepository<AppUser, UUID> {

	int PSEUDONYM_ATTEMPTS = 20;

	boolean existsByPseudonym(String pseudonym);

	List<AppUser> findByCustomPseudonymIsNotNullOrderByCreatedAt();

	@Query("select count(u) > 0 from AppUser u where lower(u.customPseudonym) = lower(:name) and u.id <> :id")
	boolean customPseudonymTakenByOther(String name, UUID id);

	/** A random pseudonym key not used by anyone yet (~11 M combinations, see {@link Pseudonyms#combinations()}). */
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
