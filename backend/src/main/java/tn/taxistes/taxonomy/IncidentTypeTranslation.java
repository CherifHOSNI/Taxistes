package tn.taxistes.taxonomy;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "incident_type_i18n")
public class IncidentTypeTranslation {

	@Embeddable
	public record Id(@Column(name = "type_code", length = 40) String typeCode,
			@Column(name = "locale", length = 8) String locale) {
	}

	@EmbeddedId
	private Id id;

	private String label;

	private String description;

	protected IncidentTypeTranslation() {
	}

	public Id getId() {
		return id;
	}

	public String getLabel() {
		return label;
	}

	public String getDescription() {
		return description;
	}
}
