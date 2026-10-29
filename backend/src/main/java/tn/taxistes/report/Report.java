package tn.taxistes.report;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import tn.taxistes.geo.AdminArea;
import tn.taxistes.taxi.Taxi;

@Entity
@Table(name = "report")
public class Report {

	@Id
	private UUID id;

	@Column(name = "reporter_user_id")
	private UUID reporterUserId;

	@Column(name = "anon_install_hash", length = 128)
	private String anonInstallHash;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "taxi_id")
	private Taxi taxi;

	@Column(name = "raw_taxi_number", length = 32)
	private String rawTaxiNumber;

	@Column(name = "raw_plate", length = 32)
	private String rawPlate;

	@Column(name = "incident_type_code", length = 40)
	private String incidentTypeCode;

	@Column(name = "other_description", length = 1000)
	private String otherDescription;

	@Column(name = "occurred_at")
	private Instant occurredAt;

	@Column(name = "created_at")
	private Instant createdAt;

	@JdbcTypeCode(SqlTypes.GEOMETRY)
	private Point location;

	@Enumerated(EnumType.STRING)
	@Column(name = "location_precision", length = 16)
	private LocationPrecision locationPrecision;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "governorate_id")
	private AdminArea governorate;

	@Column(name = "delegation_id")
	private UUID delegationId;

	@Enumerated(EnumType.STRING)
	@Column(length = 16)
	private ReportStatus status;

	@Column(length = 8)
	private String language;

	@Enumerated(EnumType.STRING)
	@Column(name = "client_platform", length = 8)
	private ClientPlatform clientPlatform;

	protected Report() {
	}

	Report(UUID reporterUserId, String anonInstallHash, Taxi taxi, String rawTaxiNumber, String rawPlate,
			String incidentTypeCode, String otherDescription, Instant occurredAt, Point location,
			LocationPrecision locationPrecision, AdminArea governorate, ReportStatus status, String language,
			ClientPlatform clientPlatform) {
		this.id = UUID.randomUUID();
		this.reporterUserId = reporterUserId;
		this.anonInstallHash = anonInstallHash;
		this.taxi = taxi;
		this.rawTaxiNumber = rawTaxiNumber;
		this.rawPlate = rawPlate;
		this.incidentTypeCode = incidentTypeCode;
		this.otherDescription = otherDescription;
		this.occurredAt = occurredAt;
		this.createdAt = Instant.now();
		this.location = location;
		this.locationPrecision = locationPrecision;
		this.governorate = governorate;
		this.status = status;
		this.language = language;
		this.clientPlatform = clientPlatform;
	}

	public UUID getId() {
		return id;
	}

	public UUID getReporterUserId() {
		return reporterUserId;
	}

	public Taxi getTaxi() {
		return taxi;
	}

	public String getRawTaxiNumber() {
		return rawTaxiNumber;
	}

	public String getRawPlate() {
		return rawPlate;
	}

	public String getIncidentTypeCode() {
		return incidentTypeCode;
	}

	public String getOtherDescription() {
		return otherDescription;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Point getLocation() {
		return location;
	}

	public LocationPrecision getLocationPrecision() {
		return locationPrecision;
	}

	public AdminArea getGovernorate() {
		return governorate;
	}

	public ReportStatus getStatus() {
		return status;
	}

	boolean isWithdrawable() {
		return status == ReportStatus.PENDING || status == ReportStatus.PUBLISHED;
	}

	void withdraw() {
		this.status = ReportStatus.WITHDRAWN;
	}

	public String getLanguage() {
		return language;
	}
}
