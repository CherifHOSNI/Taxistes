package tn.taxistes.account;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The pseudonym shown next to a user's public content, such as the author of a report. */
@Component
public class PublicPseudonyms {

	private final AppUserRepository users;

	PublicPseudonyms(AppUserRepository users) {
		this.users = users;
	}

	/** Empty for an unknown or erased account, and for a suspended one. */
	@Transactional(readOnly = true)
	public Optional<String> of(UUID userId, String contentLocale) {
		if (userId == null) {
			return Optional.empty();
		}
		return users.findById(userId)
				.filter(u -> u.getStatus() == AppUser.Status.ACTIVE)
				.map(u -> u.displayPseudonym(contentLocale));
	}
}
