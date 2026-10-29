package tn.taxistes.geo;

/**
 * Where a report sits in the gazetteer. {@code area} is the finest known unit; the three others are
 * its governorate, délégation and municipality, each NULL when unknown or ambiguous.
 */
public record Placement(AdminArea area, AdminArea governorate, AdminArea delegation, AdminArea municipality) {

	public static final Placement NONE = new Placement(null, null, null, null);

	/**
	 * What the public may see: the area itself, except that a quartier is replaced by its municipality
	 * (else délégation, else governorate). Quartiers are small enough to point at a few streets.
	 */
	public AdminArea publicArea() {
		if (area == null || (area.getLevel() != AdminAreaLevel.NEIGHBOURHOOD && area.getLevel() != AdminAreaLevel.SECTOR)) {
			return area;
		}
		return municipality != null ? municipality : delegation != null ? delegation : governorate;
	}
}
