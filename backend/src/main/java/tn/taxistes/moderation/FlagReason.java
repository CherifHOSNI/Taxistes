package tn.taxistes.moderation;

/** Why a signed-in user thinks a published report should not be. */
public enum FlagReason {
	FALSE_INFORMATION,
	/** Names, phone numbers or anything identifying a person. */
	PERSONAL_DATA,
	OFFENSIVE,
	SPAM,
	OTHER
}
