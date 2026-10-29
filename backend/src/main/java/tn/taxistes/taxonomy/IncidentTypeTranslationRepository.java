package tn.taxistes.taxonomy;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentTypeTranslationRepository
		extends JpaRepository<IncidentTypeTranslation, IncidentTypeTranslation.Id> {

	List<IncidentTypeTranslation> findByIdLocaleIn(Collection<String> locales);
}
