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

import tn.taxistes.attestation.AttestationResult;
import tn.taxistes.geo.AdminArea;
import tn.taxistes.geo.Placement;
import tn.taxistes.taxi.Taxi;
import tn.taxistes.taxonomy.VehicleKind;

@Entity
@Table(name = "report")
public class Report {

	public static final int DESCRIPTION_LENGTH = 1000;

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

	@Column(name = "other_description", length = DESCRIPTION_LENGTH)
	private String otherDescription;

	@Column(name = "occurred_at")
	private Instant occurredAt;

	@Column(name = "created_at")
	private Instant createdAt;

	@JdbcTypeCode(SqlTypes.GEOMETRY)
	private Point location;

	@Enumerated(EnumType.STRING)
	@Column(name = "location_mode", length = 16)
	private LocationMode locationMode;

	/** The picked area (AREA) or the finest area containing the point. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "area_id")
	private AdminArea area;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "governorate_id")
	private AdminArea governorate;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "delegation_id")
	private AdminArea delegation;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "municipality_id")
	private AdminArea municipality;

	@Enumerated(EnumType.STRING)
	@Column(length = 16)
	private ReportStatus status;

	/** Retention counts from here: WITHDRAWN and REMOVED reports are deleted some time after the decision. */
	@Column(name = "status_changed_at")
	private Instant statusChangedAt;

	@Column(length = 8)
	private String language;

	@Enumerated(EnumType.STRING)
	@Column(name = "client_platform", length = 8)
	private ClientPlatform clientPlatform;

	@Enumerated(EnumType.STRING)
	@Column(name = "attestation_result", length = 24)
	private AttestationResult attestationResult;

	@Enumerated(EnumType.STRING)
	@Column(name = "vehicle_kind", length = 16)
	private VehicleKind vehicleKind;

	protected Report() {
	}

	Report(UUID reporterUserId, String anonInstallHash, Taxi taxi, String rawTaxiNumber, String rawPlate,
			String incidentTypeCode, String otherDescription, Instant occurredAt, Point location,
			LocationMode locationMode, Placement placement, ReportStatus status, String language,
			ClientPlatform clientPlatform, AttestationResult attestationResult, VehicleKind vehicleKind) {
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
		this.locationMode = locationMode;
		this.area = placement.area();
		this.governorate = placement.governorate();
		this.delegation = placement.delegation();
		this.municipality = placement.municipality();
		this.status = status;
		this.statusChangedAt = this.createdAt;
		this.language = language;
		this.clientPlatform = clientPlatform;
		this.attestationResult = attestationResult;
		this.vehicleKind = vehicleKind;
	}

	public VehicleKind getVehicleKind() {
		return vehicleKind;
	}

	public UUID getId() {
		return id;
	}

	public UUID getReporterUserId() {
		return reporterUserId;
	}

	public String getAnonInstallHash() {
		return anonInstallHash;
	}

	public ClientPlatform getClientPlatform() {
		return clientPlatform;
	}

	public AttestationResult getAttestationResult() {
		return attestationResult;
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

	public LocationMode getLocationMode() {
		return locationMode;
	}

	public Placement getPlacement() {
		return new Placement(area, governorate, delegation, municipality);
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
		changeStatus(ReportStatus.WITHDRAWN);
	}

	/** A moderator decision; the moderation module checks which transitions are allowed. */
	public void moderate(ReportStatus newStatus) {
		changeStatus(newStatus);
	}

	private void changeStatus(ReportStatus newStatus) {
		this.status = newStatus;
		this.statusChangedAt = Instant.now();
	}

	/** Statuses counted in {@code taxi.report_count}. */
	public static boolean isCounted(ReportStatus status) {
		return status == ReportStatus.PENDING || status == ReportStatus.PUBLISHED;
	}

	public String getLanguage() {
		return language;
	}
}
