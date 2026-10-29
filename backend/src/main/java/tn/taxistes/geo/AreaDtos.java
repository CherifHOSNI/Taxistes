package tn.taxistes.geo;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Response shapes of the areas API. */
public final class AreaDtos {

	private AreaDtos() {
	}

	@Schema(description = "An area in a list or search result, with its primary parent for disambiguation")
	public record AreaItemDto(@Schema(example = "TN-12-51") String code, @Schema(example = "Ariana Médina") String name,
			AdminAreaLevel level, AreaDto parent) {
	}

	@Schema(description = "One area with its derived ancestors (each NULL when unknown or ambiguous)")
	public record AreaDetailDto(String code, String name, AdminAreaLevel level, AreaDto parent,
			AreaDto governorate, AreaDto delegation, AreaDto municipality,
			@Schema(description = "A point inside the area") LatLon centroid) {
	}

	@Schema(description = """
			The whole gazetteer for on-device lookups, in the three languages. Cache it and send the \
			ETag back as If-None-Match. Governorates carry no polygons: a point's governorate is its \
			délégation's. Point rules are described on GET /areas/bundle.""")
	public record AreaBundle(String version, List<BundleArea> areas) {
	}

	@Schema(description = "One gazetteer entry. Codes refer to other entries of the same bundle.")
	public record BundleArea(
			String code,
			AdminAreaLevel level,
			String parent,
			String governorate,
			String delegation,
			String municipality,
			String nameEn,
			String nameFr,
			String nameAr,
			@Schema(description = "[lon, lat] of a point inside the area") double[] centroid,
			@Schema(description = "[west, south, east, north]; NULL without polygons") double[] bbox,
			@Schema(description = "GeoJSON MultiPolygon coordinates ([lon, lat]); NULL for governorates and point-only quartiers")
			double[][][][] polygons) {
	}
}
