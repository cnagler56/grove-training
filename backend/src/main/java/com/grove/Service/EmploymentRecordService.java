package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.DisciplineEntry;
import com.grove.Domain.Dtos.TeamMemberUpdate;
import com.grove.Domain.Permission;
import com.grove.Domain.Role;
import com.grove.Domain.Termination;
import com.grove.Domain.User;
import com.grove.Repository.DisciplineEntryRepository;
import com.grove.Repository.TerminationRepository;
import com.grove.Repository.UserRepository;

/**
 * Termination details, filled in when someone's account is disabled because they left, and each
 * person's discipline log, which can be added to any time. Only for people with the
 * EMPLOYMENT_RECORDS permission (just owners until the owner says otherwise), and only about people
 * they can manage. Nobody can open their own.
 */
@Service
public class EmploymentRecordService {

	static final int MAX_REASON = 1000;
	static final int MAX_NOTE = 2000;

	public record TerminationView(Long id, LocalDate date, String reason, Boolean rehire, Boolean keyReturned, String byName) {}

	public record DisciplineView(Long id, LocalDate date, DisciplineEntry.Type type, String label, String note, String byName,
		boolean canDelete) {}

	/** {@code current}: null while they work here, or when nothing was filled in. {@code earlier}: before they were rehired. */
	public record Records(TerminationView current, List<TerminationView> earlier, List<DisciplineView> discipline) {}

	/** One former employee's details, for the list on the Employee info page. */
	public record FormerView(Long userId, TerminationView termination) {}

	public record TerminationInput(LocalDate date, String reason, Boolean rehire, Boolean keyReturned) {}

	public record DisciplineInput(LocalDate date, DisciplineEntry.Type type, String note) {}

	private final TerminationRepository terminations;
	private final DisciplineEntryRepository discipline;
	private final UserRepository users;
	private final UserService userService;
	private final PermissionService perms;
	private final ZoneId zone;

	public EmploymentRecordService(TerminationRepository terminations, DisciplineEntryRepository discipline, UserRepository users,
			UserService userService, PermissionService perms, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.terminations = terminations;
		this.discipline = discipline;
		this.users = users;
		this.userService = userService;
		this.perms = perms;
		this.zone = ZoneId.of(zone);
	}

	public Records records(User viewer, Long userId) {
		User u = person(viewer, userId);
		Termination current = current(u);
		List<Termination> all = terminations.findByUserIdOrderByIdDesc(userId);
		List<DisciplineEntry> log = discipline.findByUserIdOrderByDateDescIdDesc(userId);
		Map<Long, User> by = byId(Stream.concat(all.stream().map(Termination::getCreatedBy), log.stream().map(DisciplineEntry::getCreatedBy)));
		return new Records(current == null ? null : view(current, by),
			all.stream().filter(t -> current == null || !t.getId().equals(current.getId())).map(t -> view(t, by)).toList(),
			log.stream().map(d -> new DisciplineView(d.getId(), d.getDate(), d.getType(), d.getType().label(), d.getNote(),
				nameOf(by, d.getCreatedBy()), canDelete(viewer, d))).toList());
	}

	/** Former employees the viewer can manage, each with what was filled in (null when nothing was). */
	public List<FormerView> former(User viewer) {
		require(viewer);
		List<User> gone = users.findAll().stream().filter(u -> !u.isActive() && u.getRoles().isStaff() && canManage(viewer, u)).toList();
		Map<Long, List<Termination>> all = terminations.findAll().stream().collect(Collectors.groupingBy(Termination::getUserId));
		Map<Long, User> by = byId(all.values().stream().flatMap(List::stream).map(Termination::getCreatedBy));
		return gone.stream().map(u -> {
			Termination t = current(u, all.getOrDefault(u.getUserId(), List.of()));
			return new FormerView(u.getUserId(), t == null ? null : view(t, by));
		}).toList();
	}

