package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.AppSetting;
import com.grove.Domain.CelebrationTodo;
import com.grove.Domain.Dtos.Celebration;
import com.grove.Domain.Role;
import com.grove.Domain.TodoAssignment;
import com.grove.Domain.User;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.CelebrationTodoRepository;
import com.grove.Repository.TodoAssignmentRepository;
import com.grove.Repository.UserRepository;
import com.grove.Service.TodoService.Person;

/**
 * Puts three to-dos on one person's list for every birthday and anniversary as it shows up on the
 * Birthdays & anniversaries list (the rest of this month and all of next). The owner picks who gets
 * them on the To-do page; until then none are made.
 */
@Service
public class CelebrationTodoService {

	public static final String PERSON_KEY = "celebrationTodos.assignee";

	/** What to do for each one, and how many days ahead it's due. */
	private record Task(String label, int daysAhead) {}
	private static final List<Task> TASKS = List.of(
		new Task("Gift ordered", 7), new Task("Band post", 0), new Task("Social media post", 0));
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US);

	private final CelebrationService celebrations;
	private final CelebrationTodoRepository made;
	private final TodoAssignmentRepository todos;
	private final AppSettingRepository settings;
	private final UserRepository users;
	private final ZoneId zone;

	public CelebrationTodoService(CelebrationService celebrations, CelebrationTodoRepository made, TodoAssignmentRepository todos,
			AppSettingRepository settings, UserRepository users, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.celebrations = celebrations;
		this.made = made;
		this.todos = todos;
		this.settings = settings;
		this.users = users;
		this.zone = ZoneId.of(zone);
	}

	/** Who gets them. Null when nobody's picked, or whoever was picked has left. */
	public Person person() {
		User u = assignee();
		return u == null ? null : new Person(u.getUserId(), TodoService.name(u));
	}

	@Transactional
	public Person setPerson(User viewer, Long userId) {
		if (viewer.getRoles() != Role.OWNER) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners can choose who gets these");
		}
		if (userId == null) {
			settings.save(new AppSetting(PERSON_KEY, ""));
			return null;
		}
		users.findById(userId).filter(u -> u.isActive() && u.getRoles().isStaff())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "That person isn't on the team anymore"));
		settings.save(new AppSetting(PERSON_KEY, userId.toString()));
		update(LocalDate.now(zone));
		return person();
	}

	/** Often enough that a birthday added or corrected during the day is picked up. */
	@EventListener(ApplicationReadyEvent.class)
	@Scheduled(cron = "0 */15 8-20 * * *", zone = "${app.time-zone:America/Chicago}")
	@Transactional
	public void check() {
		update(LocalDate.now(zone));
	}

	/** Makes what's missing, follows corrected dates, and drops unfinished ones for someone who left or whose date was cleared. */
	@Transactional
	public synchronized void update(LocalDate today) {
		User assignee = assignee();
		Set<Long> current = new HashSet<>();
		for (Celebration c : celebrations.between(today, CelebrationService.upcomingUntil(today))) {
			for (Task task : TASKS) {
				CelebrationTodo record = made.findByCelebratedIdAndKindAndYearAndTask(
					c.userId(), c.kind(), c.date().getYear(), task.label()).orElse(null);
				TodoAssignment todo = record == null ? null : todos.findById(record.getTodoId()).orElse(null);
				boolean make = todo == null && (record == null || !record.isRemoved());
				if (make && assignee == null) continue;
				if (make) {
					todo = new TodoAssignment();
					todo.setCelebration(true);
					todo.setAssigneeId(assignee.getUserId());
					todo.setAssignedBy(assignee.getUserId());
					todo.setAssignedAt(LocalDateTime.now(zone));
				}
				if (make || (todo != null && todo.getCompletedAt() == null)) {
					todo.setText(text(task, c));
					// Following a corrected date; otherwise the due date stays as first set.
					if (make || !c.date().equals(record.getDate())) todo.setDueDate(due(task, c.date(), today));
					todo = todos.save(todo);
				}
				if (record == null) {
					record = new CelebrationTodo();
					record.setCelebratedId(c.userId());
					record.setKind(c.kind());
					record.setYear(c.date().getYear());
					record.setTask(task.label());
				}
				if (todo != null) record.setTodoId(todo.getId());
				record.setDate(c.date());
				current.add(made.save(record).getId());
			}
		}
		for (CelebrationTodo old : made.findByDateGreaterThanEqual(today)) {
			if (current.contains(old.getId())) continue;
			todos.findById(old.getTodoId()).filter(t -> t.getCompletedAt() == null).ifPresent(t -> {
				todos.delete(t);
				made.delete(old);
			});
		}
	}

	/** An owner took one off a list: don't make it again. */
	void removed(Long todoId) {
		made.findByTodoId(todoId).ifPresent(r -> {
			r.setRemoved(true);
			made.save(r);
		});
	}

	private User assignee() {
		return settings.findById(PERSON_KEY).map(AppSetting::getValue).filter(v -> !v.isBlank())
			.flatMap(v -> users.findById(Long.valueOf(v)))
			.filter(u -> u.isActive() && u.getRoles().isStaff()).orElse(null);
	}

	private static LocalDate due(Task task, LocalDate date, LocalDate today) {
		LocalDate due = date.minusDays(task.daysAhead());
		return due.isBefore(today) ? today : due;
	}

	/** "Gift ordered: Ava Stone's birthday, Jan 5" */
	private static String text(Task task, Celebration c) {
		String what = CelebrationService.BIRTHDAY.equals(c.kind()) ? "birthday" : c.years() + "-year work anniversary";
		String name = c.name().length() > 120 ? c.name().substring(0, 120) : c.name();
		return task.label() + ": " + name + "'s " + what + ", " + c.date().format(DAY);
	}
}
