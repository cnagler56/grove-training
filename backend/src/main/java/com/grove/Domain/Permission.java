package com.grove.Domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Things the owner decides, per role, on the Settings page. Owners always have
 * every permission so they can't lock themselves out.
 */
public enum Permission {
	VIEW_SCHEDULE("See the Schedule tab",
		"View the posted salon schedule.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER, Role.LEAD, Role.STYLIST, Role.RECEPTIONIST)),
	EDIT_SCHEDULE("Build the schedule",
		"Fill in weeks, submit drafts, review drafts the others submit, and change the template.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	APPROVE_SCHEDULE("Post the schedule",
		"Post a week to staff once everyone has said it looks good, and change posted weeks.",
		EnumSet.of(Role.GENERAL_MANAGER)),
	APPROVE_TIME_OFF("Manage days on the calendar",
		"Black out days, mark the salon closed, and write notes on days. Time off requests always need both an owner and a general manager to approve them, and managers can see them.",
		EnumSet.of(Role.GENERAL_MANAGER)),
	CALL_INS("Track call ins",
		"Use the Call ins tab to log when an employee calls in, and see each person's call ins on their Employee info profile.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	CONVERSATIONS("Conversations",
		"Write down and read conversations with people ranked below them. No one ever sees one about themselves, or that there is one.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	POST_UPDATES("Post on the team board",
		"Write posts and share photos on the staff Home page. Everyone on staff can comment and like.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	PAYROLL_NOTES("Add payroll notes",
		"Use the Payroll notes tab to add comments for an employee on a pay period. They see only the notes they added. Only owners see everyone's, and can add deductions, additions, and bonuses.",
		EnumSet.of(Role.GENERAL_MANAGER)),
	SALES_CREDITS("Add sales credits",
		"Credit a stylist for a service that wasn't rung up in Salon Ultimate, which raises their PPH and pay rate for that week. They don't see anyone's pay.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	VIEW_PAYROLL("See the Payroll tab",
		"See everything for a pay period in one place: payroll notes plus paid time off hours.",
		EnumSet.noneOf(Role.class)),
	TIMECARD_ALERTS("Get open timecard alerts",
		"A notification 30 minutes after closing when someone is still clocked in.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	VIEW_GOALS("See monthly goals",
		"The Home page card with this month's goals, how much is done, and what each remaining day needs.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	VIEW_MARKETING("See marketing on the calendar",
		"See each ad on the calendar: where it ran, its offers, and how long it lasts.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	MANAGE_MARKETING("Add marketing to the calendar",
		"Add, change, and remove ads on the calendar. They can also see them.",
		EnumSet.noneOf(Role.class)),
	VIEW_LOYALTY("See loyalty and texting",
		"The Home check-in rate card and the Loyalty tab: check-ins by stylist, coupon results, and the text list.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	LOOK_UP_CLIENTS("Look up clients",
		"On the Loyalty tab, search clients by name or phone and see their kiosk visits and rewards. They also need to see loyalty and texting.",
		EnumSet.of(Role.GENERAL_MANAGER)),
	VIEW_MISSED("See missed appointments",
		"The Missed appointments page: clients who don't show up or cancel less than 4 hours before, with their names and visit history.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	VIEW_BEST_DAYS("See the Top 10 days",
		"The Top 10 days page: the salon's ten highest sales days and ten best Sundays, with the dollar amounts.",
		EnumSet.noneOf(Role.class)),
	VIEW_FAVORITES("See employees' favorite things",
		"Shirt size, favorites, and allergies, for people ranked below them.",
		EnumSet.of(Role.GENERAL_MANAGER, Role.MANAGER)),
	VIEW_PERSONAL_INFO("See personal information and emergency contacts",
		"Phone, birthday, license expiration date, and emergency contact, for people ranked below them.",
		EnumSet.of(Role.GENERAL_MANAGER)),
	VIEW_HIRING_TERMS("See pay and hiring terms",
		"Pay rate and the terms each employee signed, for people ranked below them.",
		EnumSet.noneOf(Role.class)),
	EMPLOYMENT_RECORDS("Termination details and warnings",
		"Fill in and see why someone left, whether to rehire them, and their warning log, for people ranked below them.",
		EnumSet.noneOf(Role.class));

	private final String label;
	private final String description;
	private final Set<Role> defaults;

	Permission(String label, String description, Set<Role> defaults) {
		this.label = label;
		this.description = description;
		this.defaults = defaults;
	}

	public String label() { return label; }
	public String description() { return description; }
	public Set<Role> defaults() { return EnumSet.copyOf(defaults); }

	/** Settings-table key, e.g. "permission.EDIT_SCHEDULE". */
	public String key() { return "permission." + name(); }
}