	/** Save someone's termination details. If their account still works, this disables it, all or nothing. */
	@Transactional
	public Records terminate(User viewer, Long userId, TerminationInput in) {
		User u = person(viewer, userId);
		if (in == null || in.date() == null) throw bad("Enter the termination date");
		if (u.getHireDate() != null && in.date().isBefore(u.getHireDate())) throw bad("The termination date is before their hire date");
		if (in.date().isAfter(LocalDate.now(zone).plusYears(1))) throw bad("Check the termination date");
		String reason = text(in.reason(), MAX_REASON, "The reason");
		if (reason == null) throw bad("Enter the reason");
		if (u.isActive()) {
			userService.update(viewer, userId, new TeamMemberUpdate(false, null, null));
			u = users.findById(userId).orElseThrow();
		}
		Termination t = current(u);
		if (t == null) t = new Termination(userId, viewer.getUserId(), LocalDateTime.now());
		t.setDate(in.date());
		t.setReason(reason);
		t.setRehire(in.rehire());
		t.setKeyReturned(in.keyReturned());
		terminations.save(t);
		return records(viewer, userId);
	}

	public Records addDiscipline(User viewer, Long userId, DisciplineInput in) {
		person(viewer, userId);
		if (in == null || in.type() == null) throw bad("Pick the type");
		if (in.date() == null) throw bad("Enter the date");
		if (in.date().isAfter(LocalDate.now(zone))) throw bad("The date can't be in the future");
		String note = text(in.note(), MAX_NOTE, "What happened");
		if (note == null) throw bad("Enter what happened");
		discipline.save(new DisciplineEntry(userId, in.date(), in.type(), note, viewer.getUserId(), LocalDateTime.now(zone)));
		return records(viewer, userId);
	}

	/** Owners can remove any entry; anyone else, only one they added. */
	public Records deleteDiscipline(User viewer, Long userId, Long id) {
		person(viewer, userId);
		DisciplineEntry d = discipline.findById(id).filter(e -> e.getUserId().equals(userId))
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That entry was already removed"));
		if (!canDelete(viewer, d)) throw forbidden("Only an owner or the person who added this can remove it");
		discipline.delete(d);
		return records(viewer, userId);
	}

	// ---- Helpers ----

	private Termination current(User u) {
		return current(u, terminations.findByUserIdOrderByIdDesc(u.getUserId()));
	}

	/** The one for this time they left. Earlier ones were saved before the account was last disabled. */
	private static Termination current(User u, List<Termination> all) {
		if (u.isActive()) return null;
		return all.stream().filter(t -> u.getDisabledAt() == null || !t.getCreatedAt().isBefore(u.getDisabledAt()))
			.max(java.util.Comparator.comparing(Termination::getId)).orElse(null);
	}

	private User person(User viewer, Long userId) {
		require(viewer);
		User u = users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such employee"));
		if (!u.getRoles().isStaff()) throw bad("This is only for employees");
		if (!canManage(viewer, u)) throw forbidden("You can only open this for people ranked below you");
		return u;
	}

	private void require(User viewer) {
		perms.require(viewer, Permission.EMPLOYMENT_RECORDS, "You don't have access to termination details and warnings");
	}

	private static boolean canManage(User viewer, User u) {
		return !viewer.getUserId().equals(u.getUserId())
			&& (viewer.getRoles() == Role.OWNER || viewer.getRoles().outranks(u.getRoles()));
	}

	private static boolean canDelete(User viewer, DisciplineEntry d) {
		return viewer.getRoles() == Role.OWNER || viewer.getUserId().equals(d.getCreatedBy());
	}

	private static TerminationView view(Termination t, Map<Long, User> by) {
		return new TerminationView(t.getId(), t.getDate(), t.getReason(), t.getRehire(), t.getKeyReturned(), nameOf(by, t.getCreatedBy()));
	}

	private Map<Long, User> byId(Stream<Long> ids) {
		return users.findAllById(ids.filter(Objects::nonNull).distinct().toList()).stream()
			.collect(Collectors.toMap(User::getUserId, Function.identity()));
	}

	private static String nameOf(Map<Long, User> by, Long id) {
		User u = id == null ? null : by.get(id);
		if (u == null) return "Former employee";
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static String text(String raw, int max, String what) {
		if (raw == null || raw.isBlank()) return null;
		String t = raw.trim();
		if (t.length() > max) throw bad(what + " is limited to " + max + " characters");
		return t;
	}

	private static ResponseStatusException forbidden(String msg) { return new ResponseStatusException(HttpStatus.FORBIDDEN, msg); }

	private static ResponseStatusException bad(String msg) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg); }
}
