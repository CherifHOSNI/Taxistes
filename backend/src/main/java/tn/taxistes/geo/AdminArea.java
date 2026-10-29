package tn.taxistes.geo;

import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.Point;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One gazetteer entry (governorate, délégation, municipalité or quartier), used to place reports
 * without any external geocoder. Quartiers are often a point only ({@code geom} is then NULL).
 */
@Entity
@Table(name = "admin_area")
public class AdminArea {

	@Id
	private UUID id;

	@Column(length = 16)
	private String code;

	@Enumerated(EnumType.STRING)
	@Column(length = 16)
	private AdminAreaLevel level;

	@Column(name = "parent_id")
	private UUID parentId;

	@Column(name = "name_en")
	private String nameEn;

	@Column(name = "name_fr")
	private String nameFr;

	@Column(name = "name_ar")
	private String nameAr;

	@JdbcTypeCode(SqlTypes.GEOMETRY)
	private MultiPolygon geom;

	@JdbcTypeCode(SqlTypes.GEOMETRY)
	private Point centroid;

	/** Spatially derived links across the two hierarchies; NULL when the area spans several units. */
	@Column(name = "governorate_id")
	private UUID governorateId;

	@Column(name = "delegation_id")
	private UUID delegationId;

	@Column(name = "municipality_id")
	private UUID municipalityId;

	protected AdminArea() {
	}

	public UUID getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public AdminAreaLevel getLevel() {
		return level;
	}

	public UUID getParentId() {
		return parentId;
	}

	public MultiPolygon getGeom() {
		return geom;
	}

	public Point getCentroid() {
		return centroid;
	}

	public UUID getGovernorateId() {
		return governorateId;
	}

	public UUID getDelegationId() {
		return delegationId;
	}

	public UUID getMunicipalityId() {
		return municipalityId;
	}

	public String getNameEn() {
		return nameEn;
	}

	public String getNameFr() {
		return nameFr;
	}

	public String getNameAr() {
		return nameAr;
	}

	/** Name in one of the content locales ({@code en}, {@code fr}, {@code ar-TN}). */
	public String name(String contentLocale) {
		return switch (contentLocale) {
			case "fr" -> nameFr;
			case "ar-TN" -> nameAr;
			default -> nameEn;
		};
	}
}
