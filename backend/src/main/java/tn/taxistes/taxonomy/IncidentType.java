package tn.taxistes.taxonomy;

import java.util.Arrays;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

	@Enumerated(EnumType.STRING)
	@Column(length = 8)
	private Polarity polarity;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "vehicle_kinds")
	private String[] vehicleKinds;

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

	public Polarity getPolarity() {
		return polarity;
	}

	/** The kinds of vehicle this type applies to, in enum order. */
	public List<VehicleKind> getVehicleKinds() {
		List<String> names = Arrays.asList(vehicleKinds);
		return Arrays.stream(VehicleKind.values()).filter(k -> names.contains(k.name())).toList();
	}

	public boolean appliesTo(VehicleKind kind) {
		return Arrays.asList(vehicleKinds).contains(kind.name());
	}
}
