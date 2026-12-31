package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Role;
import com.grove.Domain.TodoAssignment;
import com.grove.Domain.TodoItem;
import com.grove.Domain.TodoTransfer;
import com.grove.Domain.User;
import com.grove.Repository.TodoAssignmentRepository;
import com.grove.Repository.TodoItemRepository;
import com.grove.Repository.TodoTransferRepository;
import com.grove.Repository.UserRepository;

/**
 * To-do checklists. Owners assign to anyone on staff, other owners and themselves included;
 * general managers and managers to owners and everyone ranked below them; leads to owners only.
 * Assigning is by group (general managers are with Managers), and each group keeps its own
 * saved items. The owners' saved items are only for owners. Each person checks off their own copy,
 * and whoever assigned it sees when it was done and by whom. Managers and up can transfer a
 * to-do to someone else, which is always recorded.
 */
@Service
public class TodoService {

	/** Finished items stay on your own list this long, so a mistaken check can be undone. */
	private static final int DONE_DAYS_ON_MY_LIST = 7;
	/** Finished items stay on the assigner's list this long. */
	private static final int DONE_DAYS_ON_ASSIGNED_LIST = 30;
	private static final int MAX_TEXT = 200;

	/** The groups to-dos are assigned to, in the order they're offered. */
	private static final List<Role> GROUPS = List.of(Role.OWNER, Role.MANAGER, Role.LEAD, Role.STYLIST, Role.RECEPTIONIST);
	/** How many finished to-dos each part of the history shows. */
	private static final int MAX_HISTORY = 200;
	/** How many transfers the record shows. */
	private static final int MAX_TRANSFERS = 200;

	public record TodoView(Long id, String text, Long assigneeId, String assigneeName, String assigneeRole, String assignedByName,
		LocalDateTime assignedAt, LocalDate dueDate, LocalDateTime completedAt, boolean celebration, List<TransferView> transfers) {}

	/** One to-do moving from one list to another, and who moved it. */
	public record TransferView(Long id, String text, String fromName, String toName, String byName, LocalDateTime at) {}

	/** Finished to-dos, latest first: the viewer's own, ones they assigned to others, and birthday and anniversary ones. */
	public record History(List<TodoView> mine, List<TodoView> assigned, List<TodoView> celebrations) {}

	public enum HistoryPart { MINE, ASSIGNED, CELEBRATIONS }

	public record Person(Long userId, String name) {}

	public record SavedItem(Long id, String text) {}

	/** One group the viewer can assign to: its people and its own saved items. */
	public record AssignGroup(String role, List<Person> people, List<SavedItem> items) {}

	/** What the assign form offers, and everyone a to-do can be transferred to. */
	public record AssignOptions(List<AssignGroup> groups, List<Person> everyone) {}

	public record AssignRequest(String text, List<Long> userIds, LocalDate dueDate) {}

	private final TodoAssignmentRepository assignments;
	private final TodoItemRepository items;
	private final TodoTransferRepository transfers;
	private final CelebrationTodoService celebrationTodos;
	private final UserRepository users;
	private final ZoneId zone;

	public TodoService(TodoAssignmentRepository assignments, TodoItemRepository items, TodoTransferRepository transfers,
			CelebrationTodoService celebrationTodos, UserRepository users,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.assignments = assignments;
		this.items = items;
		this.transfers = transfers;
		this.celebrationTodos = celebrationTodos;
		this.users = users;
		this.zone = ZoneId.of(zone);
	}

	/** Can {@code assigner} put something on {@code assignee}'s list? */
	public static boolean canAssign(Role assigner, Role assignee) {
		return switch (assigner) {
			case OWNER -> assignee.isStaff();
			case GENERAL_MANAGER, MANAGER -> assignee == Role.OWNER || (assignee.isStaff() && assigner.outranks(assignee));
			case LEAD -> assignee == Role.OWNER;
			default -> false;
		};
	}

	/** General managers are in the Managers group. */
	private static Role groupOf(Role role) {
		return role == Role.GENERAL_MANAGER ? Role.MANAGER : role;
	}

	/** What owners save for each other can be private, so nobody else sees it or adds to it. */
	private static boolean usesSavedItems(User viewer, Role group) {
		return group != Role.OWNER || viewer.getRoles() == Role.OWNER;
	}

