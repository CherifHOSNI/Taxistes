package tn.taxistes.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.FileNotFoundException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import tn.taxistes.common.TaxistesProperties;

/** The production store against an S3 emulator. */
@Testcontainers
@EnabledIf(value = "tn.taxistes.support.DockerAvailable#isAvailable",
		disabledReason = "Docker is not available — this test needs an S3 container")
class S3EvidenceStoreIT {

	static final String BUCKET = "taxistes-evidence";

	@Container
	static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:4.10.0")
			.withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", BUCKET)
			.withExposedPorts(9090);

	@TempDir
	Path dir;

	@Test
	void putGetAndDeleteRoundTrip() throws Exception {
		String endpoint = "http://" + S3.getHost() + ":" + S3.getMappedPort(9090);
		try (S3EvidenceStore store = new S3EvidenceStore(
				new TaxistesProperties.Evidence.S3(endpoint, "us-east-1", BUCKET, "test", "test", true))) {
			byte[] bytes = new byte[300_000];
			ThreadLocalRandom.current().nextBytes(bytes);
			String key = UUID.randomUUID().toString();

			store.put(key, Files.write(dir.resolve("blob"), bytes));
			try (InputStream in = store.get(key)) {
				assertThat(in.readAllBytes()).isEqualTo(bytes);
			}

			store.delete(key);
			store.delete(key); // idempotent
			assertThatThrownBy(() -> store.get(key).close()).isInstanceOf(FileNotFoundException.class);
		}
	}
}
