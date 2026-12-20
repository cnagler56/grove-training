package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Dtos.PayPeriod;
import com.grove.Domain.PayrollCost;
import com.grove.Repository.PayrollCostRepository;
import com.grove.Repository.WeeklyStatRepository;

/**
 * What each payroll cost the salon as a share of the sales made in the two weeks it paid for.
 * Cost is everything the payroll took (ADP's "Cash required") without clients' tips.
 */
@Service
public class PayrollCostService {

	/** Periods offered on the form: two years of checks. */
	static final int PERIODS = 52;
	private static final BigDecimal MOST = new BigDecimal("1000000");

	private final PayrollCostRepository costs;
	private final SalesHistoryService sales;
	private final WeeklyStatRepository stats;
	private final ZoneId zone;

	public PayrollCostService(PayrollCostRepository costs, SalesHistoryService sales, WeeklyStatRepository stats,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.costs = costs;
		this.sales = sales;
		this.stats = stats;
		this.zone = ZoneId.of(zone);
	}

	public record CostInput(LocalDate checkDate, BigDecimal total, BigDecimal tips) {}

	/** A pay period to pick. tips is the team's total from Salon Ultimate, null until both weeks are pulled. */
	public record CostPeriod(LocalDate checkDate, LocalDate workStart, LocalDate workEnd, BigDecimal tips) {}

	/** One payroll. sales and percent are null until Salon Ultimate's sales for both weeks are in. */
	public record CostRow(PayPeriod period, BigDecimal total, BigDecimal tips, BigDecimal cost, BigDecimal sales,
		BigDecimal percent) {}

	/** Newest first, up to a year. averagePercent is all the cost over all the sales, for payrolls with sales. */
	public record CostView(List<CostRow> rows, BigDecimal averagePercent, int averagedOver, List<CostPeriod> periods) {}

	public CostView view() {
		LocalDate today = LocalDate.now(zone);
		List<CostRow> rows = costs.findTop26ByOrderByCheckDateDesc().stream().map(this::row).toList();
		List<CostRow> counted = rows.stream().filter(r -> r.percent() != null).toList();
		BigDecimal cost = counted.stream().map(CostRow::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal sold = counted.stream().map(CostRow::sales).reduce(BigDecimal.ZERO, BigDecimal::add);
		Map<LocalDate, BigDecimal> tips = new HashMap<>();
		stats.tipsByWeek().forEach(w -> { if (w.getTips() != null) tips.put(w.getWeekStart(), w.getTips()); });
		List<CostPeriod> periods = new ArrayList<>();
		LocalDate check = PayrollService.defaultCheckDate(today);
		for (int i = 0; i < PERIODS; i++) {
			PayPeriod p = PayrollService.period(check.minusDays((long) i * VacationPayService.DAYS_BETWEEN_CHECKS));
			BigDecimal week1 = tips.get(p.workStart()), week2 = tips.get(p.workStart().plusWeeks(1));
			periods.add(new CostPeriod(p.checkDate(), p.workStart(), p.workEnd(), week1 == null || week2 == null ? null : week1.add(week2)));
		}
		return new CostView(rows, percent(cost, sold), counted.size(), periods);
	}

	/** Saves a payroll's totals, replacing any already saved for that check. */
	public CostView save(CostInput in) {
		if (in == null || in.checkDate() == null || !PayrollService.isCheckDate(in.checkDate())) throw bad("Pick a pay period");
		if (in.checkDate().isAfter(PayrollService.defaultCheckDate(LocalDate.now(zone)))) throw bad("That pay period isn't over yet");
		BigDecimal total = amount(in.total(), "payroll total");
		BigDecimal tips = amount(in.tips(), "tips");
		if (total.signum() == 0) throw bad("Enter the payroll total");
		if (tips.compareTo(total) > 0) throw bad("Tips can't be more than the payroll total");
		PayrollCost c = costs.findById(in.checkDate()).orElseGet(PayrollCost::new);
		c.setCheckDate(in.checkDate());
		c.setTotal(total);
		c.setTips(tips);
		c.setUpdatedAt(LocalDateTime.now(zone));
		costs.save(c);
		return view();
	}

	public CostView remove(LocalDate checkDate) {
		if (!costs.existsById(checkDate)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payroll not found");
		costs.deleteById(checkDate);
		return view();
	}

	private CostRow row(PayrollCost c) {
		PayPeriod p = PayrollService.period(c.getCheckDate());
		BigDecimal cost = c.getTotal().subtract(c.getTips());
		BigDecimal sold = sales.salesBetween(p.workStart(), p.workEnd()).orElse(null);
		return new CostRow(p, c.getTotal(), c.getTips(), cost, sold, percent(cost, sold));
	}

	private static BigDecimal percent(BigDecimal cost, BigDecimal sold) {
		if (sold == null || sold.signum() <= 0) return null;
		return cost.multiply(BigDecimal.valueOf(100)).divide(sold, 1, RoundingMode.HALF_UP);
	}

	private static BigDecimal amount(BigDecimal n, String what) {
		if (n == null) throw bad("Enter the " + what);
		if (n.signum() < 0 || n.compareTo(MOST) >= 0) throw bad("Check the " + what);
		return n.setScale(2, RoundingMode.HALF_UP);
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
