package tn.taxistes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

/**
 * Exports the live contract to {@code target/openapi.yaml}. CI publishes it as an artifact;
 * copy it to {@code api/openapi.yaml} to regenerate the Angular / Kotlin / Swift clients.
 */
@IntegrationTest
@Import(TestcontainersConfiguration.class)
class OpenApiExportIT {

	@Autowired
	MockMvc mvc;

	@Test
	void exportsOpenApiYaml() throws Exception {
		String yaml = mvc.perform(get("/v3/api-docs.yaml"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

		assertThat(yaml).contains("Taxistes API").contains("/api/v1/reports").contains("/api/v1/incident-types")
				.contains("/api/v1/auth/device/register").contains("/api/v1/me/reports");

		Path out = Path.of("target", "openapi.yaml");
		Files.createDirectories(out.getParent());
		Files.writeString(out, yaml, StandardCharsets.UTF_8);
	}
}
