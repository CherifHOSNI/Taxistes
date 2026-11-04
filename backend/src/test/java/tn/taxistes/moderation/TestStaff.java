package tn.taxistes.moderation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import tn.taxistes.moderation.ModerationDtos.StaffSetupLink;

/** Creates staff accounts (any role) through their setup link, for tests in other packages. */
public final class TestStaff {

	private TestStaff() {
	}

	public record Staff(String id, String email, String token) {

		public String bearer() {
			return "Bearer " + token;
		}
	}

	public static Staff create(MockMvc mvc, Object staffService, StaffRole role, String organisation)
			throws Exception {
		StaffSetupLink link = ((StaffAuthService) staffService).create("staff-" + UUID.randomUUID() + "@taxistes.tn",
				role, organisation);
		String enrolment = mvc.perform(post("/api/v1/admin/auth/setup/start").contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"" + link.setupToken() + "\"}"))
				.andReturn().getResponse().getContentAsString();
		byte[] secret = base32(JsonPath.read(enrolment, "$.secret"));
		String session = mvc.perform(post("/api/v1/admin/auth/setup/complete").contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"" + link.setupToken() + "\",\"password\":\"correct horse battery staple\","
								+ "\"code\":\"" + Totp.code(secret, Totp.step(Instant.now())) + "\"}"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return new Staff(link.staff().id().toString(), link.staff().email(), JsonPath.read(session, "$.accessToken"));
	}

	/** The bean is package-private: tests elsewhere get it from the context by this type. */
	public static Class<?> serviceType() {
		return StaffAuthService.class;
	}

	private static byte[] base32(String text) {
		String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int buffer = 0;
		int bits = 0;
		for (char c : text.toCharArray()) {
			buffer = (buffer << 5) | alphabet.indexOf(c);
			bits += 5;
			if (bits >= 8) {
				out.write((buffer >> (bits - 8)) & 0xFF);
				bits -= 8;
			}
		}
		return out.toByteArray();
	}
}
