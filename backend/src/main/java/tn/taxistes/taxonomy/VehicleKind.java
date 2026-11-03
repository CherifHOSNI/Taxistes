package tn.taxistes.taxonomy;

import java.util.Locale;

import org.springframework.http.HttpStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import tn.taxistes.common.ApiException;

/** The kind of vehicle a report is about (Phase 12, louages step 1). */
@Schema(description = "TAXI: taxi individuel (metered). COLLECTIVE: taxi collectif. LOUAGE: shared minibus between towns.")
public enum VehicleKind {
	TAXI, COLLECTIVE, LOUAGE;

	/** A {@code vehicleKind} request parameter: one kind, or ALL (null); 400 for anything else. */
	public static VehicleKind parseFilter(String kind) {
		if ("ALL".equalsIgnoreCase(kind)) {
			return null;
		}
		try {
			return valueOf(kind.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "taxonomy.vehicleKind.unknown", kind);
		}
	}
}
