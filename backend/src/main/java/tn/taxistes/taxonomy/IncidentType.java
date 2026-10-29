package tn.taxistes.taxonomy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "incident_type")
public class IncidentType {

	@Id
	@Column(length = 40)
	private String code;

	private short severity;

	@Column(name = "sort_order")
	private int sortOrder;

	private boolean active;

	protected IncidentType() {
	}

	public String getCode() {
		return code;
	}

	public short getSeverity() {
		return severity;
	}

	public int getSortOrder() {
		return sortOrder;
	}

	public boolean isActive() {
		return active;
	}
}
