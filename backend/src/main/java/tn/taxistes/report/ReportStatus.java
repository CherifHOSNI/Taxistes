package tn.taxistes.report;

public enum ReportStatus {
	PENDING, PUBLISHED, HIDDEN, REMOVED,
	/** Taken back by its author; kept for abuse statistics but never shown or counted. */
	WITHDRAWN
}
