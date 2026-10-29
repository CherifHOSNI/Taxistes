package tn.taxistes.geo;

import java.util.UUID;

import org.locationtech.jts.geom.Point;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;

/**
 * Places a point or a picked area in the gazetteer. The point rules are mirrored by the apps, which
 * resolve a GPS fix on the device so that AREA mode never sends coordinates:
 * <ol>
 * <li>délégation and municipality: the polygon of that level containing the point (the smallest one if
 * several do); the governorate is the délégation's (governorates are the union of their délégations);</li>
 * <li>quartier: the smallest quartier polygon containing the point, else the nearest point-only quartier
 * of the same municipality within {@value #NEIGHBOURHOOD_MAX_METRES} m (spherical distance, R = 6 371 008.8 m, the WGS84 mean radius);</li>
 * <li>{@code area} is the finest of quartier, municipality, délégation, governorate.</li>
 * </ol>
 */
@Service
public class AreaLocator {

	public static final double NEIGHBOURHOOD_MAX_METRES = 1500;

	private final AdminAreaRepository areas;

	AreaLocator(AdminAreaRepository areas) {
		this.areas = areas;
	}

	@Transactional(readOnly = true)
	public Placement locate(Point p) {
		double lon = p.getX();
		double lat = p.getY();
		AdminArea delegation = find(AdminAreaLevel.DELEGATION, lon, lat);
		AdminArea governorate = delegation == null ? null : byId(delegation.getGovernorateId());
		AdminArea municipality = find(AdminAreaLevel.MUNICIPALITY, lon, lat);
		AdminArea neighbourhood = find(AdminAreaLevel.NEIGHBOURHOOD, lon, lat);
		if (neighbourhood == null && municipality != null) {
			neighbourhood = areas.findNearestPointNeighbourhood(municipality.getId(), lon, lat, NEIGHBOURHOOD_MAX_METRES)
					.orElse(null);
		}
		AdminArea finest = firstNonNull(neighbourhood, municipality, delegation, governorate);
		return finest == null ? Placement.NONE : new Placement(finest, governorate, delegation, municipality);
	}

	/** Placement of an area the reporter picked: the area itself plus its derived ancestors. */
	@Transactional(readOnly = true)
	public Placement of(AdminArea area) {
		return new Placement(area,
				area.getLevel() == AdminAreaLevel.GOVERNORATE ? area : byId(area.getGovernorateId()),
				area.getLevel() == AdminAreaLevel.DELEGATION ? area : byId(area.getDelegationId()),
				area.getLevel() == AdminAreaLevel.MUNICIPALITY ? area : byId(area.getMunicipalityId()));
	}

	@Transactional(readOnly = true)
	public AdminArea require(String code) {
		return areas.findByCode(code)
				.filter(a -> a.getLevel() != AdminAreaLevel.SECTOR)
				.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "report.area.unknown", code));
	}

	private AdminArea find(AdminAreaLevel level, double lon, double lat) {
		return areas.findContaining(level.name(), lon, lat).orElse(null);
	}

	private AdminArea byId(UUID id) {
		return id == null ? null : areas.findById(id).orElse(null);
	}

	private static AdminArea firstNonNull(AdminArea... candidates) {
		for (AdminArea a : candidates) {
			if (a != null) {
				return a;
			}
		}
		return null;
	}
}
