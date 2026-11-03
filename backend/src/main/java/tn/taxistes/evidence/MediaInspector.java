package tn.taxistes.evidence;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.lang.GeoLocation;
import com.drew.lang.Rational;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.Tag;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;
import com.drew.metadata.exif.GpsDirectory;
import com.drew.metadata.mov.QuickTimeDirectory;
import com.drew.metadata.mov.metadata.QuickTimeMetadataDirectory;
import com.drew.metadata.mp4.Mp4Directory;

import tn.taxistes.evidence.EvidenceDtos.EvidenceMetadata;
import tn.taxistes.evidence.EvidenceDtos.MetadataTag;

/**
 * Checks what a file really is and reads its metadata, without changing a byte: the date it was taken, the GPS
 * position, the device and software are part of the evidence (Phase 14). The summary fields are filled from
 * EXIF (photos), QuickTime / MP4 (videos) or the PDF information dictionary; every tag read is also kept.
 */
final class MediaInspector {

	static final class InvalidMedia extends Exception {

		InvalidMedia(String message, Throwable cause) {
			super(message, cause);
		}
	}

	record Inspection(String mediaType, Long durationMs, EvidenceMetadata metadata) {
	}

	private static final int MAX_TAGS = 400;
	private static final int MAX_VALUE = 300;
	private static final Set<String> HEIF_BRANDS = Set.of("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1");
	private static final Set<String> MP4_BRANDS = Set.of("isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1",
			"M4V ", "MSNV", "3gp4", "3gp5", "3gp6", "dash");
	private static final Pattern ISO6709 = Pattern.compile("([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)?");

	private MediaInspector() {
	}

	// --- detection -----------------------------------------------------------------------