	/** The viewer's own list: what's left, soonest due first, then what they finished lately. */
	public List<TodoView> mine(User viewer) {
		return openThenRecentlyDone(assignments.findByAssigneeIdOrderByAssignedAtAsc(viewer.getUserId()), DONE_DAYS_ON_MY_LIST);
	}

	/** What the viewer assigned: what's still open, soonest due first, then what was finished lately. */
	public List<TodoView> assignedBy(User viewer) {
		return openThenRecentlyDone(assignments.findByAssignedByOrderByAssignedAtDesc(viewer.getUserId()).stream()
			.filter(t -> !t.isCelebration()).toList(), DONE_DAYS_ON_ASSIGNED_LIST);
	}

	/** Every birthday and anniversary to-do, whoever has it, for managers and up. */
	public List<TodoView> celebrations(User viewer) {
		requireAssigner(viewer);
		return openThenRecentlyDone(assignments.findByCelebrationTrueOrderByAssignedAtAsc(), DONE_DAYS_ON_ASSIGNED_LIST);
	}

	/** Everything finished, however long ago. Celebrations are for managers and up, without the viewer's own. */
	public History history(User viewer) {
		return new History(views(finished(viewer, HistoryPart.MINE)), views(finished(viewer, HistoryPart.ASSIGNED)),
			views(finished(viewer, HistoryPart.CELEBRATIONS)));
	}

	private List<TodoView> views(List<TodoAssignment> all) {
		return all.stream().limit(MAX_HISTORY).map(this::view).toList();
	}

	private List<TodoAssignment> finished(User viewer, HistoryPart part) {
		Long me = viewer.getUserId();
		return (switch (part) {
			case MINE -> assignments.findByAssigneeIdOrderByAssignedAtAsc(me).stream().filter(t -> !t.isDeletedByAssignee());
			case ASSIGNED -> assignments.findByAssignedByOrderByAssignedAtDesc(me).stream()
				.filter(t -> !t.isCelebration() && !me.equals(t.getAssigneeId()));
			case CELEBRATIONS -> assignments.findByCelebrationTrueOrderByAssignedAtAsc().stream()
				.filter(t -> viewer.isAdmin() && !me.equals(t.getAssigneeId()));
		}).filter(t -> t.getCompletedAt() != null)
			.sorted(Comparator.comparing(TodoAssignment::getCompletedAt).reversed()).toList();
	}

	/** Delete one finished to-do from the viewer's history. */
	@Transactional
	public void deleteFinished(User viewer, Long id) {
		TodoAssignment t = find(id);
		if (t.getCompletedAt() == null) throw bad("That isn't done yet");
		deleteFinished(viewer, t);
	}

