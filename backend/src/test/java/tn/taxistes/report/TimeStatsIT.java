package tn.taxistes.report;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import tn.taxistes.support.IntegrationTest;
import tn.taxistes.support.TestcontainersConfiguration;

@IntegrationTest
@Import(TestcontainersConfiguration.class)
class TimeStatsIT {

	private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	/** A délégation no other test reports in, so the counts are this test's own. */
	private String emptyDelegation() {
		return jdbc.sql("""
				SELECT a.code FROM admin_area a
				WHERE a.level = 'DELEGATION' AND a.code LIKE 'TN-83-%'
				  AND NOT EXISTS (SELECT 1 FROM report r WHERE r.delegation_id = a.id)
				ORDER BY a.code LIMIT 1
				""").query(String.class).single();
	}

	private void report(String type, String delegation, LocalDate day, LocalTime time) throws Exception {
		String occurredAt = day.atTime(time).atZone(TUNIS).toInstant().toString();
		// praise needs an identified taxi: one of its own, so no other test's taxi gets it
		String taxi = type.equals("GOOD_DRIVING") ? "\"plate\":\"831 TU 8301\"," : "";
		mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON)
						.content("{" + taxi + "\"incidentType\":\"" + type + "\",\"occurredAt\":\"" + occurredAt
								+ "\",\"location\":{\"mode\":\"AREA\",\"areaCode\":\"" + delegation + "\"}}"))
				.andExpect(status().isCreated());
	}

	@Test
	void countsProblemsByWeekdayAndSlotInTunisTimeAndWithholdsSmallCounts() throws Exception {
		String delegation = emptyDelegation();
		LocalDate monday = LocalDate.now(TUNIS).minusWeeks(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		for (int i = 0; i < 5; i++) {
			report("REFUSED_TO_STOP", delegation, monday, LocalTime.of(8, 10 + i)); // Monday, slot 06–09
		}
		report("METER_OFF_OVERCHARGE", delegation, monday.plusDays(1), LocalTime.of(23, 30)); // Tuesday, slot 21–24
		report("METER_OFF_OVERCHARGE", delegation, monday.minusWeeks(60), LocalTime.of(8, 0)); // over 12 months ago
		report("GOOD_DRIVING", delegation, monday, LocalTime.of(8, 0)); // praise is not a problem

		mvc.perform(get("/api/v1/stats/times").param("area", delegation).header("Accept-Language", "fr"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.area.code").value(delegation))
				.andExpect(jsonPath("$.area.level").value("DELEGATION"))
				.andExpect(jsonPath("$.total").value(6))
				.andExpect(jsonPath("$.minCount").value(5))
				.andExpect(jsonPath("$.slotStarts", hasSize(8)))
				.andExpect(jsonPath("$.slotStarts[2]").value(6))
				.andExpect(jsonPath("$.cells", hasSize(56)))
				// Monday (1), slot 2 (06:00–09:00): five reports, shown
				.andExpect(jsonPath("$.cells[2].weekday").value(1))
				.andExpect(jsonPath("$.cells[2].slot").value(2))
				.andExpect(jsonPath("$.cells[2].count").value(5))
				// Tuesday, slot 7: one report, withheld
				.andExpect(jsonPath("$.cells[15].weekday").value(2))
				.andExpect(jsonPath("$.cells[15].count").value(nullValue()))
				.andExpect(jsonPath("$.byWeekday[0].count").value(5))
				.andExpect(jsonPath("$.byWeekday[1].count").value(nullValue()))
				.andExpect(jsonPath("$.bySlot[2].count").value(5))
				.andExpect(jsonPath("$.topTypes", hasSize(1)))
				.andExpect(jsonPath("$.topTypes[0].code").value("REFUSED_TO_STOP"));

		// the governorate includes its délégations
		String governorate = delegation.substring(0, 5);
		mvc.perform(get("/api/v1/stats/times").param("area", governorate))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.area.level").value("GOVERNORATE"));
		// and the whole country needs no area
		mvc.perform(get("/api/v1/stats/times"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.area").value(nullValue()))
				.andExpect(jsonPath("$.cells", hasSize(56)));
	}

	@Test
	void refusesUnknownAreasAndLevelsFinerThanTheMunicipality() throws Exception {
		mvc.perform(get("/api/v1/stats/times").param("area", "TN-99"))
				.andExpect(status().isNotFound());
		String neighbourhood = jdbc.sql("SELECT code FROM admin_area WHERE level = 'NEIGHBOURHOOD' ORDER BY code LIMIT 1")
				.query(String.class).optional().orElse(null);
		if (neighbourhood != null) {
			mvc.perform(get("/api/v1/stats/times").param("area", neighbourhood))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("stats.area.level"));
		}
	}
}
