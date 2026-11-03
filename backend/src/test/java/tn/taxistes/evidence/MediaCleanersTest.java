package tn.taxistes.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.taxistes.evidence.MediaFixtures.SECRET;
import static tn.taxistes.evidence.MediaFixtures.contains;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MediaCleanersTest {

	@TempDir
	Path dir;

	@Test
	void jpegLosesExifCommentsAndTrailingImages() throws Exception {
		byte[] dirty = MediaFixtures.jpegWithExif();
		assertThat(ImageCleaner.detect(dirty)).isEqualTo("image/jpeg");

		byte[] clean = ImageCleaner.clean("image/jpeg", dirty);

		assertThat(contains(dirty, SECRET)).isTrue();
		assertThat(contains(clean, SECRET)).isFalse();
		assertThat(contains(clean, "Exif")).isFalse();
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(clean));
		assertThat(image.getWidth()).isEqualTo(64);
		assertThat(image.getHeight()).isEqualTo(48);
		assertThat(clean[clean.length - 2] & 0xff).isEqualTo(0xFF);
		assertThat(clean[clean.length - 1] & 0xff).isEqualTo(0xD9);
	}

	@Test
	void pngLosesItsTextChunks() throws Exception {
		byte[] clean = ImageCleaner.clean("image/png", MediaFixtures.pngWithText());

		assertThat(contains(clean, SECRET)).isFalse();
		assertThat(contains(clean, "tEXt")).isFalse();
		assertThat(ImageIO.read(new ByteArrayInputStream(clean)).getWidth()).isEqualTo(64);
	}

	@Test
	void webpLosesExifAndXmpAndItsFlags() throws Exception {
		byte[] clean = ImageCleaner.clean("image/webp", MediaFixtures.webpWithExif());

		assertThat(contains(clean, SECRET)).isFalse();
		assertThat(contains(clean, "VP8L")).isTrue();
		assertThat(clean[20] & 0x0C).as("VP8X flags").isZero();
		int riffSize = (clean[4] & 0xff) | (clean[5] & 0xff) << 8 | (clean[6] & 0xff) << 16 | (clean[7] & 0xff) << 24;
		assertThat(riffSize).isEqualTo(clean.length - 8);
	}

	@Test
	void brokenImagesAreRefused() throws Exception {
		byte[] truncated = java.util.Arrays.copyOf(MediaFixtures.pngWithText(), 40);
		assertThatThrownBy(() -> ImageCleaner.clean("image/png", truncated))
				.isInstanceOf(ImageCleaner.InvalidImage.class);
		assertThatThrownBy(() -> ImageCleaner.clean("image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00 }))
				.isInstanceOf(ImageCleaner.InvalidImage.class);
	}

	@Test
	void videoMetadataBoxesAreBlankedInPlaceAndTheDurationRead() throws Exception {
		byte[] dirty = MediaFixtures.mp4(12_345);
		assertThat(VideoCleaner.detect(dirty)).isEqualTo("video/mp4");
		Path file = Files.write(dir.resolve("v.mp4"), dirty);

		VideoCleaner.Result result = VideoCleaner.clean(file, "video/mp4");

		byte[] clean = Files.readAllBytes(file);
		assertThat(result.durationMs()).isEqualTo(12_345);
		assertThat(clean).hasSameSizeAs(dirty);
		assertThat(contains(clean, SECRET)).isFalse();
		assertThat(contains(clean, "udta")).isFalse();
		assertThat(contains(clean, "meta")).isFalse();
		assertThat(contains(clean, "free")).isTrue();
		assertThat(contains(clean, "ZZZZ")).as("creation time zeroed").isFalse();
	}

	@Test
	void aVideoWithoutMovieHeaderIsRefused() throws Exception {
		byte[] noMoov = MediaFixtures.concat(MediaFixtures.box("ftyp", "isom\0\0\0\0".getBytes()),
				MediaFixtures.box("mdat", new byte[16]));
		Path file = Files.write(dir.resolve("broken.mp4"), noMoov);

		assertThatThrownBy(() -> VideoCleaner.clean(file, "video/mp4")).isInstanceOf(VideoCleaner.InvalidVideo.class);
		assertThat(VideoCleaner.detect("not a video at all".getBytes())).isNull();
	}

	@Test
	void pdfLosesItsAuthorAndScripts() throws Exception {
		Path in = Files.write(dir.resolve("in.pdf"), MediaFixtures.pdf(false));
		Path out = dir.resolve("out.pdf");

		PdfCleaner.clean(in, out);

		byte[] clean = Files.readAllBytes(out);
		assertThat(contains(clean, SECRET)).isFalse();
		try (PDDocument doc = Loader.loadPDF(clean)) {
			assertThat(doc.getNumberOfPages()).isEqualTo(1);
			assertThat(doc.getDocumentInformation().getAuthor()).isNull();
			assertThat(doc.getDocumentCatalog().getOpenAction()).isNull();
		}
	}

	@Test
	void encryptedPdfsAreRefused() throws Exception {
		Path in = Files.write(dir.resolve("locked.pdf"), MediaFixtures.pdf(true));

		assertThatThrownBy(() -> PdfCleaner.clean(in, dir.resolve("out.pdf"))).isInstanceOf(PdfCleaner.InvalidPdf.class);
	}
}
