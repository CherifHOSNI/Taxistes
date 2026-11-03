package tn.taxistes.report;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.taxistes.common.ApiException;
import tn.taxistes.common.SupportedLocales;
import tn.taxistes.geo.AdminArea;
import tn.taxistes.geo.AdminAreaLevel;
import tn.taxistes.geo.AdminAreaRepository;
import tn.taxistes.geo.AreaDto;
import tn.taxistes.report.ReportDtos.SlotCount;
import tn.taxistes.report.ReportDtos.TimeCell;
import tn.taxistes.report.ReportDtos.TimeStats;
import tn.taxistes.report.ReportDtos.TypeCount;
import tn.taxistes.report.ReportDtos.WeekdayCount;

/**
 * When problems happen in a zone: problems of the last 12 months by weekday and 3-hour slot, in Tunis time. Zones go
 * down to the municipality, never to a taxi. A count under {@link #MIN_COUNT} is withheld: too few reports to mean
 * anything (each report is already on the map, so this is about not over-reading noise, not about secrecy).
 */
@Service
class TimeStatsService {

	static final int MIN_COUNT = 5;
	static final int MONTHS = 12;
	static final int SLOTS = 8;
	static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
	private static final Set<AdminAreaLevel> LEVELS =
			Set.of(AdminAreaLevel.GOVERNORATE, AdminAreaLevel.DELEGATION, AdminAreaLevel.MUNICIPALITY);

	private final ReportQueryRepository queries;
	private final AdminAreaRepository areas;

	TimeStatsService(ReportQueryRepository queries, AdminAreaRepository areas) {
		this.queries = queries;
		this.areas = areas;
	}

	@Transactional(readOnly = true)
	TimeStats timeStats(String areaCode, Locale locale) {
		AdminArea area = null;
		String column = null;
		if (areaCode != null && !areaCode.isBlank()) {
			area = areas.findByCode(areaCode.strip()).orElseThrow(() -> ApiException.notFound("area.notFound", areaCode));
			if (!LEVELS.contains(area.getLevel())) {
				throw ApiException.badRequest("stats.area.level");
			}
			column = switch (area.getLevel()) {
				case GOVERNORATE -> "governorate_id";
				case DELEGATION -> "delegation_id";
				default -> "municipality_id";
			};
		}
		UUID areaId = area == null ? null : area.getId();
		LocalDate to = LocalDate.now(TUNIS);
		LocalDate from = to.minusMonths(MONTHS);
		var since = from.atStartOfDay(TUNIS).toInstant();

		Map<Integer, Long> grid = new HashMap<>();
		long[] weekdays = new long[8];
		long[] slots = new long[SLOTS];
		long total = 0;
		for (var c : queries.countByWeekdayAndSlot(column, areaId, since)) {
			grid.put(c.weekday() * SLOTS + c.slot(), c.count());
			weekdays[c.weekday()] += c.count();
			slots[c.slot()] += c.count();
			total += c.count();
		}
		List<TimeCell> cells = new ArrayList<>();
		for (int day = 1; day <= 7; day++) {
			for (int slot = 0; slot < SLOTS; slot++) {
				cells.add(new TimeCell(day, slot, shown(grid.getOrDefault(day * SLOTS + slot, 0L))));
			}
		}
		List<WeekdayCount> byWeekday = IntStream.rangeClosed(1, 7)
				.mapToObj(day -> new WeekdayCount(day, shown(weekdays[day]))).toList();
		List<SlotCount> bySlot = IntStream.range(0, SLOTS).mapToObj(slot -> new SlotCount(slot, shown(slots[slot]))).toList();
		List<TypeCount> topTypes = queries.topTypes(column, areaId, since, MIN_COUNT, 3).stream()
				.map(t -> new TypeCount(t.code(), t.count())).toList();

		return new TimeStats(AreaDto.of(area, SupportedLocales.contentLocale(locale)), from, to, total, MIN_COUNT,
				IntStream.range(0, SLOTS).map(slot -> slot * 3).boxed().toList(), cells, byWeekday, bySlot, topTypes);
	}

	private static Long shown(long count) {
		return count >= MIN_COUNT ? count : null;
	}
}
