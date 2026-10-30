package tn.taxistes.attestation;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Keeps the raw body of the attested write endpoints: attestation tokens are bound to the SHA-256 of
 * the exact bytes sent, which are gone once Jackson has parsed them. Runs after the rate limiter, so
 * capped clients never cost a call to Google or Cloudflare.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class AttestedBodyFilter extends OncePerRequestFilter {

	static final int MAX_BODY_BYTES = 64 * 1024;
	private static final String ATTRIBUTE = AttestedBodyFilter.class.getName() + ".body";
	private static final Pattern FLAG_PATH = Pattern.compile("/api/v1/reports/[^/]+/flag");

	/** The endpoints of plan §9.10: new reports, new accounts and flags. */
	public static boolean isAttested(String method, String path) {
		return HttpMethod.POST.matches(method) && ("/api/v1/reports".equals(path)
				|| "/api/v1/auth/device/register".equals(path) || FLAG_PATH.matcher(path).matches());
	}

	static byte[] body(HttpServletRequest request) {
		Object body = request.getAttribute(ATTRIBUTE);
		if (!(body instanceof byte[] bytes)) {
			throw new IllegalStateException("Not an attested endpoint: " + request.getRequestURI());
		}
		return bytes;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !isAttested(request.getMethod(), request.getRequestURI());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
		if (body.length > MAX_BODY_BYTES) {
			response.sendError(HttpStatus.CONTENT_TOO_LARGE.value());
			return;
		}
		request.setAttribute(ATTRIBUTE, body);
		chain.doFilter(new CachedBody(request, body), response);
	}

	private static final class CachedBody extends HttpServletRequestWrapper {

		private final byte[] body;

		CachedBody(HttpServletRequest request, byte[] body) {
			super(request);
			this.body = body;
		}

		@Override
		public ServletInputStream getInputStream() {
			ByteArrayInputStream in = new ByteArrayInputStream(body);
			return new ServletInputStream() {
				@Override
				public int read() {
					return in.read();
				}

				@Override
				public int read(byte[] b, int off, int len) {
					return in.read(b, off, len);
				}

				@Override
				public boolean isFinished() {
					return in.available() == 0;
				}

				@Override
				public boolean isReady() {
					return true;
				}

				@Override
				public void setReadListener(ReadListener listener) {
					throw new UnsupportedOperationException();
				}
			};
		}

		@Override
		public BufferedReader getReader() {
			String encoding = getCharacterEncoding();
			Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
			return new BufferedReader(new InputStreamReader(getInputStream(), charset));
		}

		@Override
		public int getContentLength() {
			return body.length;
		}

		@Override
		public long getContentLengthLong() {
			return body.length;
		}
	}
}
