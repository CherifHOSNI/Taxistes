package tn.taxistes.report;

/** How precisely a report's location is stored. */
public enum LocationPrecision {
	/** The reporter opted in to sharing the exact pin (visible to moderators only). */
	EXACT,
	/** Default: only the ~100 m grid cell is stored. */
	APPROX_100M,
	/** No coordinates; at most a governorate. */
	AREA_ONLY
}
