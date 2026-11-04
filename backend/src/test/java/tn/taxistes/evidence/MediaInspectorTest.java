package tn.taxistes.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tn.taxistes.evidence.EvidenceDtos.EvidenceMetadata;

class MediaInspectorTest {

	@TempDir
	Path dir;

	@Test
	void aPhotoKeepsItsDatePositionAndDevice() throws Exception {
		byte[] jpeg = MediaFixtures.jpegWithExif();
		assertThat(MediaInspector.detectPhoto(jpeg)).isEqualTo("image/jpeg");
		Path file = Files.write(dir.resolve("p.jpg"), jpeg);

		EvidenceMetadata m = MediaInspector.photo(file, "image/jpeg").metadata();

		assertThat(m.latitude()).isCloseTo(36.8065, within(1e-4));
		assertThat(m.longitude()).isCloseTo(10.1815, within(1e-4));
		assertThat(m.device()).isEqualTo("Samsung Galaxy S25");
		assertThat(m.takenAt()).startsWith("2026:11:03 10:41:07");
		assertThat(m.tags()).anySatisfy(t -> assertThat(t.directory()).isEqualTo("GPS"));
		assertThat(Files.readAllBytes(file)).as("never modified").isEqualTo(jpeg);
	}

	@Test
	void heicPhotosAreRecognised() {
		assertThat(MediaInspector.detectPhoto(MediaFixtures.heicHead())).isEqualTo("image/heic");
		assertThat(MediaInspector.detectVideo(MediaFixtures.heicHead())).isNull();
	}

	@Test
	void aVideoKeepsItsBytesAndGivesItsDuration() throws Exception {
		byte[] mp4 = MediaFixtures.mp4(12_345);
		Path file = Files.write(dir.resolve("v.mp4"), mp4);

		MediaInspector.Inspection inspection = MediaInspector.video(file, "video/mp4");

		assertThat(inspection.durationMs()).isEqualTo(12_345);
		assertThat(Files.readAllBytes(file)).isEqualTo(mp4);
		assertThat(inspection.metadata().latitude()).isCloseTo(36.8065, within(1e-4));
		assertThat(inspection.metadata().longitude()).isCloseTo(10.1815, within(1e-4));
	}

	@Test
	void aVideoWithoutMovieHeaderIsRefused() throws Exception {
		byte[] noMoov = MediaFixtures.concat(MediaFixtures.box("ftyp", "isom\0\0\0\0".getBytes()),
				MediaFixtures.box("mdat", new byte[16]));
		Path file = Files.write(dir.resolve("broken.mp4"), noMoov);

		assertThatThrownBy(() -> MediaInspector.video(file, "video/mp4")).isInstanceOf(MediaInspector.InvalidMedia.class);
		assertThat(MediaInspector.detectVideo("not a video at all".getBytes())).isNull();
	}

	@Test
	void aPdfKeepsItsAuthorAndAnEncryptedOneIsRefused() throws Exception {
		Path pdf = Files.write(dir.resolve("in.pdf"), MediaFixtures.pdf(false));
		EvidenceMetadata m = MediaInspector.pdf(pdf).metadata();
		assertThat(m.author()).isEqualTo(MediaFixtures.SECRET);
		assertThat(m.tags()).anySatisfy(t -> assertThat(t.name()).isEqualTo("Title"));

		Path locked = Files.write(dir.resolve("locked.pdf"), MediaFixtures.pdf(true));
		assertThatThrownBy(() -> MediaInspector.pdf(locked)).isInstanceOf(MediaInspector.InvalidMedia.class);
	}
}
