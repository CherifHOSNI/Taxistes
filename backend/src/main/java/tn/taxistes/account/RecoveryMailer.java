package tn.taxistes.account;

import java.util.Locale;

/** Sends one-time codes for the optional e-mail recovery. */
interface RecoveryMailer {

	enum Purpose {
		/** Proving the user owns the address before it is attached to the account. */
		VERIFY,
		/** Getting the account back on a new device. */
		RECOVER
	}

	/** Used when no SMTP server is configured: e-mail recovery is then unavailable (503). */
	RecoveryMailer UNAVAILABLE = new RecoveryMailer() {
		@Override
		public boolean available() {
			return false;
		}

		@Override
		public void send(String to, String code, Purpose purpose, Locale locale) {
			throw new IllegalStateException("No mail server configured");
		}
	};

	boolean available();

	void send(String to, String code, Purpose purpose, Locale locale);
}