	static String detectPhoto(byte[] b) {
		if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) {
			return "image/jpeg";
		}
		if (b.length >= 8 && (b[0] & 0xff) == 0x89 && ascii(b, 1, 3).equals("PNG")) {
			return "image/png";
		}
		if (b.length >= 12 && ascii(b, 0, 4).equals("RIFF") && ascii(b, 8, 4).equals("WEBP")) {
			return "image/webp";
		}
		if (b.length >= 12 && ascii(b, 4, 4).equals("ftyp") && HEIF_BRANDS.contains(ascii(b, 8, 4))) {
			return "image/heic";
		}
		return null;
	}

	static String detectVideo(byte[] b) {
		if (b.length < 12 || !ascii(b, 4, 4).equals("ftyp")) {
			return null;
		}
		String brand = ascii(b, 8, 4);
		return brand.equals("qt  ") ? "video/quicktime" : MP4_BRANDS.contains(brand) ? "video/mp4" : null;
	}

	static boolean detectPdf(byte[] b) {
		return b.length >= 5 && ascii(b, 0, 5).equals("%PDF-");
	}

	// --- inspection ----------------------------------------------------------------------

	static Inspection photo(Path file, String mediaType) throws InvalidMedia {
		Metadata metadata = read(file);
		return new Inspection(mediaType, null, summary(metadata));
	}

	static Inspection video(Path file, String mediaType) throws InvalidMedia, IOException {
		long duration = movieDuration(file);
		Metadata metadata = read(file);
		return new Inspection(mediaType, duration, summary(metadata));
	}

	static Inspection pdf(Path file) throws InvalidMedia {
		try (PDDocument doc = Loader.loadPDF(file.toFile())) {
			if (doc.isEncrypted()) {
				throw new InvalidMedia("Encrypted PDF", null);
			}
			if (doc.getNumberOfPages() == 0) {
				throw new InvalidMedia("PDF without pages", null);
			}
			PDDocumentInformation info = doc.getDocumentInformation();
			List<MetadataTag> tags = new ArrayList<>();
			for (String key : info.getMetadataKeys()) {
				Object value = info.getCOSObject().getDictionaryObject(key);
				if (value != null) {
					tags.add(tag("PDF", key, text(value)));
				}
			}
			tags.add(tag("PDF", "Pages", String.valueOf(doc.getNumberOfPages())));
			String software = join(info.getCreator(), info.getProducer());
			return new Inspection("application/pdf", null, new EvidenceMetadata(
					date(info.getCreationDate()), null, null, null, null, software, clip(info.getAuthor()), limit(tags)));
		}
		catch (IOException e) { // includes InvalidPasswordException
			throw new InvalidMedia("Unreadable PDF", e);
		}
	}

	private static Metadata read(Path file) throws InvalidMedia {
		try {
			return ImageMetadataReader.readMetadata(file.toFile());
		}
		catch (ImageProcessingException | IOException e) {
			throw new InvalidMedia("Unreadable file", e);
		}
	}

	private static EvidenceMetadata summary(Metadata metadata) {
		String takenAt = null;
		Double latitude = null;
		Double longitude = null;
		Double altitude = null;
		String make = null;
		String model = null;
		String software = null;

		ExifSubIFDDirectory exif = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
		if (exif != null) {
			takenAt = join(exif.getString(ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL),
					exif.getString(ExifSubIFDDirectory.TAG_TIME_ZONE_ORIGINAL));
		}
		ExifIFD0Directory ifd0 = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
		if (ifd0 != null) {
			make = ifd0.getString(ExifIFD0Directory.TAG_MAKE);
			model = ifd0.getString(ExifIFD0Directory.TAG_MODEL);
			software = ifd0.getString(ExifIFD0Directory.TAG_SOFTWARE);
			if (takenAt == null) {
				takenAt = ifd0.getString(ExifIFD0Directory.TAG_DATETIME);
			}
		}
		for (GpsDirectory gps : metadata.getDirectoriesOfType(GpsDirectory.class)) {
			GeoLocation location = gps.getGeoLocation();
			if (location != null && !location.isZero()) {
				latitude = location.getLatitude();
				longitude = location.getLongitude();
				Rational alt = gps.getRational(GpsDirectory.TAG_ALTITUDE);
				if (alt != null) {
					Integer ref = gps.getInteger(GpsDirectory.TAG_ALTITUDE_REF);
					altitude = (ref != null && ref == 1 ? -1 : 1) * alt.doubleValue();
				}
				break;
			}
		}
		QuickTimeMetadataDirectory qt = metadata.getFirstDirectoryOfType(QuickTimeMetadataDirectory.class);
		if (qt != null) {
			takenAt = first(takenAt, qt.getString(QuickTimeMetadataDirectory.TAG_CREATION_DATE));
			make = first(make, qt.getString(QuickTimeMetadataDirectory.TAG_MAKE));
			model = first(model, qt.getString(QuickTimeMetadataDirectory.TAG_MODEL));
			software = first(software, qt.getString(QuickTimeMetadataDirectory.TAG_SOFTWARE));
			Matcher m = iso6709(qt.getString(QuickTimeMetadataDirectory.TAG_LOCATION_ISO6709));
			if (latitude == null && m != null) {
				latitude = Double.parseDouble(m.group(1));
				longitude = Double.parseDouble(m.group(2));
				altitude = m.group(3) == null ? null : Double.parseDouble(m.group(3));
			}
		}
		QuickTimeDirectory movie = metadata.getFirstDirectoryOfType(QuickTimeDirectory.class);
		if (movie != null) {
			takenAt = first(takenAt, movie.getDescription(QuickTimeDirectory.TAG_CREATION_TIME));
		}
		Mp4Directory mp4 = metadata.getFirstDirectoryOfType(Mp4Directory.class);
		if (mp4 != null) {
			takenAt = first(takenAt, mp4.getDescription(Mp4Directory.TAG_CREATION_TIME));
			if (latitude == null && mp4.containsTag(Mp4Directory.TAG_LATITUDE)) {
				latitude = mp4.getDoubleObject(Mp4Directory.TAG_LATITUDE);
				longitude = mp4.getDoubleObject(Mp4Directory.TAG_LONGITUDE);
			}
		}

		List<MetadataTag> tags = new ArrayList<>();
		for (Directory directory : metadata.getDirectories()) {
			for (Tag tag : directory.getTags()) {
				String value = tag.getDescription();
				if (value != null && !value.isBlank()) {
					tags.add(tag(directory.getName(), tag.getTagName(), value));
				}
			}
			directory.getErrors().forEach(error -> tags.add(tag(directory.getName(), "Error", error)));
		}
		return new EvidenceMetadata(clip(takenAt), latitude, longitude, altitude, clip(join(make, model)),
				clip(software), null, limit(tags));
	}

	/** Duration from the movie header, and a check that the file is a movie at all. Read only. */
	static long movieDuration(Path file) throws IOException, InvalidMedia {
		try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "r")) {
			long[] duration = { -1 };
			walk(f, 0, f.length(), 0, duration);
			if (duration[0] < 0) {
				throw new InvalidMedia("No movie header", null);
			}
			return duration[0];
		}
	}

	private static void walk(RandomAccessFile f, long start, long end, int depth, long[] duration)
			throws IOException, InvalidMedia {
		if (depth > 8) {
			throw new InvalidMedia("Boxes nested too deep", null);
		}
		long pos = start;
		while (pos + 8 <= end) {
			f.seek(pos);
			long size = f.readInt() & 0xffffffffL;
			byte[] type = new byte[4];
			f.readFully(type);
			String name = new String(type, StandardCharsets.ISO_8859_1);
			long header = 8;
			if (size == 1) {
				size = f.readLong();
				header = 16;
			}
			else if (size == 0) {
				size = end - pos;
			}
			if (size < header || pos + size > end) {
				throw new InvalidMedia("Bad size for box " + name, null);
			}
			if (name.equals("moov")) {
				walk(f, pos + header, pos + size, depth + 1, duration);
			}
			else if (name.equals("mvhd") && depth == 1) {
				f.seek(pos + header);
				int version = f.readUnsignedByte();
				f.seek(pos + header + 4 + (version == 1 ? 16 : 8));
				long timescale = f.readInt() & 0xffffffffL;
				long units = version == 1 ? f.readLong() : f.readInt() & 0xffffffffL;
				if (timescale == 0 || units < 0) {
					throw new InvalidMedia("Bad movie duration", null);
				}
				duration[0] = units * 1000 / timescale;
			}
			pos += size;
		}
	}

	// --- helpers -------------------------------------------------------------------------

	private static Matcher iso6709(String value) {
		if (value == null) {
			return null;
		}
		Matcher m = ISO6709.matcher(value.strip());
		return m.lookingAt() ? m : null;
	}

	private static MetadataTag tag(String directory, String name, String value) {
		return new MetadataTag(clip(directory), clip(name), clip(value));
	}

	private static List<MetadataTag> limit(List<MetadataTag> tags) {
		return tags.size() > MAX_TAGS ? List.copyOf(tags.subList(0, MAX_TAGS)) : List.copyOf(tags);
	}

	private static String date(Calendar calendar) {
		return calendar == null ? null : calendar.toInstant().toString();
	}

	private static String text(Object cos) {
		return cos instanceof org.apache.pdfbox.cos.COSString s ? s.getString() : String.valueOf(cos);
	}

	private static String first(String current, String candidate) {
		return current != null ? current : candidate == null || candidate.isBlank() ? null : candidate.strip();
	}

	private static String join(String a, String b) {
		String x = a == null || a.isBlank() ? null : a.strip();
		String y = b == null || b.isBlank() ? null : b.strip();
		if (x == null) {
			return y;
		}
		return y == null || y.startsWith(x) ? (y == null ? x : y) : x + " " + y;
	}

	private static String clip(String value) {
		if (value == null) {
			return null;
		}
		String v = value.replace('\u0000', ' ').strip();
		return v.length() > MAX_VALUE ? v.substring(0, MAX_VALUE) + "…" : v;
	}

	private static String ascii(byte[] b, int offset, int length) {
		return new String(b, offset, length, StandardCharsets.ISO_8859_1);
	}
}
