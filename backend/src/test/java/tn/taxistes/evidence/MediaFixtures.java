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

	/** Text a GPS tag would hold; must never survive cleaning. */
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

	/** A JPEG with an EXIF segment, a comment, and a trailing "gain map" after the end-of-image marker. */
	static byte[] jpegWithExif() throws IOException {
		byte[] plain = encode("jpg");
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(plain, 0, 2); // SOI
		segment(out, 0xE1, ("Exif\0\0" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
		segment(out, 0xFE, SECRET.getBytes(StandardCharsets.ISO_8859_1));
		out.write(plain, 2, plain.length - 2);
		out.write(0xFF);
		out.write(0xD8);
		segment(out, 0xE1, ("Exif\0\0" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
		out.write(0xFF);
		out.write(0xD9);
		return out.toByteArray();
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
		byte[] location = box("©xyz", SECRET.getBytes(StandardCharsets.ISO_8859_1));
		byte[] trak = box("trak", concat(fullBox("tkhd", 0, new byte[80]), box("udta", location)));
		byte[] mvhd = mvhd(1000, durationMs);
		byte[] moov = box("moov", concat(mvhd, trak, box("meta", location), box("udta", location)));
		byte[] ftyp = box("ftyp", "isom\0\0\2\0isomiso2mp41".getBytes(StandardCharsets.ISO_8859_1));
		return concat(ftyp, moov, box("mdat", new byte[256]));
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
