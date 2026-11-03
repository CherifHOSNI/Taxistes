package tn.taxistes.evidence;

import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tn.taxistes.common.TaxistesProperties;

/**
 * Encryption of evidence files. Every file gets its own random AES-256 key, stored in the database wrapped
 * (AES-GCM) with {@code taxistes.evidence.key} and bound to the evidence id; the store only ever sees
 * ciphertext.
 * <p>
 * The content is encrypted in 64 KiB chunks (the STREAM construction): chunk {@code i} uses the nonce
 * {@code 0…0 ‖ i (4 bytes) ‖ last (1 byte)} and the evidence id as associated data. The file key is never
 * reused, reordering changes the nonces and a truncated file lacks its final chunk, so any tampering fails
 * the tag check. Decryption streams, so a 30 MB video never sits in memory.
 */
@Component
class EvidenceCipher {

	static final int CHUNK = 64 * 1024;
	private static final int TAG_BYTES = 16;
	private static final int NONCE_BYTES = 12;
	private static final byte[] MAGIC = { 'T', 'X', 'E', '1' };

	private final SecretKey master;
	private final SecureRandom random = new SecureRandom();

	EvidenceCipher(TaxistesProperties props) {
		String configured = props.evidence().key();
		if (configured != null && !configured.isBlank()) {
			byte[] raw = Base64.getDecoder().decode(configured.strip());
			if (raw.length != 32) {
				throw new IllegalStateException("taxistes.evidence.key must be 32 bytes, base64-encoded");
			}
			this.master = new SecretKeySpec(raw, "AES");
		}
		else {
			LoggerFactory.getLogger(EvidenceCipher.class).warn("No taxistes.evidence.key configured — deriving the "
					+ "evidence key from the pepper. Set TAXISTES_EVIDENCE_KEY in production.");
			this.master = new SecretKeySpec(derive(props.security().pepper()), "AES");
		}
	}

	/** A new file key, and the same key wrapped for storage next to the evidence row. */
	record FileKey(byte[] raw, byte[] wrapped) {
	}

	FileKey newFileKey(UUID evidenceId) {
		byte[] raw = new byte[32];
		random.nextBytes(raw);
		try {
			byte[] iv = new byte[NONCE_BYTES];
			random.nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, master, new GCMParameterSpec(TAG_BYTES * 8, iv));
			cipher.updateAAD(aad(evidenceId));
			byte[] ct = cipher.doFinal(raw);
			return new FileKey(raw, ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	byte[] unwrap(byte[] wrapped, UUID evidenceId) {
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, master, new GCMParameterSpec(TAG_BYTES * 8, wrapped, 0, NONCE_BYTES));
			cipher.updateAAD(aad(evidenceId));
			return cipher.doFinal(wrapped, NONCE_BYTES, wrapped.length - NONCE_BYTES);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("Cannot unwrap the key of evidence " + evidenceId + " (wrong key?)", e);
		}
	}