	/** Delete every finished to-do in one part of the viewer's history. */
	@Transactional
	public void deleteAllFinished(User viewer, HistoryPart part) {
		if (part == HistoryPart.CELEBRATIONS && viewer.getRoles() != Role.OWNER) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners can delete those");
		}
		finished(viewer, part).forEach(t -> deleteFinished(viewer, t));
	}

	/** Whoever assigned it deletes it for good. The person who did it only takes it out of their own history. */
	private void deleteFinished(User viewer, TodoAssignment t) {
		if (canRemove(viewer, t)) {
			remove(viewer, t.getId());
		} else if (t.getAssigneeId().equals(viewer.getUserId())) {
			t.setDeletedByAssignee(true);
			assignments.save(t);
		} else {
			throw notFound();
		}
	}

	private static boolean canRemove(User viewer, TodoAssignment t) {
		return t.isCelebration() ? viewer.getRoles() == Role.OWNER : t.getAssignedBy().equals(viewer.getUserId());
	}

	/** The record of transfers, newest first. Owners see all of them; general managers and managers the ones they were part of. */
	public List<TransferView> transfers(User viewer) {
		requireAssigner(viewer);
		Long me = viewer.getUserId();
		return transfers.findAllByOrderByIdDesc().stream()
			.filter(t -> viewer.getRoles() == Role.OWNER || me.equals(t.getById()) || me.equals(t.getFromId()) || me.equals(t.getToId()))
			.limit(MAX_TRANSFERS).map(TodoService::transferView).toList();
	}

	private List<TodoView> openThenRecentlyDone(List<TodoAssignment> all, int doneDays) {
		LocalDateTime cutoff = LocalDateTime.now(zone).minusDays(doneDays);
		List<TodoView> list = new ArrayList<>(all.stream()
			.filter(t -> t.getCompletedAt() == null)
			.sorted(Comparator.comparing(TodoAssignment::getDueDate, Comparator.nullsLast(Comparator.naturalOrder())))
			.map(this::view).toList());
		list.addAll(all.stream()
			.filter(t -> t.getCompletedAt() != null && t.getCompletedAt().isAfter(cutoff))
			.sorted(Comparator.comparing(TodoAssignment::getCompletedAt).reversed())
			.map(this::view).toList());
		return list;
	}

	public AssignOptions options(User viewer) {
		requireCanAssign(viewer);
		List<User> everyone = users.findAll();
		List<TodoItem> allItems = items.findAll();
		return new AssignOptions(GROUPS.stream()
			.filter(group -> canAssign(viewer.getRoles(), group))
			.map(group -> new AssignGroup(group.name(),
				everyone.stream()
					.filter(u -> u.isActive() && groupOf(u.getRoles()) == group && canAssign(viewer.getRoles(), u.getRoles()))
					.map(u -> new Person(u.getUserId(), name(u)))
					.sorted(Comparator.comparing((Person p) -> p.name().toLowerCase()))
					.toList(),
				allItems.stream()
					.filter(i -> usesSavedItems(viewer, group) && (i.getRole() == null || groupOf(i.getRole()) == group))
					.map(i -> new SavedItem(i.getId(), i.getText()))
					.sorted(Comparator.comparing((SavedItem i) -> i.text().toLowerCase()))
					.toList()))
			.toList(),
			// Only for transfers, which leads can't make.
			everyone.stream().filter(u -> viewer.isAdmin() && u.isActive() && u.getRoles().isStaff())
				.map(u -> new Person(u.getUserId(), name(u)))
				.sorted(Comparator.comparing((Person p) -> p.name().toLowerCase()))
				.toList());
	}

	/** Puts one item on each person's list and saves it in that group's dropdown. All or nothing. */
	@Transactional
	public List<TodoView> assign(User assigner, AssignRequest body) {
		requireCanAssign(assigner);
		String typed = body == null || body.text() == null ? "" : body.text().trim();
		if (typed.isEmpty()) throw bad("Pick or type a to-do");
		if (typed.length() > MAX_TEXT) typed = typed.substring(0, MAX_TEXT);
		if (body.userIds() == null || body.userIds().isEmpty()) throw bad("Pick at least one person");
		LocalDate dueDate = body.dueDate();
		if (dueDate != null && dueDate.isBefore(LocalDate.now(zone))) throw bad("The due date can't be in the past");

		Set<Long> ids = new LinkedHashSet<>(body.userIds());
		List<User> people = new ArrayList<>();
		for (Long id : ids) {
			User u = id == null ? null : users.findById(id).filter(User::isActive).orElse(null);
			if (u == null) throw bad("One of those people isn't on the team anymore");
			if (!canAssign(assigner.getRoles(), u.getRoles())) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can't assign to-dos to " + name(u));
			}
			people.add(u);
		}

		Role group = groupOf(people.get(0).getRoles());
		if (people.stream().anyMatch(u -> groupOf(u.getRoles()) != group)) throw bad("Assign to one group at a time");

		String text = usesSavedItems(assigner, group) ? saved(group, typed).getText() : typed;
		LocalDateTime now = LocalDateTime.now(zone);
		// Someone who still has this one open doesn't need it twice.
		List<TodoAssignment> created = people.stream()
			.filter(u -> !assignments.existsByAssigneeIdAndTextAndCompletedAtIsNull(u.getUserId(), text))
			.map(u -> {
				TodoAssignment t = new TodoAssignment();
				t.setText(text);
				t.setAssigneeId(u.getUserId());
				t.setAssignedBy(assigner.getUserId());
				t.setAssignedAt(now);
				t.setDueDate(dueDate);
				return assignments.save(t);
			}).toList();
		if (created.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "That's already on their list and not done yet");
		}
		return created.stream().map(this::view).toList();
	}

	/** Check off or un-check your own to-do. No one else can. */
	public TodoView setDone(User viewer, Long id, boolean done) {
		TodoAssignment t = find(id);
		if (!t.getAssigneeId().equals(viewer.getUserId())) throw notFound();
		if (done && t.getCompletedAt() == null) t.setCompletedAt(LocalDateTime.now(zone));
		if (!done) {
			t.setCompletedAt(null);
			t.setDeletedByAssignee(false);
		}
		return view(assignments.save(t));
	}

	/**
	 * Moves an unfinished to-do to someone else's list and records it. Managers and up can, for what's on
	 * their own list, what they assigned, and any birthday or anniversary to-do. It can go to anyone on
	 * staff, so it can be handed up or handed back.
	 */
	@Transactional
	public TodoView transfer(User viewer, Long id, Long toUserId) {
		requireAssigner(viewer);
		TodoAssignment t = find(id);
		if (!t.isCelebration() && !t.getAssigneeId().equals(viewer.getUserId()) && !t.getAssignedBy().equals(viewer.getUserId())) {
			throw notFound();
		}
		if (t.getCompletedAt() != null) throw bad("That's already done");
		User to = toUserId == null ? null : users.findById(toUserId).filter(u -> u.isActive() && u.getRoles().isStaff()).orElse(null);
		if (to == null) throw bad("Pick someone on the team");
		if (to.getUserId().equals(t.getAssigneeId())) throw bad("It's already on " + name(to) + "'s list");
		if (assignments.existsByAssigneeIdAndTextAndCompletedAtIsNull(to.getUserId(), t.getText())) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, name(to) + " already has that one and it's not done yet");
		}
		TodoTransfer record = new TodoTransfer();
		record.setTodoId(t.getId());
		record.setText(t.getText());
		record.setFrom(t.getAssigneeId(), nameOf(t.getAssigneeId()));
		record.setTo(to.getUserId(), name(to));
		record.setBy(viewer.getUserId(), name(viewer));
		record.setTransferredAt(LocalDateTime.now(zone));
		transfers.save(record);
		t.setAssigneeId(to.getUserId());
		// If it's past due, the person who has it now hears about it too.
		t.setOverdueToldFor(null);
		return view(assignments.save(t));
	}

	/** Take a to-do back off someone's list. Only the person who assigned it can; owners for birthdays and anniversaries. */
	@Transactional
	public void remove(User viewer, Long id) {
		TodoAssignment t = find(id);
		if (!canRemove(viewer, t)) throw notFound();
		if (t.isCelebration()) celebrationTodos.removed(id);
		assignments.delete(t);
	}

	/** Take an item out of the dropdown. Lists it's already on keep it. */
	public void removeSavedItem(User viewer, Long id) {
		requireAssigner(viewer);
		items.delete(items.findById(id).filter(i -> i.getRole() == null || usesSavedItems(viewer, i.getRole()))
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That item isn't saved anymore")));
	}

	private TodoItem saved(Role group, String text) {
		return items.findAll().stream()
			.filter(i -> (i.getRole() == null || groupOf(i.getRole()) == group) && i.getText().equalsIgnoreCase(text))
			.findFirst().orElseGet(() -> {
				TodoItem i = new TodoItem();
				i.setText(text);
				i.setRole(group);
				i.setCreatedAt(LocalDateTime.now(zone));
				return items.save(i);
			});
	}

	/** Managers and up, and leads (to owners). */
	static boolean assigns(User u) {
		return u.isAdmin() || u.getRoles() == Role.LEAD;
	}

	private static void requireCanAssign(User viewer) {
		if (!assigns(viewer)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners, general managers, managers, and leads can assign to-dos");
		}
	}

	/** Managers and up: transfers, saved items, and birthday to-dos. */
	private static void requireAssigner(User viewer) {
		if (!viewer.isAdmin()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners, general managers, and managers can do that");
		}
	}

	private TodoAssignment find(Long id) {
		return assignments.findById(id).orElseThrow(TodoService::notFound);
	}

	private TodoView view(TodoAssignment t) {
		User assignee = users.findById(t.getAssigneeId()).orElse(null);
		return new TodoView(t.getId(), t.getText(), t.getAssigneeId(), assignee == null ? "Former employee" : name(assignee),
			assignee == null ? null : assignee.getRoles().name(),
			t.isCelebration() ? "Birthdays and anniversaries" : nameOf(t.getAssignedBy()),
			t.getAssignedAt(), t.getDueDate(), t.getCompletedAt(), t.isCelebration(),
			transfers.findByTodoIdOrderByIdAsc(t.getId()).stream().map(TodoService::transferView).toList());
	}

	private static TransferView transferView(TodoTransfer t) {
		return new TransferView(t.getId(), t.getText(), t.getFromName(), t.getToName(), t.getByName(), t.getTransferredAt());
	}

	private String nameOf(Long userId) {
		return users.findById(userId).map(TodoService::name).orElse("Former employee");
	}

	static String name(User u) {
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "That to-do isn't on the list anymore");
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
