package com.grove.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.grove.Domain.NotificationKind;
import com.grove.Domain.TodoAssignment;
import com.grove.Domain.User;
import com.grove.Repository.TodoAssignmentRepository;
import com.grove.Repository.UserRepository;

/**
 * The morning after a to-do's due date, tells the person it's on that it isn't done, and whoever
 * assigned it. Each is a switch on My account. A to-do is told about once per due date, and each
 * person gets one message however many they have.
 */
@Service
public class TodoReminderService {

	private static final String PAGE = "/todos";
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d");

	private final TodoAssignmentRepository todos;
	private final UserRepository users;
	private final PushService push;
	private final ZoneId zone;

	public TodoReminderService(TodoAssignmentRepository todos, UserRepository users, PushService push,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.todos = todos;
		this.users = users;
		this.push = push;
		this.zone = ZoneId.of(zone);
	}

	/** From 9am. Checks again until evening, so a restart at 9 doesn't skip a day. */
	@Scheduled(cron = "0 */15 9-20 * * *", zone = "${app.time-zone:America/Chicago}")
	public void check() {
		remind(LocalDate.now(zone));
	}

	public synchronized void remind(LocalDate today) {
		Map<Long, User> people = users.findAll().stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		List<TodoAssignment> late = todos.findByCompletedAtIsNullAndDueDateBeforeOrderByDueDateAscIdAsc(today).stream()
			.filter(t -> !t.getDueDate().equals(t.getOverdueToldFor()))
			.filter(t -> onStaff(people.get(t.getAssigneeId())))
			.toList();
		if (late.isEmpty()) return;
		late.forEach(t -> t.setOverdueToldFor(t.getDueDate()));
		todos.saveAll(late);

		byPerson(late, TodoAssignment::getAssigneeId).forEach((id, list) -> push.notify(NotificationKind.TODOS_PAST_DUE, List.of(id),
			list.size() == 1 ? "To-do past due" : list.size() + " to-dos past due",
			list.stream().map(TodoReminderService::describe).collect(Collectors.joining(", ")), PAGE));

		// Nobody assigned the birthday ones, and people know about what they gave themselves.
		List<TodoAssignment> given = late.stream()
			.filter(t -> !t.isCelebration() && !t.getAssignedBy().equals(t.getAssigneeId()))
			.filter(t -> onStaff(people.get(t.getAssignedBy())) && TodoService.assigns(people.get(t.getAssignedBy())))
			.toList();
		byPerson(given, TodoAssignment::getAssignedBy).forEach((id, list) -> push.notify(NotificationKind.ASSIGNED_TODOS_NOT_DONE, List.of(id),
			list.size() == 1 ? "A to-do you assigned isn't done" : list.size() + " to-dos you assigned aren't done",
			list.stream().map(t -> TodoService.name(people.get(t.getAssigneeId())) + ": " + describe(t)).collect(Collectors.joining(", ")), PAGE));
	}

	private static Map<Long, List<TodoAssignment>> byPerson(List<TodoAssignment> list, Function<TodoAssignment, Long> who) {
		return list.stream().collect(Collectors.groupingBy(who, LinkedHashMap::new, Collectors.toList()));
	}

	private static boolean onStaff(User u) {
		return u != null && u.isActive() && u.getRoles().isStaff();
	}

	/** "Restock retail (was due Jan 4)" */
	private static String describe(TodoAssignment t) {
		return t.getText() + " (was due " + DAY.format(t.getDueDate()) + ")";
	}
}
