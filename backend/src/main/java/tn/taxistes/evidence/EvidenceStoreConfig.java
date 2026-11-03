package tn.taxistes.evidence;

import java.io.IOException;
import java.nio.file.Path;

import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tn.taxistes.common.TaxistesProperties;

@Configuration
class EvidenceStoreConfig {

	@Bean
	EvidenceStore evidenceStore(TaxistesProperties props) throws IOException {
		TaxistesProperties.Evidence config = props.evidence();
		if (config.store() == TaxistesProperties.Evidence.Store.S3) {
			return new S3EvidenceStore(config.s3());
		}
		Path dir = Path.of(config.localDir());
		LoggerFactory.getLogger(EvidenceStoreConfig.class).info("Evidence files (encrypted) are stored in {}",
				dir.toAbsolutePath().normalize());
		return new LocalEvidenceStore(dir);
	}
}
