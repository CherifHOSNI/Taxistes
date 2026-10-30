package tn.taxistes.geo;

import org.springframework.http.HttpStatus;

import tn.taxistes.common.ApiException;

/** Parsed {@code bbox=west,south,east,north} query parameter (WGS84 degrees). */
public record BoundingBox(double west, double south, double east, double north) {

	public static BoundingBox parse(String raw) {
		if (raw == null) {
			throw invalid(raw);
		}
		String[] parts = raw.split(",");
		if (parts.length != 4) {
			throw invalid(raw);
		}
		try {
			BoundingBox box = new BoundingBox(Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim()),
					Double.parseDouble(parts[2].trim()), Double.parseDouble(parts[3].trim()));
			if (!Double.isFinite(box.west) || !Double.isFinite(box.south) || !Double.isFinite(box.east)
					|| !Double.isFinite(box.north)
					|| box.west < -180 || box.east > 180 || box.south < -90 || box.north > 90
					|| box.west >= box.east || box.south >= box.north) {
				throw invalid(raw);
			}
			return box;
		}
		catch (NumberFormatException e) {
			throw invalid(raw);
		}
	}

	private static ApiException invalid(String raw) {
		return new ApiException(HttpStatus.BAD_REQUEST, "bbox.invalid", raw);
	}
}
