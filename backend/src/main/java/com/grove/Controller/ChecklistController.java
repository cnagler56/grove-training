package com.grove.Controller;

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

import com.grove.Service.ChecklistService;
import com.grove.Service.ChecklistService.Checklist;
import com.grove.Service.ChecklistService.Checklists;
import com.grove.Service.SessionService;

/** Stylist new hire checklists: managers and up see them and mark what's done. */
@RestController
@RequestMapping("/api/admin/checklists")
public class ChecklistController {

	public record MarkInput(String key, boolean done) {}
	public record NotesInput(String classes, String notes) {}

	private final ChecklistService checklists;
	private final SessionService sessions;

	public ChecklistController(ChecklistService checklists, SessionService sessions) {
		this.checklists = checklists;
		this.sessions = sessions;
	}

	@GetMapping
	public Checklists list(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireAdmin(token);
		return checklists.list();
	}

	@GetMapping("/{userId}")
	public Checklist get(@PathVariable Long userId, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireAdmin(token);
		return checklists.get(userId);
	}

	@PostMapping("/{userId}")
	public Checklist start(@PathVariable Long userId, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireAdmin(token);
		return checklists.start(userId);
	}

	@PutMapping("/{userId}/mark")
	public Checklist mark(@PathVariable Long userId, @RequestBody MarkInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return checklists.mark(sessions.requireAdmin(token), userId, body.key(), body.done());
	}

	@PutMapping("/{userId}/notes")
	public Checklist notes(@PathVariable Long userId, @RequestBody NotesInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireAdmin(token);
		return checklists.write(userId, body.classes(), body.notes());
	}

	@DeleteMapping("/{userId}")
	public ResponseEntity<Void> remove(@PathVariable Long userId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireAdmin(token);
		checklists.remove(userId);
		return ResponseEntity.noContent().build();
	}
}
