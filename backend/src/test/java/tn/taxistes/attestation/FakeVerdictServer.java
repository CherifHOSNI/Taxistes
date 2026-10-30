package tn.taxistes.attestation;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Stands in for Google (OAuth + Play Integrity decode) and Cloudflare (Turnstile siteverify). The token
 * text picks the verdict, e.g. {@code ok:<hash>}, {@code stale:<hash>}, {@code emulator:<hash>},
 * {@code boom} (a 500) or {@code bad} (a 400).
 */
final class FakeVerdictServer {

	static final String PACKAGE = "tn.taxistes";
	static final String GOOGLE_ACCESS_TOKEN = "fake-google-access-token";
	static final String HUMAN = "turnstile-human";

	private static final ObjectMapper JSON = new ObjectMapper();

	private final HttpServer server;
	final String serviceAccountJson;

	FakeVerdictServer() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/token", this::token);
		server.createContext("/v1/" + PACKAGE + ":decodeIntegrityToken", this::decode);
		server.createContext("/siteverify", this::siteverify);
		server.start();
		KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
		rsa.initialize(2048);
		RSAPrivateKey key = (RSAPrivateKey) rsa.generateKeyPair().getPrivate();
		String pem = "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(key.getEncoded())
				+ "\n-----END PRIVATE KEY-----\n";
		serviceAccountJson = JSON.writeValueAsString(Map.of("type", "service_account",
				"client_email", "verifier@taxistes-test.iam.gserviceaccount.com", "private_key_id", "k1",
				"private_key", pem));
	}

	String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	private void token(HttpExchange ex) throws IOException {
		String form = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		if (!form.contains("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer")) {
			respond(ex, 400, "{}");
			return;
		}
		respond(ex, 200, "{\"access_token\":\"" + GOOGLE_ACCESS_TOKEN + "\",\"expires_in\":3600}");
	}

	private void decode(HttpExchange ex) throws IOException {
		if (!("Bearer " + GOOGLE_ACCESS_TOKEN).equals(ex.getRequestHeaders().getFirst("Authorization"))) {
			respond(ex, 401, "{}");
			return;
		}
		JsonNode body = JSON.readTree(ex.getRequestBody().readAllBytes());
		String token = body.path("integrity_token").asString("");
		if (token.equals("boom")) {
			respond(ex, 500, "{}");
			return;
		}
		if (token.equals("bad")) {
			respond(ex, 400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\"}}");
			return;
		}
		String[] parts = token.split(":", 2);
		long timestamp = System.currentTimeMillis() - (parts[0].equals("stale") ? 5 * 60_000 : 1_000);
		String device = parts[0].equals("emulator") ? "" : "\"MEETS_DEVICE_INTEGRITY\"";
		respond(ex, 200, """
				{"tokenPayloadExternal":{
				  "requestDetails":{"requestPackageName":"%s","requestHash":"%s","timestampMillis":"%d"},
				  "appIntegrity":{"appRecognitionVerdict":"PLAY_RECOGNIZED","packageName":"%s"},
				  "deviceIntegrity":{"deviceRecognitionVerdict":[%s]},
				  "accountDetails":{"appLicensingVerdict":"LICENSED"}}}
				""".formatted(PACKAGE, parts.length > 1 ? parts[1] : "", timestamp, PACKAGE, device));
	}

	private void siteverify(HttpExchange ex) throws IOException {
		Map<String, String> form = new HashMap<>();
		for (String pair : new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")) {
			String[] kv = pair.split("=", 2);
			form.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
					kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
		}
		boolean ok = "turnstile-secret".equals(form.get("secret")) && HUMAN.equals(form.get("response"))
				&& !form.containsKey("remoteip");
		respond(ex, 200, ok ? "{\"success\":true}" : "{\"success\":false,\"error-codes\":[\"invalid-input-response\"]}");
	}

	private static void respond(HttpExchange ex, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json");
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}
}
