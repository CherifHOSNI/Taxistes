package tn.taxistes.report;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "taxistes.reports.max-per-hour-per-install=2")
class RateLimitIT {

	@Autowired
	MockMvc mvc;

	@Test
	void thirdReportFromSameInstallIsThrottledWithLocalizedProblem() throws Exception {
		for (int i = 0; i < 2; i++) {
			mvc.perform(report("install-A")).andExpect(status().isCreated());
		}
		mvc.perform(report("install-A").header("Accept-Language", "ar"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string("Retry-After", "3600"))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("ratelimit.exceeded"))
				.andExpect(jsonPath("$.detail").value(startsWith("برشا تبليغات")));

		// a different install on the same network is unaffected
		mvc.perform(report("install-B")).andExpect(status().isCreated());
	}

	private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder report(String installId) {
		return post("/api/v1/reports")
				.contentType(MediaType.APPLICATION_JSON)
				.header("X-Install-Id", installId)
				.content("{\"incidentType\":\"SMOKING\"}");
	}
}
