package com.grove.Service;

import java.util.List;

/**
 * The fields in each section, from the salon's "Personal and Payroll Information" sheet and
 * "My Favorite Things" form. The labels the pages show are in the frontend's employeeInfo.ts;
 * the names here must match it.
 */
final class EmployeeInfoFields {

	enum Kind { TEXT, LONG, YES_NO, DATE, PHONE, MONEY }

	/** {@code onUser}: kept on the user's account rather than in the section's JSON. */
	record Field(String name, String label, Kind kind, boolean required, boolean onUser) {}

	static final List<Field> PERSONAL = List.of(
		user("firstName", "First name", Kind.TEXT), opt("middleName", "Middle name"), user("lastName", "Last name", Kind.TEXT),
		opt("gender", "Gender"), opt("citizenship", "Citizenship"),
		req("address", "Home address", Kind.TEXT), req("county", "County", Kind.TEXT),
		user("phone", "Phone", Kind.PHONE), user("birthday", "Birthday", Kind.DATE),
		opt("cosmetologyLicense", "Cosmetology license number"));

	/** Encrypted, and erased once entered in ADP. Not part of the personal section's JSON. */
	static final List<Field> IDS = List.of(
		opt("ssn", "Social Security number"), opt("passport", "Passport number"), opt("driversLicense", "Driver's license or state ID number"));

	static final List<Field> EMERGENCY = List.of(
		req("name", "Emergency contact name", Kind.TEXT), req("relationship", "Relationship", Kind.TEXT),
		opt("address", "Emergency contact address"), req("phone", "Emergency contact phone", Kind.PHONE),
		new Field("phone2", "Second phone", Kind.PHONE, false, false));

	static final List<Field> FAVORITES = java.util.stream.Stream.of(
		java.util.stream.Stream.of(req("shirtSize", "Shirt size", Kind.TEXT)),
		java.util.stream.Stream.of("color", "sportsTeam", "snack", "restaurant", "indulgence", "drink", "food", "holiday", "scent",
			"hobby", "store", "giftCards", "flower", "candy").map(n -> opt(n, n)),
		java.util.stream.Stream.of("coffee", "tea", "books", "candles", "blankets", "homeDecor", "bodyLotion", "movies", "chocolate",
			"allergies").map(n -> new Field(n, n, Kind.YES_NO, false, false)),
		java.util.stream.Stream.of("allergyList", "happiestWhen", "rechargeBy", "workBest", "rewardedBy", "dislikes", "needMoreOf",
			"dontNeed").map(n -> new Field(n, n, Kind.LONG, false, false)))
		.flatMap(s -> s).toList();

	/** The "Manager Complete" half of the sheet. */
	static final List<Field> HIRING = List.of(
		new Field("startDate", "Start date", Kind.DATE, true, true),
		req("position", "Position", Kind.TEXT), opt("hoursPerWeek", "Hours per week"),
		new Field("firstCheckDate", "First check date", Kind.DATE, false, false),
		req("payRate", "Pay rate", Kind.MONEY),
		new Field("sickTime", "Earned sick and safe time", Kind.LONG, false, false),
		new Field("allowances", "Allowances", Kind.LONG, false, false),
		new Field("deductions", "Deductions", Kind.LONG, false, false),
		new Field("schedule", "Schedule considerations", Kind.LONG, false, false),
		opt("leadFrom", "Lead from"), opt("interviewedBy", "Interviewed by"));

	/** Hiring fields the employee never sees. */
	static final List<String> HIRING_PRIVATE = List.of("leadFrom", "interviewedBy");

	private static Field req(String name, String label, Kind kind) { return new Field(name, label, kind, true, false); }
	private static Field opt(String name, String label) { return new Field(name, label, Kind.TEXT, false, false); }
	private static Field user(String name, String label, Kind kind) { return new Field(name, label, kind, true, true); }

	private EmployeeInfoFields() {}
}
