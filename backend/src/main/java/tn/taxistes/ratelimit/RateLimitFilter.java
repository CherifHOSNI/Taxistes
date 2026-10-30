package tn.taxistes.ratelimit;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.springframework.context.MessageSource;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.security.Hashing;

/**
 * Hourly caps on the anonymous write endpoints: report submission (per network address and per
 * app install), flags, and the citizen and staff auth endpoints (per network address). Buckets are in-memory and keyed by
 * a daily-rotating HMAC, so no address is ever stored and the map is wiped every UTC midnight.
 * Swap the map for a Bucket4j distributed backend when scaling out.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

	static final String REPORTS_PATH = "/api/v1/reports";
	static final String AUTH_PREFIX = "/api/v1/auth/";
	static final String STAFF_AUTH_PREFIX = "/api/v1/admin/auth/";
	/** Declaring a document answers 409 when it is taken: capped like auth, so it cannot probe numbers in bulk. */
	static final String IDENTITY_DOCUMENT_PATH = "/api/v1/me/identity-document";
	private static final Pattern FLAG_PATH = Pattern.compile("/api/v1/reports/[^/]+/flag");
	static final String INSTALL_HEADER = "X-Install-Id";
	private static final Duration WINDOW = Duration.ofHours(1);

	private final TaxistesProperties props;
	private final Hashing hashing;
	private final MessageSource messages;
	private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
	private volatile LocalDate bucketsDay = LocalDate.now(ZoneOffset.UTC);

	public RateLimitFilter(TaxistesProperties props, Hashing hashing, MessageSource messages) {
		this.props = props;
		this.hashing = hashing;
		this.messages = messages;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		if (!HttpMethod.POST.matches(request.getMethod())) {
			return true;
		}
		String path = request.getRequestURI();
		return !(REPORTS_PATH.equals(path) || path.startsWith(AUTH_PREFIX) || path.startsWith(STAFF_AUTH_PREFIX)
				|| IDENTITY_DOCUMENT_PATH.equals(path) || FLAG_PATH.matcher(path).matches());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		rotateIfNewDay();
		String ip = hashing.daily(clientIp(request));
		boolean allowed;
		String messageKey;
		String path = request.getRequestURI();
		if (path.startsWith(AUTH_PREFIX)) {
			allowed = bucket("auth-ip:" + ip, props.auth().maxPerHourPerIp()).tryConsume(1);
			messageKey = "ratelimit.auth.exceeded";
		}
		else if (path.startsWith(STAFF_AUTH_PREFIX)) {
			// on top of the per-account lockout: slows down guessing across many addresses
			allowed = bucket("staff-auth-ip:" + ip, props.auth().maxPerHourPerIp()).tryConsume(1);
			messageKey = "ratelimit.auth.exceeded";
		}
		else if (IDENTITY_DOCUMENT_PATH.equals(path)) {
			allowed = bucket("identity-ip:" + ip, props.auth().maxPerHourPerIp()).tryConsume(1);
			messageKey = "ratelimit.auth.exceeded";
		}
		else if (FLAG_PATH.matcher(path).matches()) {
			allowed = bucket("flag-ip:" + ip, props.reports().maxPerHourPerIp()).tryConsume(1);
			messageKey = "ratelimit.exceeded";
		}
		else {
			allowed = bucket("ip:" + ip, props.reports().maxPerHourPerIp()).tryConsume(1);
			String installId = request.getHeader(INSTALL_HEADER);
			if (installId != null && !installId.isBlank()) {
				allowed &= bucket("install:" + hashing.daily(installId.strip()), props.reports().maxPerHourPerInstall())
						.tryConsume(1);
			}
			messageKey = "ratelimit.exceeded";
		}
		if (!allowed) {
			reject(request, response, messageKey);
			return;
		}
		chain.doFilter(request, response);
	}

	private Bucket bucket(String key, int capacity) {
		return buckets.computeIfAbsent(key, k -> Bucket.builder()
				.addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, WINDOW).build())
				.build());
	}

	private void rotateIfNewDay() {
		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		if (!today.equals(bucketsDay)) {
			synchronized (this) {
				if (!today.equals(bucketsDay)) {
					buckets.clear();
					bucketsDay = today;
				}
			}
		}
	}

	private String clientIp(HttpServletRequest request) {
		if (props.security().trustProxy()) {
			String forwarded = request.getHeader("X-Forwarded-For");
			if (forwarded != null && !forwarded.isBlank()) {
				return forwarded.split(",")[0].strip();
			}
		}
		return request.getRemoteAddr();
	}

	private void reject(HttpServletRequest request, HttpServletResponse response, String messageKey)
			throws IOException {
		Locale locale = Locale.forLanguageTag(SupportedLocales.contentLocale(request.getLocale()));
		String detail = messages.getMessage(messageKey, null, locale);
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		response.setHeader("Retry-After", String.valueOf(WINDOW.toSeconds()));
		response.getWriter().write("""
				{"type":"about:blank","title":"Too Many Requests","status":429,"detail":"%s","code":"%s"}"""
				.formatted(detail.replace("\\", "\\\\").replace("\"", "\\\""), messageKey));
	}
}
