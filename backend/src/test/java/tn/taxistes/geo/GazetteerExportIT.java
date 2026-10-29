package tn.taxistes.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.ObjectMapper;
import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

/**
 * Exports the gazetteer bundle and a parity fixture to {@code target/gazetteer/}: points placed by
 * {@link AreaLocator}, which the apps' own lookups must reproduce exactly (plan §9.8). Copy both to
 * {@code api/} after a gazetteer release; the Android build ships the bundle as an asset.
 */
@IntegrationTest
@Import(TestcontainersConfiguration.class)
class GazetteerExportIT {

	@Autowired
	MockMvc mvc;

	@Autowired
	AreaLocator locator;

	@Autowired
	AdminAreaRepository areas;

	@Autowired
	ObjectMapper json;

	@Test
	void exportsTheBundleAndAParityFixture() throws Exception {
		String bundle = mvc.perform(get("/api/v1/areas/bundle"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

		// a coarse grid over the whole country, plus rings around every quartier to exercise the 1.5 km rule
		Random random = new Random(20261029);
		List<double[]> points = new ArrayList<>();
		for (double lat = 30.25; lat < 37.55; lat += 0.2) {
			for (double lon = 7.55; lon < 11.6; lon += 0.2) {
				points.add(new double[] { lon + random.nextDouble() * 0.1, lat + random.nextDouble() * 0.1 });
			}
		}
		for (AdminArea q : areas.findByLevel(AdminAreaLevel.NEIGHBOURHOOD)) {
			for (double metres : new double[] { 200, 900, 1400, 1700 }) {
				double angle = random.nextDouble() * 2 * Math.PI;
				double dLat = metres * Math.sin(angle) / 111_195;
				double dLon = metres * Math.cos(angle) / (111_195 * Math.cos(Math.toRadians(q.getCentroid().getY())));
				points.add(new double[] { q.getCentroid().getX() + dLon, q.getCentroid().getY() + dLat });
			}
		}

		List<Map<String, Object>> cases = new ArrayList<>();
		for (double[] p : points) {
			double lon = Math.round(p[0] * 1e6) / 1e6;
			double lat = Math.round(p[1] * 1e6) / 1e6;
			Placement placement = locator.locate(GeoUtils.point(lon, lat));
			Map<String, Object> c = new LinkedHashMap<>();
			c.put("lon", lon);
			c.put("lat", lat);
			c.put("area", code(placement.area()));
			c.put("governorate", code(placement.governorate()));
			c.put("delegation", code(placement.delegation()));
			c.put("municipality", code(placement.municipality()));
			cases.add(c);
		}
		assertThat(cases).filteredOn(c -> c.get("area") != null).hasSizeGreaterThan(1000);
		assertThat(cases).filteredOn(c -> "NEIGHBOURHOOD".equals(levelOf((String) c.get("area")))).hasSizeGreaterThan(300);

		Path dir = Path.of("target", "gazetteer");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("gazetteer-bundle.json"), bundle, StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("area-lookup-fixture.json"), json.writerWithDefaultPrettyPrinter()
				.writeValueAsString(fixture(areas.gazetteerVersion(), cases)), StandardCharsets.UTF_8);
	}

	/** Fixed key order, so that a re-export of unchanged data gives an identical file. */
	private static Map<String, Object> fixture(String version, List<Map<String, Object>> cases) {
		Map<String, Object> fixture = new LinkedHashMap<>();
		fixture.put("version", version);
		fixture.put("cases", cases);
		return fixture;
	}

	private String levelOf(String code) {
		return code == null ? null : areas.findByCode(code).map(a -> a.getLevel().name()).orElse(null);
	}

	private static String code(AdminArea area) {
		return area == null ? null : area.getCode();
	}
}
