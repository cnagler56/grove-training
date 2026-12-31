package com.grove.Service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.AppSetting;
import com.grove.Domain.Dtos.RosterEntry;
import com.grove.Domain.Dtos.ScheduleTemplate;
import com.grove.Domain.Dtos.TemplateModDay;
import com.grove.Domain.Dtos.TemplateSave;
import com.grove.Domain.Dtos.TemplateShiftDay;
import com.grove.Domain.Permission;
import com.grove.Domain.Role;
import com.grove.Domain.ShiftType;
import com.grove.Domain.TemplateMod;
import com.grove.Domain.TemplateNote;
import com.grove.Domain.TemplateShift;
import com.grove.Domain.User;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.TemplateModRepository;
import com.grove.Repository.TemplateNoteRepository;
import com.grove.Repository.TemplateShiftRepository;
import com.grove.Repository.UserRepository;

/**
 * The salon's usual week: one template of shifts, RO days, managers on duty, and
 * private notes. The schedule editor fills a week in from it; changing the
 * template never changes a week that's already filled in. Only people who can
 * build or approve the schedule can see or change it.
 */
@Service
public class ScheduleTemplateService {

	private static final int DAYS = 7;
	private static final int MAX_NOTE = 500;
	private static final int MAX_SHIFT_NOTE = 100;
	/** User ids taken off the template ("3,7"). Everyone else on the schedule has a row, so new people show up on their own. */
	private static final String REMOVED = "schedule.templateRemoved";

	private final TemplateShiftRepository shifts;
	private final TemplateNoteRepository notes;
	private final TemplateModRepository mods;
	private final UserRepository users;
	private final PermissionService perms;
	private final ManagerOnDutyService modRules;
	private final AppSettingRepository settings;

	public ScheduleTemplateService(TemplateShiftRepository shifts, TemplateNoteRepository notes, TemplateModRepository mods,
			UserRepository users, PermissionService perms, ManagerOnDutyService modRules, AppSettingRepository settings) {
		this.shifts = shifts;
		this.notes = notes;
		this.mods = mods;
		this.users = users;
		this.perms = perms;
		this.modRules = modRules;
		this.settings = settings;
	}

	public ScheduleTemplate get(User viewer) {
		requireBuilder(viewer);
		List<User> staff = staff();
		Set<Long> ids = staff.stream().map(User::getUserId).collect(Collectors.toSet());
		Map<Long, User> people = users.findAll().stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		return new ScheduleTemplate(
			staff.stream().map(u -> new RosterEntry(u.getUserId(), name(u), u.getRoles(), true)).toList(),
			shifts.findAll().stream().filter(s -> ids.contains(s.getUserId()))
				.sorted(Comparator.comparing(TemplateShift::getUserId).thenComparing(TemplateShift::getDay))
				.map(s -> new TemplateShiftDay(s.getUserId(), s.getDay(), s.getType(), s.getStart(), s.getEnd(), s.getNote()))
				.toList(),
			notes.findAll().stream().filter(n -> ids.contains(n.getUserId()))
				.collect(Collectors.toMap(TemplateNote::getUserId, TemplateNote::getNote)),
			mods.findAll().stream().filter(m -> modRules.isEligible(people.get(m.getUserId())))
				.sorted(Comparator.comparing(TemplateMod::getDay))
				.map(m -> new TemplateModDay(m.getDay(), m.getUserId())).toList(),
			modRules.choices(), removed().stream().filter(ids::contains).sorted().toList());
	}

