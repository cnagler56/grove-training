package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.grove.Domain.DailySales;
import com.grove.Domain.DailyStat;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.DailySalesRepository;
import com.grove.Repository.DailyStatRepository;

/**
 * Each person's numbers by day, saved by the salon's pull after closing ({@link DailySalesService}).
 * They make up the week so far; once a week is over, its own report ({@link StatsService}) is what counts.
 */
@Service
public class DailyStatsService {

	/**
	 * The days of an unfinished week that are in, added up. {@code through}: the latest day that's in.
	 * {@code missing}: earlier days that aren't, so the totals leave them out.
	 */
	public record WeekSoFar(LocalDate weekStart, LocalDate through, List<LocalDate> missing, WeeklyStat totals) {}

	/**
	 * Any run of days, each person added up. {@code through}: the latest day that's in, null when none are.
	 * {@code complete}: every day is in.
	 */
	public record Span(LocalDate through, boolean complete, Function<String, WeeklyStat> totals) {}

	private final DailyStatRepository stats;
	private final DailySalesRepository days;

	public DailyStatsService(DailyStatRepository stats, DailySalesRepository days) {
		this.stats = stats;
		this.days = days;
	}

	/** Replace one day. {@code counts} and {@code types} are null when that report couldn't be read. */
	@Transactional
	public void save(LocalDate date, List<SalonUltimateReport.Row> rows, Map<String, SalonUltimateReport.Counts> counts,
			Map<String, SalonUltimateReport.ServiceTypes> types) {
		stats.deleteDay(date);
		stats.saveAll(rows.stream().map(r -> {
			String key = r.name().toLowerCase();
			DailyStat s = new DailyStat(date, r.name());
			s.setFloorHours(r.floorHours());
			s.setServiceSales(r.serviceSales());
			s.setNetServiceSales(r.netServiceSales());
			s.setRetailSales(r.retailSales());
			// When the report came back, someone it doesn't list had none.
			if (counts != null) s.setClients(counts.containsKey(key) ? counts.get(key).clients() : 0);
			if (types != null) {
				var t = types.getOrDefault(key, SalonUltimateReport.ServiceTypes.NONE);
				s.setColors(t.colors());
				s.setTreatments(t.treatments());
				s.setWaxes(t.waxes());
			}
			return s;
		}).toList());
	}

	public boolean has(LocalDate date) {
		return stats.existsByDate(date);
	}

	/** The week {@code today} is in, for one Salon Ultimate name; null when none of its days are in yet. */
	public WeekSoFar weekSoFar(String suName, LocalDate today) {
		LocalDate start = GoalsService.weekStart(today);
		List<DailyStat> all = stats.findByDateBetween(start, today);
		Set<LocalDate> in = all.stream().map(DailyStat::getDate).collect(Collectors.toSet());
		LocalDate through = in.stream().max(LocalDate::compareTo).orElse(null);
		if (through == null) return null;
		// A day no one worked has nothing to add, so it isn't missing.
		days.findByDateBetweenOrderByDateAsc(start, through).stream()
			.filter(d -> d.getStatus() == DailySales.Status.OK && !d.wasOpen()).forEach(d -> in.add(d.getDate()));
		List<LocalDate> missing = new ArrayList<>();
		for (LocalDate d = start; d.isBefore(through); d = d.plusDays(1)) if (!in.contains(d)) missing.add(d);

		return new WeekSoFar(start, through, missing, totals(all, suName, start));
	}

	/** Everyone's numbers from {@code from} to {@code to}; {@code totals} takes a Salon Ultimate name. */
	public Span span(LocalDate from, LocalDate to) {
		List<DailyStat> all = stats.findByDateBetween(from, to);
		Set<LocalDate> in = all.stream().map(DailyStat::getDate).collect(Collectors.toSet());
		LocalDate through = in.stream().max(LocalDate::compareTo).orElse(null);
		days.findByDateBetweenOrderByDateAsc(from, to).stream()
			.filter(d -> d.getStatus() == DailySales.Status.OK && !d.wasOpen()).forEach(d -> in.add(d.getDate()));
		return new Span(through, from.datesUntil(to.plusDays(1)).allMatch(in::contains), name -> totals(all, name, from));
	}

	private static WeeklyStat totals(List<DailyStat> all, String suName, LocalDate start) {
		List<DailyStat> mine = all.stream().filter(s -> s.getSuName().equalsIgnoreCase(suName)).toList();
		WeeklyStat t = new WeeklyStat();
		t.setWeekStart(start);
		t.setSuName(suName);
		t.setFloorHours(sum(mine, DailyStat::getFloorHours));
		t.setServiceSales(sum(mine, DailyStat::getServiceSales));
		t.setNetServiceSales(sum(mine, DailyStat::getNetServiceSales));
		t.setRetailSales(sum(mine, DailyStat::getRetailSales));
		t.setClients(count(mine, DailyStat::getClients));
		t.setColors(count(mine, DailyStat::getColors));
		t.setTreatments(count(mine, DailyStat::getTreatments));
		t.setWaxes(count(mine, DailyStat::getWaxes));
		if (t.getClients() != null && t.getClients() > 0 && t.getRetailSales() != null) {
			t.setProductPerGuest(t.getRetailSales().divide(BigDecimal.valueOf(t.getClients()), 2, RoundingMode.HALF_UP));
		}
		return t;
	}

	/** Null if any day lacks it: a total with a hole in it would look like falling behind. */
	private static BigDecimal sum(List<DailyStat> list, Function<DailyStat, BigDecimal> value) {
		BigDecimal total = BigDecimal.ZERO;
		for (DailyStat s : list) {
			BigDecimal n = value.apply(s);
			if (n == null) return null;
			total = total.add(n);
		}
		return total;
	}

	private static Integer count(List<DailyStat> list, Function<DailyStat, Integer> value) {
		int total = 0;
		for (DailyStat s : list) {
			Integer n = value.apply(s);
			if (n == null) return null;
			total += n;
		}
		return total;
	}
}
