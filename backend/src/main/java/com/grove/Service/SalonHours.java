package com.grove.Service;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.grove.Domain.HomeContent.DayHours;

/**
 * When the salon closes each day, from the hours the owner sets on the home
 * page. The daily sales pull runs 30 minutes after closing, and that also
 * decides when a week counts as over for Numbers and Payroll. Kept in memory
 * because those are quick static checks; {@link SiteContentService} fills it at
 * startup and again whenever the owner saves new hours.
 */
public final class SalonHours {

	/** Until the stored hours load: the hours the site started with (salon.ts). */
	static final Map<DayOfWeek, LocalTime> STARTING = Map.of(
		DayOfWeek.SUNDAY, LocalTime.of(16, 0),
		DayOfWeek.MONDAY, LocalTime.of(20, 0),
		DayOfWeek.TUESDAY, LocalTime.of(20, 0),
		DayOfWeek.WEDNESDAY, LocalTime.of(20, 0),
		DayOfWeek.THURSDAY, LocalTime.of(20, 0),
		DayOfWeek.FRIDAY, LocalTime.of(18, 0),
		DayOfWeek.SATURDAY, LocalTime.of(17, 0));

	/** A day the salon is closed still gets its sales check (which finds nothing) at this time. */
	static final LocalTime CLOSED_DAY = LocalTime.of(17, 0);

	private static volatile Map<DayOfWeek, LocalTime> closing = STARTING;

	private SalonHours() {}

	/** That day's closing time; for a day the salon is closed, {@link #CLOSED_DAY}. */
	public static LocalTime closing(DayOfWeek day) {
		return closing.getOrDefault(day, CLOSED_DAY);
	}

	/** Whether the salon is normally open that day of the week. */
	public static boolean opens(DayOfWeek day) {
		return closing.containsKey(day);
	}

	/** From the home page's seven days, Sunday first; null = closed. */
	static void set(List<DayHours> hours) {
		Map<DayOfWeek, LocalTime> m = new EnumMap<>(DayOfWeek.class);
		for (int i = 0; i < hours.size(); i++) {
			DayHours h = hours.get(i);
			if (h != null) m.put(i == 0 ? DayOfWeek.SUNDAY : DayOfWeek.of(i), LocalTime.parse(h.close()));
		}
		closing = Map.copyOf(m);
	}
}
