package tn.taxistes.evidence;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;

/**
 * Removes metadata from an MP4 or QuickTime file in place, without re-encoding and without moving a byte:
 * the boxes that hold it ({@code udta}, {@code meta}, {@code uuid}: GPS position, phone model, XMP) are renamed
 * {@code free}, which every player skips, and filled with zeros, so the offsets of the media data stay valid. Creation and
 * modification times in the movie, track and media headers are zeroed. Also reads the duration.
 */
final class VideoCleaner {

	static final class InvalidVideo extends Exception {

		InvalidVideo(String message) {
			super(message);
		}
	}

	record Result(String mediaType, long durationMs) {
	}

	private static final Set<String> CONTAINERS = Set.of("moov", "trak", "mdia", "minf", "edts", "dinf", "stbl");
	private static final Set<String> HIDDEN = Set.of("udta", "meta", "uuid");
	private static final Set<String> HEADERS = Set.of("mvhd", "tkhd", "mdhd");
	private static final int MAX_DEPTH = 8;

	private VideoCleaner() {
	}

	/** {@code ftyp} first: QuickTime ({@code qt  }) or one of the MP4 brands. */
	static String detect(byte[] head) {
		if (head.length < 12 || !ascii(head, 4, 4).equals("ftyp")) {
			return null;
		}
		String brand = ascii(head, 8, 4);
		if (brand.equals("qt  ")) {
			return "video/quicktime";
		}
		if (Set.of("isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1", "M4V ", "MSNV", "3gp4", "3gp5",
				"3gp6", "dash").contains(brand)) {
			return "video/mp4";
		}
		return null;
	}

	static Result clean(Path file, String mediaType) throws IOException, InvalidVideo {
		try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "rw")) {
			long[] duration = { -1 };
			boolean[] movie = { false };
			walk(f, 0, f.length(), 0, duration, movie);
			if (!movie[0] || duration[0] < 0) {
				throw new InvalidVideo("No movie header");
			}
			return new Result(mediaType, duration[0]);
		}
	}

	private static void walk(RandomAccessFile f, long start, long end, int depth, long[] duration, boolean[] movie)
			throws IOException, InvalidVideo {
		if (depth > MAX_DEPTH) {
			throw new InvalidVideo("Boxes nested too deep");
		}
		long pos = start;
		while (pos + 8 <= end) {
			f.seek(pos);
			long size = f.readInt() & 0xffffffffL;
			byte[] typeBytes = new byte[4];
			f.readFully(typeBytes);
			String type = new String(typeBytes, StandardCharsets.ISO_8859_1);
			long header = 8;
			if (size == 1) {
				size = f.readLong();
				header = 16;
			}
			else if (size == 0) {
				size = end - pos; // up to the end of the enclosing box
			}
			if (size < header || pos + size > end) {
				throw new InvalidVideo("Bad size for box " + type);
			}
			if (HIDDEN.contains(type)) {
				f.seek(pos + 4);
				f.write("free".getBytes(StandardCharsets.US_ASCII));
				zero(f, pos + header, size - header); // a renamed box still holds its bytes
			}
			else if (CONTAINERS.contains(type)) {
				if (type.equals("moov")) {
					movie[0] = true;
				}
				walk(f, pos + header, pos + size, depth + 1, duration, movie);
			}
			else if (HEADERS.contains(type)) {
				long d = header(f, pos + header, size - header, type.equals("mvhd"));
				if (type.equals("mvhd")) {
					duration[0] = d;
				}
			}
			pos += size;
		}
	}

	private static void zero(RandomAccessFile f, long from, long length) throws IOException {
		byte[] zeros = new byte[(int) Math.min(length, 64 * 1024)];
		f.seek(from);
		for (long left = length; left > 0; left -= zeros.length) {
			f.write(zeros, 0, (int) Math.min(left, zeros.length));
		}
	}

	/** Zeroes the two timestamps of a full-box header; for mvhd also returns the duration in ms. */
	private static long header(RandomAccessFile f, long body, long length, boolean movieHeader)
			throws IOException, InvalidVideo {
		f.seek(body);
		int version = f.readUnsignedByte();
		int timeBytes = version == 1 ? 8 : 4;
		if (length < 4 + 2L * timeBytes + 4 + timeBytes) {
			throw new InvalidVideo("Short header box");
		}
		f.seek(body + 4);
		f.write(new byte[2 * timeBytes]);
		if (!movieHeader) {
			return -1;
		}
		long timescale = f.readInt() & 0xffffffffL;
		long units = version == 1 ? f.readLong() : f.readInt() & 0xffffffffL;
		if (timescale == 0 || units < 0) {
			throw new InvalidVideo("Bad movie duration");
		}
		return units * 1000 / timescale;
	}

	private static String ascii(byte[] b, int offset, int length) {
		return new String(b, offset, length, StandardCharsets.ISO_8859_1);
	}
}
