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

import com.grove.Service.ChallengeService;
import com.grove.Service.ChallengeService.AnswerInput;
import com.grove.Service.ChallengeService.ChallengeInput;
import com.grove.Service.ChallengeService.ChallengeView;
import com.grove.Service.ChallengeService.Challenges;
import com.grove.Service.SessionService;

/** The Challenge page: people take each other on, and only those in it (and managers and up) see the numbers. */
@RestController
@RequestMapping("/api/challenges")
public class ChallengeController {

	private final ChallengeService challenges;
	private final SessionService sessions;

	public ChallengeController(ChallengeService challenges, SessionService sessions) {
		this.challenges = challenges;
		this.sessions = sessions;
	}

	@GetMapping
	public Challenges list(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return challenges.list(sessions.requireUser(token));
	}

	@PostMapping
	public ResponseEntity<ChallengeView> add(@RequestBody ChallengeInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return ResponseEntity.status(HttpStatus.CREATED).body(challenges.create(sessions.requireUser(token), body));
	}

	@PutMapping("/{id}")
	public ChallengeView answer(@PathVariable Long id, @RequestBody AnswerInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return challenges.answer(sessions.requireUser(token), id, body);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> cancel(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		challenges.cancel(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}
}
