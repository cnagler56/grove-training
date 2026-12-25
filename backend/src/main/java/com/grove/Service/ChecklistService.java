package com.grove.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.ChecklistMark;
import com.grove.Domain.Dtos.Person;
import com.grove.Domain.EmployeeInfo;
import com.grove.Domain.NewHireChecklist;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Repository.ChecklistMarkRepository;
import com.grove.Repository.EmployeeInfoRepository;
import com.grove.Repository.NewHireChecklistRepository;
import com.grove.Repository.UserRepository;

/**
 * The stylist new hire checklist. Managers and up (checked in the controller) mark what's done.
 * What a stylist finishes in onboarding counts as done by itself: it's read from their
 * employee information each time, so it can't fall out of step.
 */
@Service
public class ChecklistService {

	private static final int MAX_TEXT = 4000;

	public record Row(Long userId, String name, Role role, int done, int total, LocalDateTime startedAt) {}

	/** Stylists with a checklist, and the ones who could be given one. */
	public record Checklists(List<Row> started, List<Person> notStarted) {}

	/** {@code auto}: done in onboarding, so it can't be unchecked here; {@code by} then says how instead of who. */
	public record Mark(String by, LocalDateTime at, boolean auto) {}

	public record Checklist(Long userId, String name, Role role, boolean started, List<NewHireChecklistItems.Section> sections,
		Map<String, Mark> marks, int done, int total, String classes, String notes) {}

	private final NewHireChecklistRepository checklists;
	private final ChecklistMarkRepository marks;
	private final EmployeeInfoRepository infos;
	private final UserRepository users;
	private final ZoneId zone;

	public ChecklistService(NewHireChecklistRepository checklists, ChecklistMarkRepository marks, EmployeeInfoRepository infos,
			UserRepository users, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.checklists = checklists;
		this.marks = marks;
		this.infos = infos;
		this.users = users;
		this.zone = ZoneId.of(zone);
	}

	/** Newest hire first. People who have left are dropped. */
	@Transactional(readOnly = true)
	public Checklists list() {
		Map<Long, NewHireChecklist> started = byId(checklists.findAll(), NewHireChecklist::getUserId);
		Map<Long, EmployeeInfo> info = byId(infos.findAllById(started.keySet()), EmployeeInfo::getUserId);
		Map<Long, Set<String>> checked = marks.findAll().stream().filter(m -> NewHireChecklistItems.KEYS.contains(m.getItemKey()))
			.collect(Collectors.groupingBy(ChecklistMark::getUserId, Collectors.mapping(ChecklistMark::getItemKey, Collectors.toSet())));
		List<User> active = users.findAll().stream().filter(User::isActive).toList();
		List<Row> rows = active.stream().filter(u -> started.containsKey(u.getUserId())).map(u -> {
			Set<String> done = new HashSet<>(checked.getOrDefault(u.getUserId(), Set.of()));
			done.addAll(fromOnboarding(info.get(u.getUserId())).keySet());
			return new Row(u.getUserId(), name(u), u.getRoles(), done.size(), NewHireChecklistItems.KEYS.size(),
				started.get(u.getUserId()).getStartedAt());
		}).sorted(Comparator.comparing(Row::startedAt).reversed()).toList();
		List<Person> others = active.stream().filter(u -> canHaveOne(u) && !started.containsKey(u.getUserId()))
			.sorted(Comparator.comparing(u -> name(u).toLowerCase()))
			.map(u -> new Person(u.getUserId(), name(u), u.getRoles())).toList();
		return new Checklists(rows, others);
	}

	@Transactional(readOnly = true)
	public Checklist get(Long userId) {
		User user = person(userId);
		NewHireChecklist c = checklists.findById(userId).orElse(null);
		Map<String, Mark> all = new HashMap<>();
		if (c != null) {
			List<ChecklistMark> list = marks.findByUserId(userId).stream().filter(m -> NewHireChecklistItems.KEYS.contains(m.getItemKey())).toList();
			Map<Long, User> who = byId(users.findAllById(list.stream().map(ChecklistMark::getMarkedBy).filter(Objects::nonNull).distinct().toList()), User::getUserId);
			list.forEach(m -> all.put(m.getItemKey(),
				new Mark(who.containsKey(m.getMarkedBy()) ? name(who.get(m.getMarkedBy())) : "Former employee", m.getMarkedAt(), false)));
			// Onboarding wins over a manager's own check of the same item.
			EmployeeInfo info = infos.findById(userId).orElse(null);
			fromOnboarding(info).forEach((key, at) -> all.put(key, new Mark(how(key, info), at, true)));
		}
		return new Checklist(userId, name(user), user.getRoles(), c != null, NewHireChecklistItems.SECTIONS, all, all.size(),
			NewHireChecklistItems.KEYS.size(), c == null ? null : c.getClasses(), c == null ? null : c.getNotes());
	}

