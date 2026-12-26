package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.CallIn;
import com.grove.Domain.Dtos.Person;
import com.grove.Domain.Permission;
import com.grove.Domain.User;
import com.grove.Repository.CallInRepository;
import com.grove.Repository.UserRepository;

/**
 * Call ins: an employee called in and didn't come to work that day. People with
 * the CALL_INS permission (the owner decides on Settings) log them on the Call ins
 * tab and see each person's call ins on their Employee info profile.
 */
@Service
public class CallInService {

	static final int MAX_NOTE = 500;
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE, MMM d");

	/** One call in as shown on the tab and the Employee info profile. */
	public record CallInView(Long id, Long userId, String name, LocalDate date, String note,
		String loggedByName, LocalDateTime loggedAt) {}

	public record CallInInput(Long userId, LocalDate date, String note) {}

	/** The Call ins tab: who can be picked, and the call ins (everyone's, or one person's). */
	public record CallIns(List<Person> people, List<CallInView> callIns) {}

	private final CallInRepository callIns;
	private final UserRepository users;
	private final PermissionService perms;
	private final ZoneId zone;

	public CallInService(CallInRepository callIns, UserRepository users, PermissionService perms,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.callIns = callIns;
		this.users = users;
		this.perms = perms;
		this.zone = ZoneId.of(zone);
	}

	/** Newest first. {@code userId} null means everyone. */
	public CallIns list(User viewer, Long userId) {
		require(viewer);
		List<CallIn> list = userId == null ? callIns.findAllByOrderByDateDescIdDesc()
			: callIns.findByUserIdOrderByDateDescIdDesc(userId);
		return new CallIns(people(), views(list));
	}

	public CallInView add(User viewer, CallInInput input) {
		require(viewer);
		if (input == null || input.userId() == null) throw bad("Pick an employee");
		User employee = users.findById(input.userId()).orElse(null);
		if (employee == null || !employee.isActive() || !employee.getRoles().isScheduled()) throw bad("Pick an employee");
		if (input.date() == null) throw bad("Pick the day they called in");
		if (input.date().isAfter(LocalDate.now(zone))) throw bad("A call in can't be for a day that hasn't happened yet");
		String note = input.note() == null || input.note().isBlank() ? null : input.note().trim();
		if (note != null && note.length() > MAX_NOTE) throw bad("Notes are limited to " + MAX_NOTE + " characters");
		if (callIns.existsByUserIdAndDate(employee.getUserId(), input.date())) {
			throw bad(name(employee) + " already has a call in on " + DAY.format(input.date()));
		}
		CallIn saved = callIns.save(new CallIn(employee.getUserId(), input.date(), note, viewer.getUserId(), LocalDateTime.now(zone)));
		return views(List.of(saved)).get(0);
	}

	/** Remove one logged by mistake. */
	public void delete(User viewer, Long id) {
		require(viewer);
		CallIn c = callIns.findById(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That call in was already removed"));
		callIns.delete(c);
	}

	/** Everyone who can be picked: active employees on the schedule, A to Z. */
	private List<Person> people() {
		return users.findAll().stream()
			.filter(u -> u.isActive() && u.getRoles().isScheduled())
			.sorted(Comparator.comparing(u -> name(u).toLowerCase()))
			.map(u -> new Person(u.getUserId(), name(u), u.getRoles()))
			.toList();
	}

	private List<CallInView> views(List<CallIn> list) {
		Map<Long, User> people = users.findAllById(list.stream()
				.flatMap(c -> java.util.stream.Stream.of(c.getUserId(), c.getCreatedBy()))
				.filter(id -> id != null).distinct().toList())
			.stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		return list.stream().map(c -> new CallInView(c.getId(), c.getUserId(), nameOf(people.get(c.getUserId())),
			c.getDate(), c.getNote(), c.getCreatedBy() == null ? null : nameOf(people.get(c.getCreatedBy())), c.getCreatedAt()))
			.toList();
	}

	private void require(User viewer) {
		perms.require(viewer, Permission.CALL_INS, "You don't have access to call ins");
	}

	private static String nameOf(User u) {
		return u == null ? "Former employee" : name(u);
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
