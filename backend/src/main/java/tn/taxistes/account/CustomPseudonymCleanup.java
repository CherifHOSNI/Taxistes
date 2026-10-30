package tn.taxistes.account;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;

/**
 * Brings the pseudonyms users chose in line with the current rules at every start, so a rule or an insult
 * added later also applies to names saved before it. A name that only needs tidying up ("Ali Ben" becomes
 * "Ali_Ben") is kept, with "_2", "_3"… when another account already holds the result; a name that breaks
 * the rules is dropped and the account shows its generated pseudonym again.
 */
@Component
class CustomPseudonymCleanup implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(CustomPseudonymCleanup.class);
	private static final int MAX_SUFFIX = 9;

	private final AppUserRepository users;

	CustomPseudonymCleanup(AppUserRepository users) {
		this.users = users;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		int renamed = 0;
		int dropped = 0;
		// oldest first: when two names tidy up to the same one, the older account keeps it
		for (AppUser user : users.findByCustomPseudonymIsNotNullOrderByCreatedAt()) {
			String current = user.getCustomPseudonym();
			String fixed = conforming(user, current);
			if (current.equals(fixed)) {
				continue;
			}
			user.setCustomPseudonym(fixed);
			if (fixed == null) {
				dropped++;
			}
			else {
				renamed++;
			}
		}
		if (renamed + dropped > 0) {
			log.info("Chosen pseudonyms brought in line with the rules: {} reformatted, {} dropped", renamed, dropped);
		}
	}

	/** The name under the current rules, unique among other accounts; null when it cannot be kept. */
	private String conforming(AppUser user, String current) {
		String name;
		try {
			name = Pseudonyms.normalizeCustom(current);
		}
		catch (ApiException e) {
			return null;
		}
		if (!users.customPseudonymTakenByOther(name, user.getId())) {
			return name;
		}
		for (int i = 2; i <= MAX_SUFFIX; i++) {
			String suffix = "_" + i;
			String base = name.codePointCount(0, name.length()) + suffix.length() > Pseudonyms.CUSTOM_MAX_LENGTH
					? name.substring(0, name.offsetByCodePoints(0, Pseudonyms.CUSTOM_MAX_LENGTH - suffix.length()))
					: name;
			String candidate;
			try {
				candidate = Pseudonyms.normalizeCustom(base + suffix);
			}
			catch (ApiException e) {
				return null; // e.g. the suffix makes one digit too many
			}
			if (!users.customPseudonymTakenByOther(candidate, user.getId())) {
				return candidate;
			}
		}
		return null;
	}
}
