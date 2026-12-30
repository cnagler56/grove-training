package com.grove.Domain;

/** What the team guesses about the year. The first six come from Salon Ultimate; the owner picks the answer to the others. */
public enum GuessQuestion {
	PPG("Highest product per guest (PPG)", true),
	TREATMENTS("Most treatments", true),
	SALES("Most sales", true),
	AVERAGE_TICKET("Highest average ticket", true),
	WAXES("Most waxes", true),
	HOURS("Most hours", true),
	LATE("Always late", false),
	EARLIEST("Earliest to arrive", false);

	private final String label;
	private final boolean counted;

	GuessQuestion(String label, boolean counted) {
		this.label = label;
		this.counted = counted;
	}

	public String label() { return label; }

	/** True when the answer comes from saved numbers. */
	public boolean counted() { return counted; }
}
