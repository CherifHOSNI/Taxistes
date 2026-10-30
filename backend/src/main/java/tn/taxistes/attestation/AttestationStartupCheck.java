package tn.taxistes.attestation;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import tn.taxistes.common.TaxistesProperties;

/**
 * Fails fast on attestation settings that would quietly let forged writes through: test mode under the
 * {@code prod} profile, or {@code required} without a verifier for one of the three platforms.
 */
@Component
class AttestationStartupCheck implements InitializingBean {

	private static final Logger log = LoggerFactory.getLogger(AttestationStartupCheck.class);

	private final TaxistesProperties.Attestation config;
	private final Environment env;

	AttestationStartupCheck(TaxistesProperties props, Environment env) {
		this.config = props.attestation();
		this.env = env;
	}

	@Override
	public void afterPropertiesSet() {
		boolean prod = env.acceptsProfiles(Profiles.of("prod"));
		if (config.testMode() && prod) {
			throw new IllegalStateException("taxistes.attestation.test-mode must not be enabled under the prod profile");
		}
		if (config.testMode()) {
			log.warn("Attestation TEST MODE: debug tokens are accepted. Never run production like this.");
		}
		if (!config.required()) {
			if (prod) {
				throw new IllegalStateException("taxistes.attestation.required must be true under the prod profile");
			}
			log.warn("taxistes.attestation.required is off: writes without attestation are accepted.");
			return;
		}
		List<String> missing = new ArrayList<>();
		if (!config.play().configured() && !config.testMode()) {
			missing.add("play.service-account-json");
		}
		if (!config.apple().configured()) {
			missing.add("apple.app-id");
		}
		if (!config.turnstile().configured() && !config.testMode()) {
			missing.add("turnstile.secret");
		}
		if (!missing.isEmpty()) {
			throw new IllegalStateException("taxistes.attestation.required is on but these are not set: " + missing);
		}
	}
}
