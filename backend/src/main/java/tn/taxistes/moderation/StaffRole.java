package tn.taxistes.moderation;

/**
 * VERIFIED is a partner (transport authority, lawyer, police…) who may only view evidence (Phase 14);
 * MODERATOR reviews reports and evidence; ADMIN also manages staff accounts. Each role includes the ones before.
 */
public enum StaffRole {
	VERIFIED, MODERATOR, ADMIN
}
