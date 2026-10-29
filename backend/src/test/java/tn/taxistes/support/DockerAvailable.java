package tn.taxistes.support;

import org.testcontainers.DockerClientFactory;

/** JUnit condition: integration tests are skipped (not failed) on machines without Docker. */
public final class DockerAvailable {

	private DockerAvailable() {
	}

	public static boolean isAvailable() {
		try {
			return DockerClientFactory.instance().isDockerAvailable();
		}
		catch (Throwable t) {
			return false;
		}
	}
}
