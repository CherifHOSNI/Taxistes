package tn.taxistes.evidence;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** What a file is, from the passenger's point of view; each kind has its own size limit. */
public enum EvidenceKind {
	PHOTO(List.of("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")),
	VIDEO(List.of("video/mp4", "video/quicktime")),
	DOCUMENT(List.of("application/pdf"));

	private final List<String> mediaTypes;

	EvidenceKind(List<String> mediaTypes) {
		this.mediaTypes = mediaTypes;
	}

	public List<String> mediaTypes() {
		return mediaTypes;
	}

	/** The kind a declared {@code Content-Type} asks for (parameters ignored), if it is one we take. */
	static Optional<EvidenceKind> ofMediaType(String contentType) {
		if (contentType == null) {
			return Optional.empty();
		}
		String type = contentType.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
		for (EvidenceKind kind : values()) {
			if (kind.mediaTypes.contains(type)) {
				return Optional.of(kind);
			}
		}
		return Optional.empty();
	}
}
