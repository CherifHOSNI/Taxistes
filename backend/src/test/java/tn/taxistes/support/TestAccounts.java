package tn.taxistes.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

/** Creates citizen accounts through the public API, for tests that need a bearer token. */
public final class TestAccounts {

	private TestAccounts() {
	}

	public record Citizen(String userId, String accessToken) {

		public String bearer() {
			return "Bearer " + accessToken;
		}
	}

	/** Works while attestation is not required. */
	public static Citizen register(MockMvc mvc) throws Exception {
		TestDeviceKey key = new TestDeviceKey();
		String challenge = challenge(mvc);
		String json = mvc.perform(post("/api/v1/auth/device/register").contentType(MediaType.APPLICATION_JSON)
						.content(registerJson(key, challenge)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return new Citizen(JsonPath.read(json, "$.userId"), JsonPath.read(json, "$.accessToken"));
	}

	public static String challenge(MockMvc mvc) throws Exception {
		return JsonPath.read(mvc.perform(post("/api/v1/auth/challenge"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(), "$.challenge");
	}

	public static String registerJson(TestDeviceKey key, String challenge) {
		return "{\"platform\":\"ANDROID\",\"key\":{\"publicKeyJwk\":" + quote(key.publicJwk()) + ",\"challenge\":\""
				+ challenge + "\",\"signature\":\"" + key.signRaw(challenge) + "\"}}";
	}

	private static String quote(String json) {
		return "\"" + json.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}
}
