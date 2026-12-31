package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Dtos.PayPeriod;
import com.grove.Domain.Dtos.SalesCreditInput;
import com.grove.Domain.Dtos.SalesCreditView;
import com.grove.Domain.Dtos.SalesCredits;
import com.grove.Domain.Role;
import com.grove.Domain.SalesCredit;
import com.grove.Domain.User;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.SalesCreditRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.WeeklyStatRepository;

/**
 * Sales credits on the Payroll notes page: a service a stylist gets credit for that Salon
 * Ultimate didn't record (e.g. the owner's own haircut, not rung up). The amount is added to that
 * week's service sales for the stylist's PPH and pay rate, and their leaderboard sales. Each credit
 * is kept on its own; the week's total sits on the weekly numbers row ({@code credited_sales}),
 * updated here and set again whenever the week is re-pulled. Only owners can credit themselves.
 */
@Service
public class SalesCreditService {

	private static final BigDecimal MAX_AMOUNT = new BigDecimal("2000");
	private static final int MAX_NOTE = 200;
	private static final int MAX_DAYS_BACK = 365;

	private final SalesCreditRepository credits;
	private final WeeklyStatRepository stats;
	private final UserRepository users;
	private final ZoneId zone;

	public SalesCreditService(SalesCreditRepository credits, WeeklyStatRepository stats, UserRepository users,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.credits = credits;
		this.stats = stats;
		this.users = users;
		this.zone = ZoneId.of(zone);
	}

	/** The Saturday that starts the week a date falls in. */
	public static LocalDate weekOf(LocalDate date) {
		return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY));
	}

	/** Credits in a pay period's two weeks, and everyone the viewer can credit. */
	public SalesCredits forPeriod(User viewer, LocalDate checkDate) {
		if (checkDate == null || !PayrollService.isCheckDate(checkDate)) throw bad("Pick a pay period");
		PayPeriod p = PayrollService.period(checkDate);
		LocalDate week1 = p.workStart();
		LocalDate week2 = week1.plusWeeks(1);
		TreeSet<String> people = new TreeSet<>(Comparator.comparing(PayService::lastFirst, String.CASE_INSENSITIVE_ORDER));
		stats.findByWeekStart(week1).forEach(s -> people.add(s.getSuName()));
		stats.findByWeekStart(week2).forEach(s -> people.add(s.getSuName()));
		people.removeIf(n -> isOwnCredit(viewer, n));
		List<SalesCreditView> list = credits.findByWeekStartBetweenOrderByDateAscIdAsc(week1, week2).stream()
			.map(this::view).toList();
		return new SalesCredits(list, List.copyOf(people));
	}

	@Transactional
	public SalesCreditView add(User by, SalesCreditInput input) {
		if (input == null) throw bad("Fill in the credit");
		String name = input.suName() == null ? "" : input.suName().trim();
		if (name.isEmpty()) throw bad("Pick the stylist");
		String known = stats.names().stream().filter(n -> n.equalsIgnoreCase(name)).findFirst().orElse(null);
		if (known == null) throw bad("Salon Ultimate has no one named " + name);
		if (isOwnCredit(by, known)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can't give yourself a sales credit");
		LocalDate today = LocalDate.now(zone);
		LocalDate date = input.date();
		if (date == null) throw bad("Pick the day of the service");
		if (date.isAfter(today)) throw bad("The day can't be in the future");
		if (date.isBefore(today.minusDays(MAX_DAYS_BACK))) throw bad("That's more than a year ago");
		BigDecimal amount = input.amount();
		if (amount == null || amount.signum() <= 0) throw bad("Enter an amount more than $0");
		if (amount.compareTo(MAX_AMOUNT) > 0) throw bad("That amount is too large");
		if (amount.stripTrailingZeros().scale() > 2) throw bad("Amounts can have at most two decimal places (cents)");
		String note = input.note() == null || input.note().isBlank() ? null : input.note().trim();
		if (note != null && note.length() > MAX_NOTE) note = note.substring(0, MAX_NOTE);

		SalesCredit c = new SalesCredit();
		c.setSuName(known);
		c.setDate(date);
		c.setWeekStart(weekOf(date));
		c.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
		c.setNote(note);
		c.setCreatedBy(by.getUserId());
		c.setCreatedAt(LocalDateTime.now(zone));
		SalesCredit saved = credits.save(c);
		refresh(saved.getWeekStart(), saved.getSuName());
		return view(saved);
	}

	@Transactional
	public void delete(Long id) {
		SalesCredit c = credits.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Credit not found"));
		credits.delete(c);
		credits.flush();
		refresh(c.getWeekStart(), c.getSuName());
	}

	/** A credit raises pay, so nobody but an owner gives one to themselves, by linked name or by their own name. */
	private static boolean isOwnCredit(User by, String suName) {
		return by.getRoles() != Role.OWNER && (suName.equalsIgnoreCase(by.getSalonUltimateName()) || suName.equalsIgnoreCase(name(by)));
	}

	/** Put the week's credit total for this person on their weekly numbers row, if Salon Ultimate has one. */
	private void refresh(LocalDate week, String suName) {
		BigDecimal total = credits.findByWeekStart(week).stream()
			.filter(c -> c.getSuName().equalsIgnoreCase(suName))
			.map(SalesCredit::getAmount)
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		for (WeeklyStat s : stats.findByWeekStart(week)) {
			if (!s.getSuName().equalsIgnoreCase(suName)) continue;
			s.setCreditedSales(total.signum() > 0 ? total : null);
			stats.save(s);
		}
	}

	private SalesCreditView view(SalesCredit c) {
		boolean counted = stats.findByWeekStart(c.getWeekStart()).stream().anyMatch(s -> s.getSuName().equalsIgnoreCase(c.getSuName()));
		String by = c.getCreatedBy() == null ? null : users.findById(c.getCreatedBy()).map(SalesCreditService::name).orElse(null);
		return new SalesCreditView(c.getId(), c.getSuName(), PayService.lastFirst(c.getSuName()), c.getDate(), c.getWeekStart(),
			c.getAmount(), c.getNote(), by, c.getCreatedAt(), counted);
	}

	private static String name(User u) {
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
