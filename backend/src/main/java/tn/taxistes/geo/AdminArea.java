package tn.taxistes.geo;

import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.MultiPolygon;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Governorate or delegation polygon, used to place reports without any external geocoder. */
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

	public void setGeom(MultiPolygon geom) {
		this.geom = geom;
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
