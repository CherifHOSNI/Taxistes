package tn.taxistes.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Point;

import tn.taxistes.common.ApiException;

class GeoUtilsTest {

	@Test
	void coarseningSnapsToThreeDecimals() {
		Point exact = GeoUtils.point(10.18149, 36.80651);
		Point coarse = GeoUtils.coarsen(exact);
		assertThat(coarse.getX()).isEqualTo(10.181);
		assertThat(coarse.getY()).isEqualTo(36.807);
		assertThat(coarse.getSRID()).isEqualTo(4326);
	}

	@Test
	void snapIsIdempotent() {
		double once = GeoUtils.snap(9.123456);
		assertThat(GeoUtils.snap(once)).isEqualTo(once);
	}

	@Test
	void bboxParsesAndValidates() {
		BoundingBox box = BoundingBox.parse("10.0, 36.7, 10.4, 36.95");
		assertThat(box).isEqualTo(new BoundingBox(10.0, 36.7, 10.4, 36.95));

		assertThatThrownBy(() -> BoundingBox.parse("10.4,36.7,10.0,36.95")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> BoundingBox.parse("1,2,3")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> BoundingBox.parse("a,b,c,d")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> BoundingBox.parse("NaN,NaN,NaN,NaN")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> BoundingBox.parse("10.0,NaN,10.4,36.95")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> BoundingBox.parse("-Infinity,36.7,Infinity,36.95")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> BoundingBox.parse(null)).isInstanceOf(ApiException.class);
	}
}
