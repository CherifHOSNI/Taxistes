package tn.taxistes.report;

/**
 * How much a report can be trusted, from the database view {@code report_reliability}: LOW for an isolated anonymous
 * report; one point for a verified e-mail, one for a declared identity document, one per other person who reported
 * the same taxi and type within 30 days (at most three). MEDIUM from 1 point, HIGH from 3.
 */
public enum Reliability {
	LOW, MEDIUM, HIGH
}
