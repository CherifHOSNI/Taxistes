package tn.taxistes.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Real PostGIS for integration tests — the geo queries cannot be faked with H2. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	public static final String IMAGE = "postgis/postgis:16-3.5";

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("postgres"));
	}
}
