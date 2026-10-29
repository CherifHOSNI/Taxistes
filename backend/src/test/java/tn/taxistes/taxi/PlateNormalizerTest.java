package tn.taxistes.taxi;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PlateNormalizerTest {

	@ParameterizedTest
	@CsvSource({
			"'123 TU 4567',   123TU4567",
			"'123 تونس 4567', 123TU4567",
			"'١٢٣ تونس ٤٥٦٧', 123TU4567",
			"'۱۲۳ TU ۴۵۶۷',   123TU4567",
			"'123tu4567',     123TU4567",
			"' 12-TU-345 ',   12TU345",
	})
	void platesCollapseToOneCanonicalForm(String raw, String expected) {
		assertThat(PlateNormalizer.normalizePlate(raw)).contains(expected);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   ", "??", "-" })
	void unusablePlatesAreDropped(String raw) {
		assertThat(PlateNormalizer.normalizePlate(raw)).isEmpty();
	}

	@ParameterizedTest
	@CsvSource({
			"42,      42",
			"'n° 42', 42",
			"٠٠٤٢,    42",
			"0042,    42",
			"0,       0",
	})
	void taxiNumbersKeepDigitsOnly(String raw, String expected) {
		assertThat(PlateNormalizer.normalizeNumber(raw)).contains(expected);
	}

	@Test
	void absurdlyLongNumbersAreDropped() {
		assertThat(PlateNormalizer.normalizeNumber("1234567")).isEqualTo(Optional.empty());
	}
}
