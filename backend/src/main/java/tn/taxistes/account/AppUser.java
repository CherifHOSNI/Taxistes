package tn.taxistes.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A pseudonymous account. It holds no personal data: the pseudonym is a language-neutral key
 * (see {@link Pseudonyms}) rendered in the caller's language, unless the user chose their own.
 */
@Entity
@Table(name = "app_user")
public class AppUser {

	public enum Status {
		ACTIVE, SUSPENDED
	}

	@Id
	private UUID id;

	@Column(length = 64)
	private String pseudonym;

	@Column(name = "custom_pseudonym", length = 32)
	private String customPseudonym;

	@Column(length = 8)
	private String locale;

	@Enumerated(EnumType.STRING)
	@Column(length = 16)
	private Status status;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "last_seen_at")
	private Instant lastSeenAt;

	protected AppUser() {
	}

	AppUser(String pseudonym, String locale) {
		this.id = UUID.randomUUID();
		this.pseudonym = pseudonym;
		this.locale = locale;
		this.status = Status.ACTIVE;
		this.createdAt = Instant.now();
		this.lastSeenAt = AuthService.today();
	}

	public UUID getId() {
		return id;
	}

	public String getPseudonym() {
		return pseudonym;
	}

	void setPseudonym(String pseudonym) {
		this.pseudonym = pseudonym;
	}

	public String getCustomPseudonym() {
		return customPseudonym;
	}

	/** null goes back to the generated pseudonym. */
	void setCustomPseudonym(String customPseudonym) {
		this.customPseudonym = customPseudonym;
	}

	/** The name shown to the user: the one they chose, else the generated one in that language. */
	String displayPseudonym(String contentLocale) {
		return customPseudonym != null ? customPseudonym : Pseudonyms.render(pseudonym, contentLocale);
	}

	public String getLocale() {
		return locale;
	}

	void setLocale(String locale) {
		this.locale = locale;
	}

	public Status getStatus() {
		return status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	void touch(Instant now) {
		this.lastSeenAt = now;
	}
}
