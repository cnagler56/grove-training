package com.grove.Controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.SessionService;
import com.grove.Service.TeamGuessService;
import com.grove.Service.TeamGuessService.AnswerInput;
import com.grove.Service.TeamGuessService.GuessForm;
import com.grove.Service.TeamGuessService.GuessInput;
import com.grove.Service.TeamGuessService.GuessResults;

/** The team's guesses about who leads the year, and (owners) how they did. */
@RestController
@RequestMapping("/api/team-guesses")
public class TeamGuessController {

	private final TeamGuessService guesses;
	private final SessionService sessions;

	public TeamGuessController(TeamGuessService guesses, SessionService sessions) {
		this.guesses = guesses;
		this.sessions = sessions;
	}

	@GetMapping
	public GuessForm form(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return guesses.form(sessions.requireUser(token));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void save(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token, @RequestBody GuessInput input) {
		guesses.save(sessions.requireUser(token), input);
	}

	@GetMapping("/results")
	public GuessResults results(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return guesses.results(sessions.requireUser(token));
	}

	@PutMapping("/answer")
	public GuessResults answer(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token, @RequestBody AnswerInput input) {
		return guesses.answer(sessions.requireUser(token), input);
	}
}
