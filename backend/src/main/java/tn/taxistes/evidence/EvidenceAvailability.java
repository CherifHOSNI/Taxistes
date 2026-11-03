package tn.taxistes.evidence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import tn.taxistes.common.TaxistesProperties;

/**
 * Whether evidence can be taken at all. In production it needs its own key and a separate S3 store over https;
 * without them the API still starts, but hands out no upload right and serves no file (the rest of the app is
 * unaffected). Development always has it, on local disk unless S3 is configured.
 */
@Component
public class EvidenceAvailability {

	private final List<String> problems;

	EvidenceAvailability(TaxistesProperties props, Environment env) {
		this.problems = env.acceptsProfiles(Profiles.of("prod")) ? problems(props.evidence()) : List.of();
		if (!problems.isEmpty()) {
			LoggerFactory.getLogger(EvidenceAvailability.class).warn("Evidence is DISABLED: {}", String.join("; ", problems));
		}
	}

	public boolean enabled() {
		return problems.isEmpty();
	}

	List<String> problems() {
		return problems;
	}

	static List<String> problems(TaxistesProperties.Evidence evidence) {
		List<String> problems = new ArrayList<>();
		if (blank(evidence.key())) {
			problems.add("TAXISTES_EVIDENCE_KEY is not set");
		}
		if (evidence.store() != TaxistesProperties.Evidence.Store.S3) {
			problems.add("TAXISTES_EVIDENCE_STORE is not S3 (evidence lives on a separate host in production)");
			return problems;
		}
		TaxistesProperties.Evidence.S3 s3 = evidence.s3();
		if (blank(s3.endpoint()) || !s3.endpoint().strip().toLowerCase(Locale.ROOT).startsWith("https://")) {
			problems.add("TAXISTES_EVIDENCE_S3_ENDPOINT is not an https URL");
		}
		if (blank(s3.bucket()) || blank(s3.accessKey()) || blank(s3.secretKey())) {
			problems.add("TAXISTES_EVIDENCE_S3_BUCKET, _ACCESS_KEY or _SECRET_KEY is missing");
		}
		return problems;
	}

	private static boolean blank(String value) {
		return value == null || value.isBlank();
	}
}
