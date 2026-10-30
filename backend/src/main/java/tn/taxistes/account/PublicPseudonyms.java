package tn.taxistes.account;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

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

	/** The pseudonyms of several accounts at once; unknown, erased and suspended ones are left out. */
	@Transactional(readOnly = true)
	public Map<UUID, String> of(Collection<UUID> userIds, String contentLocale) {
		List<UUID> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
		return users.findAllById(ids).stream()
				.filter(u -> u.getStatus() == AppUser.Status.ACTIVE)
				.collect(Collectors.toMap(AppUser::getId, u -> u.displayPseudonym(contentLocale)));
	}
}
