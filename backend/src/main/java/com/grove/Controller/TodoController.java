package com.grove.Controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.CelebrationTodoService;
import com.grove.Service.SessionService;
import com.grove.Service.TodoService;
import com.grove.Service.TodoService.AssignOptions;
import com.grove.Service.TodoService.AssignRequest;
import com.grove.Service.TodoService.Person;
import com.grove.Service.TodoService.TodoView;
import com.grove.Service.TodoService.TransferView;

/** The To-do tab: assigning checklist items, and checking off your own. */
@RestController
@RequestMapping("/api/todos")
public class TodoController {

	private final TodoService todos;
	private final CelebrationTodoService celebrationTodos;
	private final SessionService sessions;

	public record PersonRequest(Long userId) {}

	/** {@code person} is null until an owner picks someone. */
	public record CelebrationSetup(Person person) {}

	public TodoController(TodoService todos, CelebrationTodoService celebrationTodos, SessionService sessions) {
		this.todos = todos;
		this.celebrationTodos = celebrationTodos;
		this.sessions = sessions;
	}

	@GetMapping("/mine")
	public List<TodoView> mine(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return todos.mine(sessions.requireUser(token));
	}

	/** Finished to-dos the viewer had or assigned. */
	@GetMapping("/history")
	public TodoService.History history(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return todos.history(sessions.requireUser(token));
	}

	@DeleteMapping("/history/{id}")
	public ResponseEntity<Void> deleteFinished(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id) {
		todos.deleteFinished(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}

	/** Delete everything in one part of the history: MINE, ASSIGNED or CELEBRATIONS. */
	@DeleteMapping("/history")
	public ResponseEntity<Void> deleteAllFinished(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@org.springframework.web.bind.annotation.RequestParam TodoService.HistoryPart part) {
		todos.deleteAllFinished(sessions.requireUser(token), part);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/{id}/done")
	public TodoView done(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id) {
		return todos.setDone(sessions.requireUser(token), id, true);
	}

	@PutMapping("/{id}/not-done")
	public TodoView notDone(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id) {
		return todos.setDone(sessions.requireUser(token), id, false);
	}

	@GetMapping("/assigned")
	public List<TodoView> assigned(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return todos.assignedBy(sessions.requireUser(token));
	}

	@GetMapping("/assign-options")
	public AssignOptions options(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return todos.options(sessions.requireUser(token));
	}

	@PostMapping
	public ResponseEntity<List<TodoView>> assign(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestBody AssignRequest body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(todos.assign(sessions.requireUser(token), body));
	}

	/** Move one to someone else's list. Managers and up; it's recorded. */
	@PutMapping("/{id}/transfer")
	public TodoView transfer(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id, @RequestBody PersonRequest body) {
		return todos.transfer(sessions.requireUser(token), id, body.userId());
	}

	@GetMapping("/transfers")
	public List<TransferView> transfers(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return todos.transfers(sessions.requireUser(token));
	}

	/** Birthday and anniversary to-dos, whoever has them. */
	@GetMapping("/celebrations")
	public List<TodoView> celebrations(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return todos.celebrations(sessions.requireUser(token));
	}

	/** Who new birthday and anniversary to-dos go to. */
	@GetMapping("/celebrations/person")
	public CelebrationSetup celebrationPerson(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireAdmin(token);
		return new CelebrationSetup(celebrationTodos.person());
	}

	@PutMapping("/celebrations/person")
	public CelebrationSetup setCelebrationPerson(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestBody PersonRequest body) {
		return new CelebrationSetup(celebrationTodos.setPerson(sessions.requireUser(token), body.userId()));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> remove(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id) {
		todos.remove(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/items/{id}")
	public ResponseEntity<Void> removeSavedItem(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id) {
		todos.removeSavedItem(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}
}
