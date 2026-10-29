package tn.taxistes.common;

import org.springframework.http.HttpStatus;

/**
 * Business error surfaced to clients as an RFC 9457 problem detail. {@code messageKey} is
 * resolved against {@code messages*.properties} in the caller's language.
 */
public class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String messageKey;
	private final transient Object[] args;

	public ApiException(HttpStatus status, String messageKey, Object... args) {
		super(messageKey);
		this.status = status;
		this.messageKey = messageKey;
		this.args = args;
	}

	public static ApiException badRequest(String messageKey, Object... args) {
		return new ApiException(HttpStatus.BAD_REQUEST, messageKey, args);
	}

	public static ApiException notFound(String messageKey, Object... args) {
		return new ApiException(HttpStatus.NOT_FOUND, messageKey, args);
	}

	public HttpStatus status() {
		return status;
	}

	public String messageKey() {
		return messageKey;
	}

	public Object[] args() {
		return args;
	}
}
