package com.grove.Controller;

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

import com.grove.Service.ConversationService;
import com.grove.Service.ConversationService.ConversationInput;
import com.grove.Service.ConversationService.ConversationView;
import com.grove.Service.ConversationService.Conversations;
import com.grove.Service.SessionService;

/** The Conversations page. The owner decides who can use it, and no one sees one about themselves. */
@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

	private final ConversationService conversations;
	private final SessionService sessions;

	public ConversationController(ConversationService conversations, SessionService sessions) {
		this.conversations = conversations;
		this.sessions = sessions;
	}

	@GetMapping
	public Conversations list(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return conversations.list(sessions.requireUser(token));
	}

	@PostMapping
	public ResponseEntity<ConversationView> add(@RequestBody ConversationInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return ResponseEntity.status(HttpStatus.CREATED).body(conversations.add(sessions.requireUser(token), body));
	}

	@PutMapping("/{id}")
	public ConversationView change(@PathVariable Long id, @RequestBody ConversationInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return conversations.change(sessions.requireUser(token), id, body);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		conversations.delete(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}
}
