package com.grove.Domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * What the public home page shows, as the owner edits it there. Stored as one
 * JSON document in site_content. Text left blank is hidden on the page.
 */
public record HomeContent(
	/** A bar across the top of the page, e.g. "Closed Thanksgiving Day". */
	String announcement,
	String tagline,
	String intro,
	String phone,
	/** One line per entry. */
	List<String> address,
	String bookingUrl,
	String instagram,
	String facebook,
	/** Seven days, Sunday first; null = closed that day. Also used by the schedule and the daily sales pull. */
	List<DayHours> hours,
	/** The line under "Services & prices". */
	String pricesIntro,
	List<PriceSection> priceList,
	/** "June 2025": shown as "Prices as of June 2025." */
	String pricesAsOf,
	/** Shown after "Prices as of ...". */
	String pricesFootnote,
	/** The line under "Come see us". */
	String visitText,
	/** The hiring banner; both blank hides it. */
	String careersTitle,
	String careersText) {

	/** 24-hour "HH:mm" times. */
	public record DayHours(String open, String close) {}

	public record PriceSection(String section, String note, List<PriceItem> items) {}

	public record PriceItem(String name, String detail, List<Price> prices) {}

	/** An optional label ("starting at", "stand alone") shown before the amount. */
	public record Price(String label, BigDecimal amount) {}
}
