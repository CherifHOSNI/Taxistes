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
	private Integer retryAfterSeconds;

	public ApiException(HttpStatus status, String messageKey, Object... args) {
		super(messageKey);
		this.status = status;
		this.messageKey = messageKey;
		this.args = args;
	}

	/** A temporary failure: the response carries {@code Retry-After}. */
	public static ApiException unavailable(String messageKey, int retryAfterSeconds) {
		ApiException e = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, messageKey);
		e.retryAfterSeconds = retryAfterSeconds;
		return e;
	}

	public static ApiException forbidden(String messageKey, Object... args) {
		return new ApiException(HttpStatus.FORBIDDEN, messageKey, args);
	}

	public static ApiException conflict(String messageKey, Object... args) {
		return new ApiException(HttpStatus.CONFLICT, messageKey, args);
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

	public Integer retryAfterSeconds() {
		return retryAfterSeconds;
	}
}
