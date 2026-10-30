package tn.taxistes.attestation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import tn.taxistes.common.ApiException;

/** The localised 403 of a rejected token. The reason is logged, never sent: it would help forgers. */
final class AttestationFailure {

	private static final Logger log = LoggerFactory.getLogger(AttestationFailure.class);

	private AttestationFailure() {
	}

	static ApiException of(String reason) {
		log.info("Attestation rejected: {}", reason);
		return ApiException.forbidden("attestation.failed");
	}

	/** The verdict service could not be reached: the client should retry, not give up. */
	static ApiException unavailable(String service, Exception cause) {
		log.warn("{} unavailable: {}", service, cause.toString());
		return ApiException.unavailable("attestation.unavailable", 30);
	}
}
