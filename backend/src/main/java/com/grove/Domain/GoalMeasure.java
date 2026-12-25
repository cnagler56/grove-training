package com.grove.Domain;

import java.math.BigDecimal;
import java.util.function.Function;

/**
 * The weekly numbers a meeting goal can be set on: the same ones shown in the meeting, and
 * nothing about pay or tips.
 */
public enum GoalMeasure {
	SERVICE_SALES("Service sales", Unit.MONEY, false, false),
	PPH("PPH", Unit.CENTS, true, false),
	CLIENTS("Clients", Unit.NUMBER, false, false),
	RETAIL("Retail", Unit.MONEY, false, false),
	RETAIL_PER_GUEST("Retail per guest", Unit.CENTS, true, false),
	COLORS("Colors", Unit.NUMBER, false, true),
	TREATMENTS("Treatments", Unit.NUMBER, false, true),
	WAXES("Waxes", Unit.NUMBER, false, true);

	public enum Unit { MONEY, CENTS, NUMBER }

	private final String label;
	private final Unit unit;
	private final boolean rate;
	private final boolean service;

	GoalMeasure(String label, Unit unit, boolean rate, boolean service) {
		this.label = label;
		this.unit = unit;
		this.rate = rate;
		this.service = service;
	}

	public String label() { return label; }
	public Unit unit() { return unit; }

	/** An average (PPH) that moves both ways, rather than a total that adds up over the week. */
	public boolean isRate() { return rate; }

	/** Receptionists don't count toward colors, treatments, and waxes anywhere on the site. */
	public boolean appliesTo(Role role) { return !service || role != Role.RECEPTIONIST; }

	/** How to read it off a week; {@code pph} is payroll's own formula. Null when that week doesn't have it. */
	public BigDecimal of(WeeklyStat s, Function<WeeklyStat, BigDecimal> pph) {
		return switch (this) {
			case SERVICE_SALES -> s.getServiceSales() == null && s.getCreditedSales() == null ? null : s.serviceSalesWithCredit();
			case PPH -> s.getFloorHours() != null && s.getFloorHours().signum() > 0 ? pph.apply(s) : null;
			case CLIENTS -> number(s.getClients());
			case RETAIL -> s.getRetailSales();
			case RETAIL_PER_GUEST -> s.getProductPerGuest();
			case COLORS -> number(s.getColors());
			case TREATMENTS -> number(s.getTreatments());
			case WAXES -> number(s.getWaxes());
		};
	}

	private static BigDecimal number(Integer n) {
		return n == null ? null : BigDecimal.valueOf(n);
	}
}
