package tn.taxistes.evidence;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;

/** Small files that carry the metadata the cleaners must remove. */
final class MediaFixtures {

	/** Text written in the metadata of the fixtures. */
	static final String SECRET = "GPS 36.80651 10.18149 iPhone SN-ABC123";

	private MediaFixtures() {
	}

	static BufferedImage picture() {
		BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setColor(Color.ORANGE);
		g.fillRect(0, 0, 64, 48);
		g.setColor(Color.BLUE);
		g.fillOval(10, 10, 30, 20);
		g.dispose();
		return image;
	}

	/** A JPEG with a real EXIF block: make, model, date taken and a GPS position (Tunis, 36.8065 N 10.1815 E). */
	static byte[] jpegWithExif() throws IOException {
		byte[] plain = encode("jpg");
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(plain, 0, 2); // SOI
		byte[] exif = concat("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1), tiff());
		segment(out, 0xE1, exif);
		out.write(plain, 2, plain.length - 2);
		return out.toByteArray();
	}

	/**
	 * Big-endian TIFF: IFD0 (Make, Model, ExifIFD pointer, GPS pointer), Exif IFD (DateTimeOriginal) and GPS IFD
	 * (N/E references and three rationals each). Offsets are from the start of the TIFF header.
	 */
	private static byte[] tiff() {
		String make = "Samsung\0";
		String model = "Galaxy S25\0";
		String taken = "2026:11:03 10:41:07\0";
		int ifd0 = 8;
		int ifd0Size = 2 + 4 * 12 + 4;
		int exifIfd = ifd0 + ifd0Size;
		int exifSize = 2 + 12 + 4;
		int gpsIfd = exifIfd + exifSize;
		int gpsSize = 2 + 4 * 12 + 4;
		int data = gpsIfd + gpsSize;
		int makeAt = data;
		int modelAt = makeAt + make.length();
		int takenAt = modelAt + model.length();
		int latAt = takenAt + taken.length();
		int lonAt = latAt + 24;
		ByteBuffer b = ByteBuffer.allocate(lonAt + 24);
		b.put("MM".getBytes(StandardCharsets.US_ASCII)).putShort((short) 42).putInt(ifd0);
		b.putShort((short) 4);
		entry(b, 0x010F, 2, make.length(), makeAt);
		entry(b, 0x0110, 2, model.length(), modelAt);
		entry(b, 0x8769, 4, 1, exifIfd);
		entry(b, 0x8825, 4, 1, gpsIfd);
		b.putInt(0);
		b.putShort((short) 1);
		entry(b, 0x9003, 2, taken.length(), takenAt);
		b.putInt(0);
		b.putShort((short) 4);
		b.putShort((short) 1).putShort((short) 2).putInt(2).put(new byte[] { 'N', 0, 0, 0 });
		entry(b, 2, 5, 3, latAt);
		b.putShort((short) 3).putShort((short) 2).putInt(2).put(new byte[] { 'E', 0, 0, 0 });
		entry(b, 4, 5, 3, lonAt);
		b.putInt(0);
		b.put(make.getBytes(StandardCharsets.US_ASCII)).put(model.getBytes(StandardCharsets.US_ASCII))
				.put(taken.getBytes(StandardCharsets.US_ASCII));
		// 36° 48' 23.4" and 10° 10' 53.4"
		b.putInt(36).putInt(1).putInt(48).putInt(1).putInt(234).putInt(10);
		b.putInt(10).putInt(1).putInt(10).putInt(1).putInt(534).putInt(10);
		return b.array();
	}

	private static void entry(ByteBuffer b, int tag, int type, int count, int offset) {
		b.putShort((short) tag).putShort((short) type).putInt(count).putInt(offset);
	}

	/** A PNG with a tEXt chunk right after IHDR. */
	static byte[] pngWithText() throws IOException {
		byte[] plain = encode("png");
		int ihdrEnd = 8 + 12 + 13;
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(plain, 0, ihdrEnd);
		pngChunk(out, "tEXt", ("Comment\0" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
		out.write(plain, ihdrEnd, plain.length - ihdrEnd);
		return out.toByteArray();
	}

	/** Not a decodable picture, but a structurally valid WebP: VP8X (EXIF flag set), VP8L, EXIF and XMP chunks. */
	static byte[] webpWithExif() {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		riffChunk(body, "VP8X", new byte[] { 0x08 | 0x04, 0, 0, 0, 63, 0, 0, 47, 0, 0 });
		riffChunk(body, "VP8L", new byte[] { 0x2f, 1, 2, 3, 4 });
		riffChunk(body, "EXIF", SECRET.getBytes(StandardCharsets.ISO_8859_1));
		riffChunk(body, "XMP ", SECRET.getBytes(StandardCharsets.ISO_8859_1));
		byte[] chunks = body.toByteArray();
		ByteBuffer out = ByteBuffer.allocate(12 + chunks.length).order(ByteOrder.LITTLE_ENDIAN);
		out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(4 + chunks.length)
				.put("WEBP".getBytes(StandardCharsets.US_ASCII)).put(chunks);
		return out.array();
	}

	/**
	 * A QuickTime-like MP4 skeleton: ftyp, moov (mvhd, trak with tkhd and udta, meta, udta) and mdat. Not
	 * playable, but every box the cleaner looks at is where a phone puts it.
	 */
	static byte[] mp4(long durationMs) {
		byte[] iso = "+36.8065+010.1815/".getBytes(StandardCharsets.ISO_8859_1);
		byte[] location = box("©xyz", concat(new byte[] { 0, (byte) iso.length, 0x15, (byte) 0xc7 }, iso));
		byte[] trak = box("trak", concat(fullBox("tkhd", 0, new byte[80]), box("udta", location)));
		byte[] mvhd = mvhd(1000, durationMs);
		byte[] moov = box("moov", concat(mvhd, trak, box("meta", location), box("udta", location)));
		byte[] ftyp = box("ftyp", "isom\0\0\2\0isomiso2mp41".getBytes(StandardCharsets.ISO_8859_1));
		return concat(ftyp, moov, box("mdat", new byte[256]));
	}

	/** Only the start of a HEIC file: enough for detection. */
	static byte[] heicHead() {
		return concat(box("ftyp", "heic\0\0\0\0mif1heic".getBytes(StandardCharsets.ISO_8859_1)), box("meta", new byte[8]));
	}

	private static byte[] mvhd(long timescale, long durationMs) {
		ByteBuffer b = ByteBuffer.allocate(96);
		b.putInt(0x5a5a5a5a).putInt(0x5b5b5b5b); // creation and modification time
		b.putInt((int) timescale).putInt((int) (durationMs * timescale / 1000));
		return fullBox("mvhd", 0, b.array());
	}

	/** A PDF with an author, a title and an open action running JavaScript. */
	static byte[] pdf(boolean encrypted) throws IOException {
		try (PDDocument doc = new PDDocument()) {
			doc.addPage(new PDPage());
			PDDocumentInformation info = new PDDocumentInformation();
			info.setAuthor(SECRET);
			info.setTitle("Ticket de taxi");
			doc.setDocumentInformation(info);
			doc.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('" + SECRET + "')"));
			if (encrypted) {
				StandardProtectionPolicy policy = new StandardProtectionPolicy("owner", "user", new AccessPermission());
				policy.setEncryptionKeyLength(128);
				doc.protect(policy);
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			doc.save(out);
			return out.toByteArray();
		}
	}

	static boolean contains(byte[] haystack, String needle) {
		return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
	}

	// --- builders ------------------------------------------------------------------------

	private static byte[] encode(String format) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(picture(), format, out);
		return out.toByteArray();
	}

	private static void segment(ByteArrayOutputStream out, int marker, byte[] data) {
		out.write(0xFF);
		out.write(marker);
		out.write((data.length + 2) >> 8);
		out.write((data.length + 2) & 0xff);
		out.writeBytes(data);
	}

	private static void pngChunk(ByteArrayOutputStream out, String type, byte[] data) {
		byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
		out.writeBytes(ByteBuffer.allocate(4).putInt(data.length).array());
		out.writeBytes(typeBytes);
		out.writeBytes(data);
		CRC32 crc = new CRC32();
		crc.update(typeBytes);
		crc.update(data);
		out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
	}

	private static void riffChunk(ByteArrayOutputStream out, String type, byte[] data) {
		out.writeBytes(type.getBytes(StandardCharsets.US_ASCII));
		out.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.length).array());
		out.writeBytes(data);
		if ((data.length & 1) == 1) {
			out.write(0);
		}
	}

	static byte[] box(String type, byte[] payload) {
		return ByteBuffer.allocate(8 + payload.length).putInt(8 + payload.length)
				.put(type.getBytes(StandardCharsets.ISO_8859_1)).put(payload).array();
	}

	private static byte[] fullBox(String type, int version, byte[] payload) {
		return box(type, concat(new byte[] { (byte) version, 0, 0, 0 }, payload));
	}

	static byte[] concat(byte[]... parts) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (byte[] p : parts) {
			out.writeBytes(p);
		}
		return out.toByteArray();
	}
}
