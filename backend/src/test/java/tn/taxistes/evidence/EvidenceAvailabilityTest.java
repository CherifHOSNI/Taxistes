package tn.taxistes.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.common.TaxistesProperties.Evidence.S3;
import tn.taxistes.common.TaxistesProperties.Evidence.Store;

class EvidenceAvailabilityTest {

	static TaxistesProperties.Evidence evidence(String key, Store store, S3 s3) {
		return new TaxistesProperties.Evidence(key, Duration.ofHours(24), 3, null, null, null, null, store, "data/evidence",
				s3, true);
	}

	@Test
	void productionNeedsItsKeyAndAnHttpsS3Store() {
		S3 good = new S3("https://s3.example.tn", "garage", "taxistes-evidence", "GK1", "secret", true);
		assertThat(EvidenceAvailability.problems(evidence("a2V5", Store.S3, good))).isEmpty();

		assertThat(EvidenceAvailability.problems(evidence("", Store.LOCAL, good)))
				.anyMatch(p -> p.contains("TAXISTES_EVIDENCE_KEY")).anyMatch(p -> p.contains("not S3"));
		S3 plain = new S3("http://garage:3900", "garage", "taxistes-evidence", "", "", true);
		assertThat(EvidenceAvailability.problems(evidence("a2V5", Store.S3, plain)))
				.anyMatch(p -> p.contains("https")).anyMatch(p -> p.contains("_ACCESS_KEY"));
	}
}
