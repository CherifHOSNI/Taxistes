package tn.taxistes.evidence;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Pattern;

/** Development store: one file per key under {@code taxistes.evidence.local-dir}. */
class LocalEvidenceStore implements EvidenceStore {

	private static final Pattern KEY = Pattern.compile("[a-z0-9-]{1,80}");

	private final Path root;

	LocalEvidenceStore(Path root) throws IOException {
		this.root = Files.createDirectories(root.toAbsolutePath().normalize());
	}

	@Override
	public void put(String key, Path encryptedFile) throws IOException {
		Path target = path(key);
		Path partial = target.resolveSibling(key + ".part");
		Files.copy(encryptedFile, partial, StandardCopyOption.REPLACE_EXISTING);
		Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	@Override
	public InputStream get(String key) throws IOException {
		try {
			return Files.newInputStream(path(key));
		}
		catch (NoSuchFileException e) {
			throw new FileNotFoundException(key);
		}
	}

	@Override
	public void delete(String key) throws IOException {
		Files.deleteIfExists(path(key));
	}

	private Path path(String key) {
		if (!KEY.matcher(key).matches()) {
			throw new IllegalArgumentException("Bad evidence key");
		}
		return root.resolve(key);
	}
}
