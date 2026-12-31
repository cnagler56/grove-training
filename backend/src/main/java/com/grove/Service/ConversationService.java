package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Conversation;
import com.grove.Domain.Dtos.Person;
import com.grove.Domain.Permission;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Repository.ConversationRepository;
import com.grove.Repository.UserRepository;

/**
 * Conversations with employees, written down by people with the CONVERSATIONS permission (the owner decides
 * on Settings) about anyone ranked below them. They read only those about people ranked below them; owners read
 * all but their own. The rest are treated as if they didn't exist: not listed, counted, or told apart from one
 * that was deleted. No one is notified.
 */
@Service
public class ConversationService {

	static final int MAX_NOTES = 4000;

	/** {@code canChange}: the viewer wrote it. {@code canDelete}: they wrote it, or are an owner. */
	public record ConversationView(Long id, Long employeeId, String employeeName, LocalDate date, String notes,
		String writtenByName, LocalDateTime writtenAt, LocalDateTime changedAt, boolean canChange, boolean canDelete) {}

	public record ConversationInput(Long employeeId, LocalDate date, String notes) {}

	/** {@code people}: who the viewer can write about. */
	public record Conversations(List<Person> people, List<ConversationView> conversations) {}

	private final ConversationRepository conversations;
	private final UserRepository users;
	private final PermissionService perms;
	private final ZoneId zone;

	public ConversationService(ConversationRepository conversations, UserRepository users, PermissionService perms,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.conversations = conversations;
		this.users = users;
		this.perms = perms;
		this.zone = ZoneId.of(zone);
	}

	/** Newest first. */
	public Conversations list(User viewer) {
		require(viewer);
		List<Person> people = users.findAll().stream().filter(u -> canWriteAbout(viewer, u))
			.sorted(Comparator.comparing(u -> StatsService.name(u).toLowerCase()))
			.map(u -> new Person(u.getUserId(), StatsService.name(u), u.getRoles())).toList();
		Map<Long, User> everyone = users.findAll().stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		return new Conversations(people, views(viewer, conversations.findAllByOrderByDateDescIdDesc().stream()
			.filter(c -> canRead(viewer, everyone.get(c.getEmployeeId()))).toList()));
	}

	public ConversationView add(User viewer, ConversationInput input) {
		require(viewer);
		if (input == null || input.employeeId() == null) throw bad("Pick who you talked with");
		User employee = users.findById(input.employeeId()).filter(u -> canWriteAbout(viewer, u))
			.orElseThrow(() -> bad("Pick someone from the list"));
		Conversation c = new Conversation(employee.getUserId(), viewer.getUserId(), LocalDateTime.now(zone));
		fill(c, input);
		return views(viewer, List.of(conversations.save(c))).get(0);
	}

	/** Its writer fixes the day or the notes. Who it was with stays. */
	public ConversationView change(User viewer, Long id, ConversationInput input) {
		Conversation c = visible(viewer, id);
		if (!wrote(viewer, c)) throw forbidden("Only the person who wrote it can change it");
		if (input == null) throw bad("Write what you talked about");
		fill(c, input);
		c.setChangedAt(LocalDateTime.now(zone));
		return views(viewer, List.of(conversations.save(c))).get(0);
	}

	public void delete(User viewer, Long id) {
		Conversation c = visible(viewer, id);
		if (!canDelete(viewer, c)) throw forbidden("Only the person who wrote it or an owner can delete it");
		conversations.delete(c);
	}

	private void fill(Conversation c, ConversationInput input) {
		if (input.date() == null) throw bad("Pick the day you talked");
		if (input.date().isAfter(LocalDate.now(zone))) throw bad("The day can't be in the future");
		String notes = input.notes() == null ? "" : input.notes().trim();
		if (notes.isEmpty()) throw bad("Write what you talked about");
		if (notes.length() > MAX_NOTES) throw bad("Notes are limited to " + MAX_NOTES + " characters");
		c.setDate(input.date());
		c.setNotes(notes);
	}

	/** Goes by their roles now: someone promoted past the viewer drops off the viewer's list. */
	private static boolean canRead(User viewer, User employee) {
		if (employee == null || employee.getUserId().equals(viewer.getUserId())) return false;
		return viewer.getRoles() == Role.OWNER || viewer.getRoles().outranks(employee.getRoles());
	}

	/** One the viewer can't read gets the same answer as one that isn't there. */
	private Conversation visible(User viewer, Long id) {
		require(viewer);
		return conversations.findById(id).filter(c -> canRead(viewer, users.findById(c.getEmployeeId()).orElse(null)))
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That conversation isn't there anymore"));
	}

	private static boolean canWriteAbout(User viewer, User u) {
		return u.isActive() && u.getRoles().isStaff() && viewer.getRoles().outranks(u.getRoles());
	}

	private static boolean wrote(User viewer, Conversation c) {
		return c.getCreatedBy().equals(viewer.getUserId());
	}

	private static boolean canDelete(User viewer, Conversation c) {
		return wrote(viewer, c) || viewer.getRoles() == Role.OWNER;
	}

	private List<ConversationView> views(User viewer, List<Conversation> list) {
		Map<Long, User> people = users.findAllById(list.stream()
				.flatMap(c -> Stream.of(c.getEmployeeId(), c.getCreatedBy())).distinct().toList())
			.stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		return list.stream().map(c -> new ConversationView(c.getId(), c.getEmployeeId(), nameOf(people.get(c.getEmployeeId())), c.getDate(),
			c.getNotes(), nameOf(people.get(c.getCreatedBy())), c.getCreatedAt(), c.getChangedAt(), wrote(viewer, c), canDelete(viewer, c))).toList();
	}

	private void require(User viewer) {
		perms.require(viewer, Permission.CONVERSATIONS, "You don't have access to conversations");
	}

	private static String nameOf(User u) {
		return u == null ? "Former employee" : StatsService.name(u);
	}

	private static ResponseStatusException bad(String msg) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
	}

	private static ResponseStatusException forbidden(String msg) {
		return new ResponseStatusException(HttpStatus.FORBIDDEN, msg);
	}
}
