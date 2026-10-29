package tn.taxistes.geo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKTReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fills {@code admin_area.geom} for governorates on first start from the bundled
 * geoBoundaries extract (see {@code geo/tun-governorates.wkt.tsv}). Idempotent: skipped
 * once every governorate has a geometry.
 */
@Component
class AdminAreaGeometryLoader implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(AdminAreaGeometryLoader.class);
	private static final String RESOURCE = "geo/tun-governorates.wkt.tsv";

	private final AdminAreaRepository areas;
	private final TransactionTemplate tx;

	AdminAreaGeometryLoader(AdminAreaRepository areas, TransactionTemplate tx) {
		this.areas = areas;
		this.tx = tx;
	}

	@Override
	public void run(ApplicationArguments args) throws IOException {
		if (areas.countByLevelAndGeomIsNull(AdminAreaLevel.GOVERNORATE) == 0) {
			return;
		}
		int loaded = tx.execute(status -> load());
		log.info("Loaded {} governorate boundaries from {}", loaded, RESOURCE);
	}

	private int load() {
		WKTReader wkt = new WKTReader(GeoUtils.FACTORY);
		int count = 0;
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(
				new ClassPathResource(RESOURCE).getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				if (line.isBlank() || line.startsWith("#")) {
					continue;
				}
				String[] parts = line.split("\t", 3);
				AdminArea area = areas.findByCode(parts[0]).orElse(null);
				if (area == null) {
					log.warn("No admin_area row for {} ({}) — skipping", parts[0], parts[1]);
					continue;
				}
				area.setGeom(GeoUtils.toMultiPolygon(wkt.read(parts[2])));
				areas.save(area);
				count++;
			}
		}
		catch (IOException | ParseException e) {
			throw new IllegalStateException("Cannot load " + RESOURCE, e);
		}
		return count;
	}
}
