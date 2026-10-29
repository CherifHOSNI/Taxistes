package tn.taxistes.report;

/** How the reporter chose to locate an incident. No location at all is also allowed. */
public enum LocationMode {
	/** A precise pin. Kept for moderators only; the public map shows its ~100 m grid cell. */
	EXACT,
	/** Default: a point already snapped on the device to the fixed ~100 m grid (the server snaps again). */
	APPROXIMATE,
	/** Only an administrative area (délégation, municipalité, quartier…). No coordinates are sent or stored. */
	AREA
}
