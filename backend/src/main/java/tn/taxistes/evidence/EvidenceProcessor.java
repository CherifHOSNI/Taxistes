package tn.taxistes.evidence;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;
import tn.taxistes.evidence.EvidenceDtos.EvidenceMetadata;

/**
 * From the bytes an app sent to a file ready for encryption: size limit per kind, type detected from the content
 * (never trusted from {@code Content-Type}), video duration checked, metadata read. The file itself is kept exactly
 * as received, so its SHA-256 still matches what the passenger's phone holds.
 */
@Component
class EvidenceProcessor {

	/** A received file in a temporary directory; delete {@link #dir} once done. */
	record Processed(EvidenceKind kind, String mediaType, Path file, long size, Integer durationMs, String sha256,
			EvidenceMetadata metadata, Path dir) {
	}

	private final TaxistesProperties.Evidence config;

	EvidenceProcessor(TaxistesProperties props) {
		this.config = props.evidence();
	}

	long limit(EvidenceKind kind) {
		return switch (kind) {
			case PHOTO -> config.maxPhoto().toBytes();
			case VIDEO -> config.maxVideo().toBytes();
			case DOCUMENT -> config.maxDocument().toBytes();
		};
	}

	Processed process(EvidenceKind declared, InputStream body) throws IOException {
		long limit = limit(declared);
		Path dir = Files.createTempDirectory("evidence-");
		try {
			Path received = dir.resolve("received");
			MessageDigest sha = sha256();
			long size = copyAtMost(body, received, limit, sha);
			if (size == 0) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "evidence.empty");
			}
			byte[] head;
			try (InputStream in = Files.newInputStream(received)) {
				head = in.readNBytes(16);
			}
			MediaInspector.Inspection inspection = inspect(declared, received, head);
			Long duration = inspection.durationMs();
			if (duration != null && duration > config.maxVideoDuration().toMillis() + 500) {
				// a phone that stops recording at 30 s may write 30.03 s
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "evidence.video.tooLong",
						config.maxVideoDuration().toSeconds());
			}
			return new Processed(declared, inspection.mediaType(), received, size,
					duration == null ? null : Math.toIntExact(duration), HexFormat.of().formatHex(sha.digest()),
					inspection.metadata(), dir);
		}
		catch (IOException | RuntimeException e) {
			deleteQuietly(dir);
			throw e;
		}
	}

	private static MediaInspector.Inspection inspect(EvidenceKind kind, Path file, byte[] head) throws IOException {
		try {
			return switch (kind) {
				case PHOTO -> {
					String type = MediaInspector.detectPhoto(head);
					if (type == null) {
						throw unsupported();
					}
					yield MediaInspector.photo(file, type);
				}
				case VIDEO -> {
					String type = MediaInspector.detectVideo(head);
					if (type == null) {
						throw unsupported();
					}
					yield MediaInspector.video(file, type);
				}
				case DOCUMENT -> {
					if (!MediaInspector.detectPdf(head)) {
						throw unsupported();
					}
					yield MediaInspector.pdf(file);
				}
			};
		}
		catch (MediaInspector.InvalidMedia e) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "evidence.file.invalid");
		}
	}

	private long copyAtMost(InputStream in, Path target, long limit, MessageDigest sha) throws IOException {
		byte[] buffer = new byte[64 * 1024];
		long total = 0;
		try (OutputStream out = new DigestOutputStream(Files.newOutputStream(target), sha)) {
			int n;
			while ((n = in.read(buffer)) > 0) {
				total += n;
				if (total > limit) {
					throw tooLarge();
				}
				out.write(buffer, 0, n);
			}
		}
		return total;
	}

	/** Arguments: the photo, document and video limits in MB. */
	ApiException tooLarge() {
		return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "evidence.tooLarge", config.maxPhoto().toMegabytes(),
				config.maxDocument().toMegabytes(), config.maxVideo().toMegabytes());
	}

	private static ApiException unsupported() {
		return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "evidence.type.unsupported");
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	static void deleteQuietly(Path dir) {
		if (dir == null) {
			return;
		}
		try (var files = Files.list(dir)) {
			for (Path p : files.toList()) {
				Files.deleteIfExists(p);
			}
			Files.deleteIfExists(dir);
		}
		catch (IOException ignored) {
			// temporary directory: the OS cleans it eventually
		}
	}
}
