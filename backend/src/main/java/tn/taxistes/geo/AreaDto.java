package tn.taxistes.geo;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "An administrative area, named in the caller's language")
public record AreaDto(@Schema(example = "TN-11") String code, @Schema(example = "Tunis") String name,
		AdminAreaLevel level) {

	public static AreaDto of(AdminArea area, String contentLocale) {
		return area == null ? null : new AreaDto(area.getCode(), area.name(contentLocale), area.getLevel());
	}
}