	/** Replace the whole template with what the editor sent. {@code removed} people have no row; null leaves that as it was. */
	@Transactional
	public ScheduleTemplate save(User editor, TemplateSave input) {
		requireBuilder(editor);
		List<TemplateShiftDay> list = input.shifts() == null ? List.of() : input.shifts();
		Map<Long, String> noteInput = input.notes() == null ? Map.of() : input.notes();
		List<TemplateModDay> modInput = input.managersOnDuty() == null ? List.of() : input.managersOnDuty();
		Map<Long, User> staff = staff().stream().collect(Collectors.toMap(User::getUserId, Function.identity()));

		Set<Long> removed = input.removed() == null ? removed()
			: input.removed().stream().filter(staff::containsKey).collect(Collectors.toSet());

		Set<String> seen = new HashSet<>();
		for (TemplateShiftDay s : list) {
			User u = s.userId() == null ? null : staff.get(s.userId());
			if (u == null) throw bad("One of the people on this template isn't on the schedule");
			if (removed.contains(s.userId())) throw bad(name(u) + " was removed from the template. Add them back first.");
			requireDay(s.day());
			if (s.type() != ShiftType.REQUESTED_OFF) {
				if (s.start() == null || s.end() == null) throw bad("Every shift needs a start and end time");
				if (!s.end().isAfter(s.start())) throw bad("A shift for " + name(u) + " ends before it starts");
			}
			if (!seen.add(s.userId() + "@" + s.day())) throw bad(name(u) + " has two shifts on the same day");
			if (s.note() != null && s.note().length() > MAX_SHIFT_NOTE) {
				throw bad("Shift notes are limited to " + MAX_SHIFT_NOTE + " characters");
			}
		}
		for (String note : noteInput.values()) {
			if (note != null && note.length() > MAX_NOTE) throw bad("Notes are limited to " + MAX_NOTE + " characters");
		}
		Map<Integer, Long> modPicks = new TreeMap<>();
		for (TemplateModDay m : modInput) {
			requireDay(m.day());
			User u = m.userId() == null ? null : users.findById(m.userId()).orElse(null);
			if (!modRules.isEligible(u)) {
				throw bad((u == null ? "That person" : name(u)) + " can't be manager on duty. The owner picks who can on the Settings page.");
			}
			if (modPicks.put(m.day(), m.userId()) != null) throw bad("There can only be one manager on duty each day");
		}

		shifts.deleteAllInBatch();
		notes.deleteAllInBatch();
		mods.deleteAllInBatch();
		shifts.saveAll(list.stream().map(s -> {
			boolean off = s.type() == ShiftType.REQUESTED_OFF;
			return new TemplateShift(s.userId(), s.day(), off ? ShiftType.REQUESTED_OFF : ShiftType.WORK,
				off ? null : s.start(), off ? null : s.end(), s.note() == null || s.note().isBlank() ? null : s.note().trim());
		}).toList());
		notes.saveAll(noteInput.entrySet().stream()
			.filter(e -> e.getValue() != null && !e.getValue().isBlank() && staff.containsKey(e.getKey()) && !removed.contains(e.getKey()))
			.map(e -> new TemplateNote(e.getKey(), e.getValue().trim())).toList());
		mods.saveAll(modPicks.entrySet().stream().map(e -> new TemplateMod(e.getKey(), e.getValue())).toList());
		settings.save(new AppSetting(REMOVED, removed.stream().sorted().map(String::valueOf).collect(Collectors.joining(","))));
		return get(editor);
	}

	private Set<Long> removed() {
		return settings.findById(REMOVED).map(AppSetting::getValue).stream()
			.flatMap(v -> Arrays.stream(v.split(","))).filter(p -> !p.isBlank()).map(Long::valueOf).collect(Collectors.toSet());
	}

	/**
	 * Everyone in a scheduled role, receptionists last. People marked off the
	 * schedule for time away stay, so their usual week is there when they're back.
	 */
	private List<User> staff() {
		return users.findAll().stream()
			.filter(u -> u.isActive() && u.getRoles().isScheduled())
			.sorted(Comparator.comparing((User u) -> u.getRoles() == Role.RECEPTIONIST).thenComparing(u -> name(u).toLowerCase()))
			.toList();
	}

	private void requireBuilder(User user) {
		if (!perms.has(user, Permission.EDIT_SCHEDULE) && !perms.has(user, Permission.APPROVE_SCHEDULE)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You don't have permission to build the schedule");
		}
	}

	private static void requireDay(Integer day) {
		if (day == null || day < 0 || day >= DAYS) throw bad("Pick a day from Saturday to Friday");
	}

	private static String name(User u) {
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
			+ (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException bad(String msg) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
	}
}
