package tn.taxistes.taxi;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import tn.taxistes.geo.AdminArea;

/** A vehicle identity aggregated from reports. Identifies a car, never a person. */
@Entity
@Table(name = "taxi")
public class Taxi {

	@Id
	private UUID id;

	@Column(name = "plate_normalized", length = 16)
	private String plateNormalized;

	@Column(name = "taxi_number", length = 16)
	private String taxiNumber;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "governorate_id")
	private AdminArea governorate;

	@Column(name = "first_seen_at")
	private Instant firstSeenAt;

	@Column(name = "report_count")
	private int reportCount;

	protected Taxi() {
	}

	Taxi(String plateNormalized, String taxiNumber, AdminArea governorate) {
		this.id = UUID.randomUUID();
		this.plateNormalized = plateNormalized;
		this.taxiNumber = taxiNumber;
		this.governorate = governorate;
		this.firstSeenAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public String getPlateNormalized() {
		return plateNormalized;
	}

	public String getTaxiNumber() {
		return taxiNumber;
	}

	void setTaxiNumber(String taxiNumber) {
		this.taxiNumber = taxiNumber;
	}

	public AdminArea getGovernorate() {
		return governorate;
	}

	void setGovernorate(AdminArea governorate) {
		this.governorate = governorate;
	}

	public Instant getFirstSeenAt() {
		return firstSeenAt;
	}

	public int getReportCount() {
		return reportCount;
	}
}
