package com.grove.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The salon's "Stylist New Hire Checklist 2026" sheet. Saved checks point at these keys, so
 * labels can be reworded freely but a key must never change or be reused for something else.
 */
final class NewHireChecklistItems {

	/** {@code sub}: indented under the item above it, like the dashes on the sheet. */
	record Item(String key, String label, boolean sub) {}

	/** With {@code columns}, each item has one box per column, saved as "itemKey:columnKey". */
	record Section(String title, List<Column> columns, List<Item> items) {}

	record Column(String key, String label) {}

	/** Checked by onboarding on the site. */
	static final String PERSONAL_INFO = "paper.personalInfo";
	static final String FAVORITES = "paper.favorites";
	/** Checked when they say they finished in ADP. */
	static final String W4 = "paper.w4";
	static final String DIRECT_DEPOSIT = "paper.directDeposit";

	private static final List<Column> SERVICE = List.of(new Column("pricing", "Pricing"), new Column("standards", "Standards"),
		new Column("training", "Training"), new Column("application", "Application"));

	static final List<Section> SECTIONS = List.of(
		list("Paperwork", i(PERSONAL_INFO, "Personal and payroll info"), i("paper.i9", "I9"), i(W4, "W4"),
			i(DIRECT_DEPOSIT, "Direct deposit"), i(FAVORITES, "My favorite things"),
			i("paper.benefits", "Employee benefits (20+ hours)"), i("paper.jobDescription", "Job description"),
			i("paper.employeeHandbook", "Employee handbook"), i("paper.bandApp", "Band app"), i("paper.photo", "Photo for Salon Ultimate"),
			i("paper.bio", "Bio for Salon Ultimate"), i("paper.stationBin", "Station bin"), i("paper.stationDividers", "Station dividers"),
			i("paper.licenseFrame", "License frame"), i("paper.mailbox", "Mailbox"), i("paper.adpApp", "ADP app and payroll"),
			i("paper.wisely", "Wisely app and tip card"), i("paper.tipCard", "Tip card"), i("paper.handbook", "Handbook")),
		list("Salon standards", i("std.tour", "Salon tour"), i("std.stationSetup", "Station set up"), i("std.stationCleaning", "Station cleaning"),
			i("std.laundry", "Laundry"), i("std.sanitation", "Sanitation area"), i("std.key", "Salon key"), i("std.cleaningLists", "Cleaning lists"),
			i("std.blueBucket", "Blue bucket inventory"), i("std.breaks", "Breaks"), i("std.downtime", "Downtime"),
			i("std.chairs", "Chairs at 45 degrees"), i("std.backbar", "Backbar and shampoo area"), i("std.hotTowel", "Shampoo and hot towel"),
			sub("std.wipeDown", "Wipe down sinks and chairs"), i("std.shampooIncluded", "Shampoo included")),
		list("Training days", i("day.paperwork", "Paperwork, tour, and misc."), i("day.reception1", "Reception 1"), i("day.reception2", "Reception 2"),
			i("day.reception3", "Reception 3: answering phones, etc."), i("day.observation", "Stylist observation day"),
			i("day.models1", "Models 1"), i("day.models2", "Models 2"), i("day.models3", "Models 3"), i("day.misc", "Misc.")),
		list("Reception", i("rec.computer", "Enter in computer"), i("rec.texting", "Texting"), i("rec.booking", "Website and online booking"),
			i("rec.till", "Counting till"), i("rec.questions", "Common questions"), i("rec.phone", "Answer the phone"),
			i("rec.businessCards", "Business cards"), i("rec.bounceBack", "Bounce back cards"), i("rec.greeting", "Greeting"),
			i("rec.schedules", "Reading schedules"), i("rec.responsibilities", "Receptionist responsibilities"),
			sub("rec.apptBook", "Appointment book, phones, laundry"), sub("rec.sweeping", "Sweeping, misc. cleaning"),
			i("rec.messages", "Taking messages"), i("rec.cellPhones", "Cell phones")),
		list("Salon Ultimate", i("su.clock", "Clock in and out"), i("su.check", "Check in and out"), i("su.apptBook", "Appointment book"),
			i("su.queue", "Queue"), i("su.requests", "Requests"), i("su.firstAvailable", "First available"), i("su.timing", "Timing"),
			i("su.schedules", "Schedules")),
		list("Training, misc.", i("misc.consult1", "Consultations: practice 1"), i("misc.consult2", "Consultations: practice 2"),
			i("misc.consult3", "Consultations: practice 3"), i("misc.fsProduct", "FS product knowledge"),
			i("misc.lanzaOnline", "Lanza product online"), i("misc.lanzaInPerson", "Lanza product in person"),
			i("misc.product", "Misc. product knowledge"), i("misc.unhappyChair", "Unhappy guests in chair"),
			i("misc.unhappyPhone", "Unhappy guests on phone"), i("misc.phoneNumbers", "Don't give out phone numbers"),
			i("misc.lanzaColorOnline", "Lanza color online"), i("misc.lanzaColorInPerson", "Lanza color in person")),
		grid("Haircuts", i("cut.hotTowels", "Hot towels"), i("cut.neckTrim", "Neck trim"), i("cut.beardTrim", "Beard trim"),
			i("cut.bangs", "Bangs, feathered")),
		grid("Women's cuts", i("cut.longLayer", "Long layer"), i("cut.bob", "Bob"), i("cut.pixie", "Pixie")),
		grid("Men's cuts", i("cut.fade", "Fade"), i("cut.boysHockey", "Boys hockey")),
		grid("Waxing", i("wax.brow", "Brow"), i("wax.chin", "Chin"), i("wax.lip", "Lip"), i("wax.unibrow", "Unibrow"), i("wax.nose", "Nose"),
			i("wax.ear", "Ear")),
		// The sheet names the trainer; this code is public, so it doesn't.
		grid("Colors", i("color.training", "Color training"), i("color.rootRetouch", "Root retouch"), i("color.allOver", "All over color"),
			i("color.areaFoil", "Area foil"), i("color.foil", "Partial and full foil"), i("color.fashion", "Fashion color"),
			i("color.specialty", "Specialty color"), i("color.camo", "Men's camo"), i("color.eyebrow", "Eyebrow tint")),
		grid("Treatments", i("treat.ultimate", "Ultimate"), i("treat.emergency", "Emergency"), i("treat.trauma", "Trauma, rapid bond"),
			i("treat.malibu", "Malibu makeover"), i("treat.scalp", "Scalp therapy")),
		grid("Styles", i("style.senior", "Senior shampoo style"), i("style.addOn", "Add on styles"), i("style.blowOut", "Blow out"),
			i("style.textured", "Textured"), i("style.updo", "Updo")),
		grid("Perm", i("perm.wrapping", "Practice wrapping"), i("perm.instructions", "Instructions: 4 types")));

	/** Every box there is. */
	static final Set<String> KEYS = SECTIONS.stream().flatMap(s -> s.items().stream().flatMap(i -> s.columns().isEmpty()
		? java.util.stream.Stream.of(i.key()) : s.columns().stream().map(c -> i.key() + ":" + c.key()))).collect(Collectors.toUnmodifiableSet());

	private static Section list(String title, Item... items) { return new Section(title, List.of(), List.of(items)); }
	private static Section grid(String title, Item... items) { return new Section(title, SERVICE, List.of(items)); }
	private static Item i(String key, String label) { return new Item(key, label, false); }
	private static Item sub(String key, String label) { return new Item(key, label, true); }

	private NewHireChecklistItems() {}
}
