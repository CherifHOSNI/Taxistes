package tn.taxistes.evidence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Nightly, after the report retention job: deletes the files nobody may see any more (see {@link EvidenceService#cleanup}). */
@Component
class EvidenceCleanupJob {

	private static final Logger log = LoggerFactory.getLogger(EvidenceCleanupJob.class);

	private final EvidenceService evidence;

	EvidenceCleanupJob(EvidenceService evidence) {
		this.evidence = evidence;
	}

	@Scheduled(cron = "0 11 3 * * *", zone = "UTC")
	public void run() {
		log.info("Evidence cleanup: {} files deleted", evidence.cleanup());
	}
}
