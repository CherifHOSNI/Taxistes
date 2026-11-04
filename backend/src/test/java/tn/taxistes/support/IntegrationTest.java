package tn.taxistes.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

/**
 * Full application context on a throw-away PostGIS container, driven through MockMvc.
 * Annotate the class with {@code @Import(TestcontainersConfiguration.class)} as well.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
// the whole suite shares one client address
@SpringBootTest(properties = { "taxistes.reports.max-per-hour-per-ip=1000", "taxistes.auth.max-per-hour-per-ip=1000",
		"taxistes.taxis.ranking-cache=0s",
		// the planned visibility threshold (off by default for now), so its tests keep guarding it
		"taxistes.taxis.min-reports=3", "taxistes.taxis.min-distinct-devices=2",
		"taxistes.evidence.local-dir=${java.io.tmpdir}/taxistes-evidence-it" })
@AutoConfigureMockMvc
@EnabledIf(value = "tn.taxistes.support.DockerAvailable#isAvailable",
		disabledReason = "Docker is not available — integration tests need a PostGIS container")
public @interface IntegrationTest {
}
