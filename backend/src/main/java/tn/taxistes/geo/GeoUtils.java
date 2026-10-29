package tn.taxistes.geo;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.PrecisionModel;

public final class GeoUtils {

	public static final int SRID = 4326;
	public static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), SRID);

	/**
	 * Public coordinates are snapped to this grid: 0.001° is ≈111 m north–south and ≈90 m
	 * east–west at Tunisian latitudes. Coarse enough not to pinpoint a doorstep.
	 */
	public static final double COARSE_GRID_DEG = 0.001;

	private GeoUtils() {
	}

	public static Point point(double lon, double lat) {
		return FACTORY.createPoint(new Coordinate(lon, lat));
	}

	/** Snaps a single coordinate to the coarse grid (exactly 3 decimals, no float noise). */
	public static double snap(double value) {
		return Math.round(value / COARSE_GRID_DEG) / 1000.0;
	}

	public static Point coarsen(Point p) {
		return point(snap(p.getX()), snap(p.getY()));
	}

	public static MultiPolygon toMultiPolygon(Geometry g) {
		if (g instanceof MultiPolygon mp) {
			return mp;
		}
		if (g instanceof Polygon p) {
			return FACTORY.createMultiPolygon(new Polygon[] { p });
		}
		throw new IllegalArgumentException("Expected (Multi)Polygon, got " + g.getGeometryType());
	}
}
