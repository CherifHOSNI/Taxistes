package tn.taxistes.moderation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.moderation.ModerationDtos.StaffSetupLink;

/**
 * Creates the first administrator of an empty install from {@code taxistes.staff.bootstrap-admin-email}
 * and logs its setup link once. The token is in the URL fragment, so it never reaches a server log.
 */
@Component
class StaffBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(StaffBootstrap.class);

	private final StaffAuthService staff;
	private final String email;

	StaffBootstrap(StaffAuthService staff, TaxistesProperties props) {
		this.staff = staff;
		this.email = props.staff().bootstrapAdminEmail();
	}

	@Override
	public void run(ApplicationArguments args) {
		if (email == null || email.isBlank()) {
			return;
		}
		StaffSetupLink link = staff.bootstrap(email);
		if (link != null) {
			log.warn("First administrator {} created. Open <web>/admin/setup#{} before {} to set it up.",
					link.staff().email(), link.setupToken(), link.expiresAt());
		}
	}
}