	/** Small values (the file's metadata as JSON) under the file key; random nonce, bound to the evidence id. */
	byte[] sealSmall(byte[] plain, byte[] fileKey, UUID evidenceId) {
		try {
			byte[] iv = new byte[NONCE_BYTES];
			random.nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(fileKey, "AES"), new GCMParameterSpec(TAG_BYTES * 8, iv));
			cipher.updateAAD(("taxistes-evidence-meta:" + evidenceId).getBytes(StandardCharsets.US_ASCII));
			byte[] ct = cipher.doFinal(plain);
			return ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	byte[] openSmall(byte[] sealed, byte[] fileKey, UUID evidenceId) {
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(fileKey, "AES"), new GCMParameterSpec(TAG_BYTES * 8, sealed, 0, NONCE_BYTES));
			cipher.updateAAD(("taxistes-evidence-meta:" + evidenceId).getBytes(StandardCharsets.US_ASCII));
			return cipher.doFinal(sealed, NONCE_BYTES, sealed.length - NONCE_BYTES);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("Cannot decrypt the metadata of evidence " + evidenceId, e);
		}
	}

	/** Size of the ciphertext of {@code plainLength} bytes. */
	static long encryptedLength(long plainLength) {
		long chunks = Math.max(1, (plainLength + CHUNK - 1) / CHUNK);
		return MAGIC.length + plainLength + chunks * TAG_BYTES;
	}

	void encrypt(InputStream plain, OutputStream out, byte[] fileKey, UUID evidenceId) throws IOException {
		out.write(MAGIC);
		byte[] current = plain.readNBytes(CHUNK);
		long index = 0;
		while (true) {
			byte[] next = current.length == CHUNK ? plain.readNBytes(CHUNK) : new byte[0];
			boolean last = next.length == 0;
			out.write(seal(Cipher.ENCRYPT_MODE, fileKey, evidenceId, index++, last, current, current.length));
			if (last) {
				return;
			}
			current = next;
		}
	}

	/** Decrypts as it is read; a tampered or truncated file throws {@link IOException} before its bad bytes. */
	InputStream decrypt(InputStream encrypted, byte[] fileKey, UUID evidenceId) throws IOException {
		byte[] magic = encrypted.readNBytes(MAGIC.length);
		if (!Arrays.equals(magic, MAGIC)) {
			throw new IOException("Not an evidence file");
		}
		return new DecryptingStream(encrypted, fileKey, evidenceId);
	}

	private final class DecryptingStream extends FilterInputStream {

		private final byte[] fileKey;
		private final UUID evidenceId;
		private byte[] next;
		private byte[] buffer = new byte[0];
		private int position;
		private long index;
		private boolean done;

		DecryptingStream(InputStream in, byte[] fileKey, UUID evidenceId) throws IOException {
			super(in);
			this.fileKey = fileKey;
			this.evidenceId = evidenceId;
			this.next = in.readNBytes(CHUNK + TAG_BYTES);
			if (next.length < TAG_BYTES) {
				throw new EOFException("Truncated evidence file");
			}
		}

		private boolean fill() throws IOException {
			while (position >= buffer.length) {
				if (done) {
					return false;
				}
				byte[] sealed = next;
				next = in.readNBytes(CHUNK + TAG_BYTES);
				boolean last = next.length == 0;
				if (!last && next.length < TAG_BYTES) {
					throw new EOFException("Truncated evidence file");
				}
				buffer = seal(Cipher.DECRYPT_MODE, fileKey, evidenceId, index++, last, sealed, sealed.length);
				position = 0;
				done = last;
			}
			return true;
		}

		@Override
		public int read() throws IOException {
			return fill() ? buffer[position++] & 0xff : -1;
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException {
			if (len == 0) {
				return 0;
			}
			if (!fill()) {
				return -1;
			}
			int n = Math.min(len, buffer.length - position);
			System.arraycopy(buffer, position, b, off, n);
			position += n;
			return n;
		}

		@Override
		public int available() {
			return buffer.length - position;
		}

		@Override
		public long skip(long n) throws IOException {
			long skipped = 0;
			while (skipped < n && fill()) {
				int step = (int) Math.min(n - skipped, buffer.length - position);
				position += step;
				skipped += step;
			}
			return skipped;
		}

		@Override
		public boolean markSupported() {
			return false;
		}
	}

	private static byte[] seal(int mode, byte[] fileKey, UUID evidenceId, long index, boolean last, byte[] data,
			int length) throws IOException {
		if (index > 0xffffffffL) {
			throw new IOException("Evidence file too large");
		}
		byte[] nonce = new byte[NONCE_BYTES];
		ByteBuffer.wrap(nonce, 7, 4).putInt((int) index);
		nonce[11] = (byte) (last ? 1 : 0);
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(mode, new SecretKeySpec(fileKey, "AES"), new GCMParameterSpec(TAG_BYTES * 8, nonce));
			cipher.updateAAD(aad(evidenceId));
			return cipher.doFinal(data, 0, length);
		}
		catch (GeneralSecurityException e) {
			throw new IOException("Evidence chunk " + index + " failed authentication", e);
		}
	}

	private static byte[] aad(UUID evidenceId) {
		return ("taxistes-evidence:" + evidenceId).getBytes(StandardCharsets.US_ASCII);
	}

	private static byte[] derive(String pepper) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return mac.doFinal("taxistes-evidence-key-v1".getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
