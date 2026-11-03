package tn.taxistes.evidence;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.TaxistesProperties;

/**
 * From the bytes an app sent to a clean file ready for encryption: size limit per kind, type detected from the
 * content (never trusted from {@code Content-Type}), metadata removed, video duration checked.
 */
@Component
class EvidenceProcessor {

	/** A cleaned file in a temporary directory; delete {@link #dir} once done. */
	record Processed(EvidenceKind kind, String mediaType, Path file, long size, Integer durationMs, Path dir) {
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
			long size = copyAtMost(body, received, limit);
			if (size == 0) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "evidence.empty");
			}
			byte[] head;
			try (InputStream in = Files.newInputStream(received)) {
				head = in.readNBytes(16);
			}
			Processed processed = switch (declared) {
				case PHOTO -> photo(received, head, dir);
				case VIDEO -> video(received, head, dir);
				case DOCUMENT -> document(received, head, dir);
			};
			if (processed.size() > limit) { // a rewritten PDF can grow a little
				throw tooLarge();
			}
			return processed;
		}
		catch (IOException | RuntimeException e) {
			deleteQuietly(dir);
			throw e;
		}
	}

	private Processed photo(Path received, byte[] head, Path dir) throws IOException {
		String type = ImageCleaner.detect(head);
		if (type == null) {
			throw mismatch(EvidenceKind.PHOTO);
		}
		byte[] clean;
		try {
			clean = ImageCleaner.clean(type, Files.readAllBytes(received));
		}
		catch (ImageCleaner.InvalidImage e) {
			throw invalid();
		}
		Path out = Files.write(dir.resolve("clean"), clean);
		return new Processed(EvidenceKind.PHOTO, type, out, clean.length, null, dir);
	}

	private Processed video(Path received, byte[] head, Path dir) throws IOException {
		String type = VideoCleaner.detect(head);
		if (type == null) {
			throw mismatch(EvidenceKind.VIDEO);
		}
		VideoCleaner.Result result;
		try {
			result = VideoCleaner.clean(received, type);
		}
		catch (VideoCleaner.InvalidVideo e) {
			throw invalid();
		}
		long maxMs = config.maxVideoDuration().toMillis();
		// a phone that stops recording at 30 s may write 30.03 s
		if (result.durationMs() > maxMs + 500) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "evidence.video.tooLong",
					config.maxVideoDuration().toSeconds());
		}
		Path out = Files.move(received, dir.resolve("clean"), StandardCopyOption.ATOMIC_MOVE);
		return new Processed(EvidenceKind.VIDEO, type, out, Files.size(out), Math.toIntExact(result.durationMs()), dir);
	}

	private Processed document(Path received, byte[] head, Path dir) throws IOException {
		if (!PdfCleaner.detect(head)) {
			throw mismatch(EvidenceKind.DOCUMENT);
		}
		Path out = dir.resolve("clean");
		try {
			PdfCleaner.clean(received, out);
		}
		catch (PdfCleaner.InvalidPdf e) {
			throw invalid();
		}
		return new Processed(EvidenceKind.DOCUMENT, "application/pdf", out, Files.size(out), null, dir);
	}

	private long copyAtMost(InputStream in, Path target, long limit) throws IOException {
		byte[] buffer = new byte[64 * 1024];
		long total = 0;
		try (OutputStream out = Files.newOutputStream(target)) {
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

	private static ApiException mismatch(EvidenceKind expected) {
		return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "evidence.type.unsupported");
	}

	private static ApiException invalid() {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "evidence.file.invalid");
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