	/** Gives a stylist their checklist. Does nothing if they have one. New stylists get theirs when they're added. */
	@Transactional
	public Checklist start(Long userId) {
		User user = person(userId);
		if (!checklists.existsById(userId)) {
			if (!user.isActive() || !canHaveOne(user)) throw bad("This checklist is for stylists and leads who work here now");
			checklists.save(new NewHireChecklist(userId, now()));
		}
		return get(userId);
	}

	@Transactional
	public Checklist mark(User manager, Long userId, String key, boolean done) {
		requireStarted(userId);
		if (key == null || !NewHireChecklistItems.KEYS.contains(key)) throw bad("That isn't on the checklist");
		if (!done && fromOnboarding(infos.findById(userId).orElse(null)).containsKey(key)) {
			throw bad("They finished this in onboarding, so it stays done");
		}
		if (!done) marks.unmark(userId, key);
		else if (!marks.existsByUserIdAndItemKey(userId, key)) marks.save(new ChecklistMark(userId, key, manager.getUserId(), now()));
		return get(userId);
	}

	@Transactional
	public Checklist write(Long userId, String classes, String notes) {
		NewHireChecklist c = requireStarted(userId);
		c.setClasses(text(classes));
		c.setNotes(text(notes));
		checklists.save(c);
		return get(userId);
	}

	/** Takes back a checklist started by mistake. Once anything is on it, it stays. */
	@Transactional
	public void remove(Long userId) {
		NewHireChecklist c = requireStarted(userId);
		if (!marks.findByUserId(userId).isEmpty() || c.getClasses() != null || c.getNotes() != null) {
			throw bad("Something is already marked or written on this checklist. Clear it first.");
		}
		checklists.delete(c);
	}

	/** What onboarding has finished, and when. */
	private static Map<String, LocalDateTime> fromOnboarding(EmployeeInfo i) {
		Map<String, LocalDateTime> out = new HashMap<>();
		if (i == null) return out;
		// The paper sheet had all three: personal information, emergency contact, and the hiring terms.
		if (i.getPersonalDoneAt() != null && i.getEmergencyDoneAt() != null && !EmployeeInfoService.termsWaiting(i)
				&& !EmployeeInfoService.termsNeeded(i)) {
			LocalDateTime last = i.getPersonalDoneAt().isAfter(i.getEmergencyDoneAt()) ? i.getPersonalDoneAt() : i.getEmergencyDoneAt();
			out.put(NewHireChecklistItems.PERSONAL_INFO, i.getSignedAt() != null && i.getSignedAt().isAfter(last) ? i.getSignedAt() : last);
		}
		if (i.getFavoritesDoneAt() != null) out.put(NewHireChecklistItems.FAVORITES, i.getFavoritesDoneAt());
		if (i.getAdpDoneAt() != null) {
			out.put(NewHireChecklistItems.W4, i.getAdpDoneAt());
			out.put(NewHireChecklistItems.DIRECT_DEPOSIT, i.getAdpDoneAt());
		}
		return out;
	}

	private static String how(String key, EmployeeInfo i) {
		if (!key.equals(NewHireChecklistItems.W4) && !key.equals(NewHireChecklistItems.DIRECT_DEPOSIT)) return "Finished in onboarding";
		return i.getUserId().equals(i.getAdpDoneBy()) ? "Employee says finished in ADP" : "Finished in ADP";
	}

	private static boolean canHaveOne(User u) { return u.getRoles() == Role.STYLIST || u.getRoles() == Role.LEAD; }

	private NewHireChecklist requireStarted(Long userId) {
		return checklists.findById(userId).orElseThrow(() -> bad("Start their checklist first"));
	}

	private User person(Long userId) {
		return users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such employee"));
	}

	private LocalDateTime now() { return LocalDateTime.now(zone); }

	private static String text(String s) {
		if (s == null || s.isBlank()) return null;
		if (s.trim().length() > MAX_TEXT) throw bad("Notes are limited to " + MAX_TEXT + " characters");
		return s.trim();
	}

	private static <T> Map<Long, T> byId(List<T> list, Function<T, Long> id) {
		return list.stream().collect(Collectors.toMap(id, Function.identity()));
	}

	private static String name(User u) {
		String n = (Objects.toString(u.getFirstName(), "") + " " + Objects.toString(u.getLastName(), "")).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException bad(String msg) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg); }
}
