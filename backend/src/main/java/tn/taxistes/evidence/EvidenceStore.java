package tn.taxistes.evidence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * Where encrypted evidence files live, apart from the database: a directory in development, a separate
 * S3-compatible host in production ({@code taxistes.evidence.store}). It only ever receives ciphertext.
 */
interface EvidenceStore {

	void put(String key, Path encryptedFile) throws IOException;

	/** The stored bytes; throws {@link java.io.FileNotFoundException} when the key is unknown. */
	InputStream get(String key) throws IOException;

	/** Idempotent: deleting a missing key is not an error. */
	void delete(String key) throws IOException;
}
