package tn.taxistes.geo;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.geo.AreaDtos.AreaBundle;
import tn.taxistes.geo.AreaDtos.AreaDetailDto;
import tn.taxistes.geo.AreaDtos.AreaItemDto;
import tn.taxistes.geo.AreaDtos.BundleArea;

@Service
class AreaService {

	static final int MIN_QUERY_LENGTH = 2;

	private final AdminAreaRepository areas;
	private final AreaLocator locator;
	/** The bundle only changes with a new gazetteer migration, so it is built once per version. */
	private final AtomicReference<AreaBundle> bundle = new AtomicReference<>();

	AreaService(AdminAreaRepository areas, AreaLocator locator) {
		this.areas = areas;
		this.locator = locator;
	}

	@Transactional(readOnly = true)
	List<AreaItemDto> list(AdminAreaLevel level, String parentCode, String query, int limit, Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		UUID parentId = parentCode == null || parentCode.isBlank() ? null
				: areas.findByCode(parentCode.strip())
						.orElseThrow(() -> ApiException.notFound("area.notFound", parentCode)).getId();
		List<AdminArea> found;
		boolean ranked = query != null && query.strip().length() >= MIN_QUERY_LENGTH;
		if (ranked) {
			found = areas.search(query.strip(), level == null ? null : level.name(), parentId, limit);
		}
		else if (parentId != null) {
			found = level == null ? areas.findByParentId(parentId) : areas.findByLevelAndParentId(level, parentId);
		}
		else {
			found = areas.findByLevel(level == null ? AdminAreaLevel.GOVERNORATE : level);
		}
		Map<UUID, AdminArea> parents = areas.findAllById(found.stream().map(AdminArea::getParentId)
				.filter(Objects::nonNull).distinct().toList()).stream()
				.collect(Collectors.toMap(AdminArea::getId, Function.identity()));
		List<AreaItemDto> items = found.stream()
				.map(a -> new AreaItemDto(a.getCode(), a.name(lang), a.getLevel(),
						AreaDto.of(a.getParentId() == null ? null : parents.get(a.getParentId()), lang)))
				.toList();
		if (ranked) {
			return items; // keep the relevance order
		}
		Collator collator = Collator.getInstance(Locale.forLanguageTag(lang));
		return items.stream().sorted(Comparator.comparing(AreaItemDto::name, collator)).toList();
	}

	@Transactional(readOnly = true)
	AreaDetailDto detail(String code, Locale locale) {
		String lang = SupportedLocales.contentLocale(locale);
		AdminArea area = areas.findByCode(code).orElseThrow(() -> ApiException.notFound("area.notFound", code));
		Placement p = locator.of(area);
		AdminArea parent = area.getParentId() == null ? null : areas.findById(area.getParentId()).orElse(null);
		Point c = area.getCentroid();
		return new AreaDetailDto(area.getCode(), area.name(lang), area.getLevel(), AreaDto.of(parent, lang),
				AreaDto.of(p.governorate(), lang), AreaDto.of(p.delegation(), lang), AreaDto.of(p.municipality(), lang),
				c == null ? null : new LatLon(c.getY(), c.getX()));
	}

	String bundleVersion() {
		return areas.gazetteerVersion();
	}

	@Transactional(readOnly = true)
	AreaBundle bundle() {
		String version = bundleVersion();
		AreaBundle current = bundle.get();
		if (current != null && current.version().equals(version)) {
			return current;
		}
		List<AdminArea> all = areas.findByLevelIn(List.of(AdminAreaLevel.GOVERNORATE, AdminAreaLevel.DELEGATION,
				AdminAreaLevel.MUNICIPALITY, AdminAreaLevel.NEIGHBOURHOOD));
		Map<UUID, String> codes = all.stream().collect(Collectors.toMap(AdminArea::getId, AdminArea::getCode));
		List<BundleArea> entries = all.stream()
				.sorted(Comparator.comparing(AdminArea::getLevel).thenComparing(AdminArea::getCode))
				.map(a -> {
					boolean withPolygons = a.getLevel() != AdminAreaLevel.GOVERNORATE && a.getGeom() != null;
					Envelope env = withPolygons ? a.getGeom().getEnvelopeInternal() : null;
					return new BundleArea(a.getCode(), a.getLevel(), codes.get(a.getParentId()),
							codes.get(a.getGovernorateId()), codes.get(a.getDelegationId()),
							codes.get(a.getMunicipalityId()), a.getNameEn(), a.getNameFr(), a.getNameAr(),
							a.getCentroid() == null ? null : new double[] { a.getCentroid().getX(), a.getCentroid().getY() },
							env == null ? null : new double[] { env.getMinX(), env.getMinY(), env.getMaxX(), env.getMaxY() },
							withPolygons ? coordinates(a.getGeom()) : null);
				})
				.toList();
		AreaBundle built = new AreaBundle(version, entries);
		bundle.set(built);
		return built;
	}

	private static double[][][][] coordinates(MultiPolygon mp) {
		double[][][][] polygons = new double[mp.getNumGeometries()][][][];
		for (int i = 0; i < polygons.length; i++) {
			Polygon poly = (Polygon) mp.getGeometryN(i);
			double[][][] rings = new double[1 + poly.getNumInteriorRing()][][];
			rings[0] = ring(poly.getExteriorRing());
			for (int h = 0; h < poly.getNumInteriorRing(); h++) {
				rings[h + 1] = ring(poly.getInteriorRingN(h));
			}
			polygons[i] = rings;
		}
		return polygons;
	}

	private static double[][] ring(LineString ring) {
		Coordinate[] cs = ring.getCoordinates();
		double[][] out = new double[cs.length][];
		for (int i = 0; i < cs.length; i++) {
			out[i] = new double[] { cs[i].x, cs[i].y };
		}
		return out;
	}
}
