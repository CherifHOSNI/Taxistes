package tn.taxistes.evidence;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/**
 * Removes metadata from photos without re-encoding them: EXIF (GPS position, phone model, serial numbers),
 * XMP, IPTC, comments and text chunks. The apps already re-encode photos before sending them; this is the
 * server's own guarantee, whatever the client did. Anything the parser does not understand is refused.
 */
final class ImageCleaner {

	static final class InvalidImage extends Exception {

		InvalidImage(String message) {
			super(message);
		}
	}

	private ImageCleaner() {
	}

	static String detect(byte[] b) {
		if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) {
			return "image/jpeg";
		}
		if (b.length >= 8 && Arrays.equals(Arrays.copyOf(b, 8), PNG_SIGNATURE)) {
			return "image/png";
		}
		if (b.length >= 12 && ascii(b, 0, 4).equals("RIFF") && ascii(b, 8, 4).equals("WEBP")) {
			return "image/webp";
		}
		return null;
	}

	static byte[] clean(String mediaType, byte[] b) throws InvalidImage {
		return switch (mediaType) {
			case "image/jpeg" -> jpeg(b);
			case "image/png" -> png(b);
			case "image/webp" -> webp(b);
			default -> throw new IllegalArgumentException(mediaType);
		};
	}

	// --- JPEG ----------------------------------------------------------------------------

	/**
	 * Keeps APP0 (JFIF), APP2 only for an ICC profile, APP14 (Adobe, needed to decode CMYK) and every
	 * non-APP segment; drops APP1 (EXIF, XMP), the other APPn (IPTC, maker notes, MPF), comments, and anything
	 * after the end-of-image marker (secondary images such as gain maps carry their own metadata).
	 */
	static byte[] jpeg(byte[] b) throws InvalidImage {
		ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
		out.write(0xFF);
		out.write(0xD8);
		int i = 2;
		while (true) {
			if (i + 1 >= b.length) {
				throw new InvalidImage("JPEG ends without EOI");
			}
			if ((b[i] & 0xff) != 0xFF) {
				throw new InvalidImage("JPEG marker expected at " + i);
			}
			int marker = b[i + 1] & 0xff;
			if (marker == 0xFF) { // fill byte
				i++;
				continue;
			}
			if (marker == 0xD9) {
				out.write(0xFF);
				out.write(0xD9);
				return out.toByteArray();
			}
			if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
				out.write(b, i, 2);
				i += 2;
				continue;
			}
			if (i + 3 >= b.length) {
				throw new InvalidImage("Truncated JPEG segment");
			}
			int length = ((b[i + 2] & 0xff) << 8) | (b[i + 3] & 0xff);
			int end = i + 2 + length;
			if (length < 2 || end > b.length) {
				throw new InvalidImage("Bad JPEG segment length");
			}
			if (keepJpegSegment(marker, b, i + 4, length - 2)) {
				out.write(b, i, end - i);
			}
			i = end;
			if (marker == 0xDA) { // start of scan: entropy-coded data up to the next real marker
				int start = i;
				while (i + 1 < b.length) {
					if ((b[i] & 0xff) == 0xFF) {
						int next = b[i + 1] & 0xff;
						if (next != 0x00 && !(next >= 0xD0 && next <= 0xD7)) {
							break;
						}
					}
					i++;
				}
				out.write(b, start, i - start);
			}
		}
	}

	private static boolean keepJpegSegment(int marker, byte[] b, int dataStart, int dataLength) {
		if (marker == 0xFE) {
			return false; // comment
		}
		if (marker < 0xE0 || marker > 0xEF) {
			return true; // not an APPn segment: tables, frame and scan headers
		}
		return switch (marker) {
			case 0xE0, 0xEE -> true;
			case 0xE2 -> dataLength >= 12 && ascii(b, dataStart, 12).equals("ICC_PROFILE\0");
			default -> false;
		};
	}

	// --- PNG -----------------------------------------------------------------------------

	private static final byte[] PNG_SIGNATURE = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' };
	private static final Set<String> PNG_DROPPED = Set.of("tEXt", "zTXt", "iTXt", "eXIf", "tIME");

	static byte[] png(byte[] b) throws InvalidImage {
		ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
		out.write(b, 0, 8);
		int i = 8;
		boolean first = true;
		while (i + 12 <= b.length) {
			long length = ByteBuffer.wrap(b, i, 4).getInt() & 0xffffffffL;
			String type = ascii(b, i + 4, 4);
			long end = i + 12 + length;
			if (end > b.length) {
				throw new InvalidImage("Truncated PNG chunk " + type);
			}
			if (first && !type.equals("IHDR")) {
				throw new InvalidImage("PNG without IHDR");
			}
			first = false;
			if (!PNG_DROPPED.contains(type)) {
				out.write(b, i, (int) (end - i));
			}
			i = (int) end;
			if (type.equals("IEND")) {
				return out.toByteArray();
			}
		}
		throw new InvalidImage("PNG ends without IEND");
	}

	// --- WebP ----------------------------------------------------------------------------

	static byte[] webp(byte[] b) throws InvalidImage {
		long riffSize = ByteBuffer.wrap(b, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xffffffffL;
		long end = Math.min(b.length, 8 + riffSize);
		ByteArrayOutputStream chunks = new ByteArrayOutputStream(b.length);
		int i = 12;
		boolean image = false;
		while (i + 8 <= end) {
			String type = ascii(b, i, 4);
			long size = ByteBuffer.wrap(b, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xffffffffL;
			long next = i + 8 + size + (size & 1);
			if (i + 8 + size > end) {
				throw new InvalidImage("Truncated WebP chunk " + type);
			}
			int copyEnd = (int) Math.min(next, end);
			if (type.equals("VP8 ") || type.equals("VP8L") || type.equals("ANMF")) {
				image = true;
			}
			if (type.equals("VP8X") && size >= 1) {
				byte[] chunk = Arrays.copyOfRange(b, i, copyEnd);
				chunk[8] &= (byte) ~(0x08 | 0x04); // EXIF and XMP flags
				chunks.writeBytes(chunk);
			}
			else if (!type.equals("EXIF") && !type.equals("XMP ")) {
				chunks.write(b, i, copyEnd - i);
			}
			i = (int) next;
		}
		if (!image) {
			throw new InvalidImage("WebP without image data");
		}
		byte[] body = chunks.toByteArray();
		ByteBuffer out = ByteBuffer.allocate(12 + body.length).order(ByteOrder.LITTLE_ENDIAN);
		out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(4 + body.length)
				.put("WEBP".getBytes(StandardCharsets.US_ASCII)).put(body);
		return out.array();
	}

	private static String ascii(byte[] b, int offset, int length) {
		return new String(b, offset, length, StandardCharsets.ISO_8859_1);
	}
}
