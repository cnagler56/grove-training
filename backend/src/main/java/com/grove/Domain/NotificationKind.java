package com.grove.Domain;

/**
 * The kinds of notifications the site sends. Each person can turn any of them off
 * for themselves on My account. Who turned a kind off is kept in app_settings under
 * {@link #settingKey()} as a list of user ids ("3,7").
 */
public enum NotificationKind {
	TIME_OFF_REQUESTS("Time off requests",
		"Someone asks for time off, it's approved or sent back, or approved time off is cancelled."),
	PTO_REQUESTS("Paid time off requests",
		"Someone asks for paid time off, or cancels paid time off that was approved."),
	MY_REQUESTS("Answers to your requests",
		"Your time off or paid time off is approved or sent back, or your paid time off is entered into payroll."),
	SCHEDULE("Schedule",
		"A new week is posted, or a draft needs your review, is ready to post, or is sent back to you."),
	TODOS_PAST_DUE("Your to-dos past due",
		"A to-do on your list wasn't done by its due date. Sent at 9am the next day."),
	ASSIGNED_TODOS_NOT_DONE("To-dos you assigned that aren't done",
		"Someone didn't finish a to-do you gave them by its due date. Sent at 9am the next day."),
	PAYROLL_NOTES("Payroll notes",
		"A payroll note is added or changed, or one you wrote is acknowledged or entered into payroll."),
	VIDEOS("Training videos",
		"A video is assigned to you."),
	CONTESTS("Contests",
		"Your place in a contest changes, a team takes the lead, or a contest ends."),
	CHALLENGES("Challenges",
		"Someone challenges you or answers yours, you and someone else trade places, or a challenge ends."),
	TEAM_BOARD("Team board",
		"Someone posts on the team board, or comments on your post."),
	MEETINGS("Employee meetings",
		"Your meeting starts, or notes are added from it. For managers: someone is assigned to you, or a meeting is due."),
	GOAL_REMINDERS("Goal reminders",
		"Today's targets from the goals set in your meetings, at 8am on days you work."),
	EMPLOYEE_INFO("Employee information",
		"You're asked to fill out your information or sign your hiring terms. For owners: someone finishes or changes theirs."),
	OPEN_TIMECARDS("Open timecards",
		"Someone is still clocked in 30 minutes after closing."),
	DAILY_SALES("Daily sales summary",
		"That day's sales, 30 minutes after closing."),
	HEAT_REMINDERS("Adjust the thermostat",
		"A reminder at 8am on days the salon is closed."),
	JOB_APPLICATIONS("Job applications",
		"Someone applies for a job on the website.");

	private final String label;
	private final String description;

	NotificationKind(String label, String description) {
		this.label = label;
		this.description = description;
	}

	public String label() { return label; }
	public String description() { return description; }

	/**
	 * Where the people who turned this off are kept. The daily sales summary keeps the
	 * key it had before these choices existed, so earlier choices on Settings still count.
	 */
	public String settingKey() {
		return this == DAILY_SALES ? "dailySales.summaryOff" : "notify.off." + name();
	}
}
