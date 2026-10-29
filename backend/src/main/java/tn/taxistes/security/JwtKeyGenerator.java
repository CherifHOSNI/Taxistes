package tn.taxistes.security;

import com.nimbusds.jose.JOSEException;

/**
 * Prints a fresh P-256 JWK (with private part) to put in {@code TAXISTES_JWT_JWK}.
 *
 * <pre>./mvnw -q compile exec:java -Dexec.mainClass=tn.taxistes.security.JwtKeyGenerator</pre>
 */
public final class JwtKeyGenerator {

	private JwtKeyGenerator() {
	}

	public static void main(String[] args) throws JOSEException {
		System.out.println(JwtKeyConfig.generate().toJSONString());
	}
}
