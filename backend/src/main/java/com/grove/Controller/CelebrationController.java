package com.grove.Controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Domain.Dtos.Celebration;
import com.grove.Domain.Dtos.Celebrations;
import com.grove.Service.CelebrationService;
import com.grove.Service.SessionService;

/** Birthdays and work anniversaries for the Home page and the calendar. */
@RestController
public class CelebrationController {

	private final CelebrationService celebrations;
	private final SessionService sessions;

	public CelebrationController(CelebrationService celebrations, SessionService sessions) {
		this.celebrations = celebrations;
		this.sessions = sessions;
	}

	@GetMapping("/api/celebrations")
	public Celebrations celebrations(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return celebrations.forViewer(sessions.requireUser(token));
	}

	/** The ones between two dates, for the calendar (managers and up). */
	@GetMapping("/api/celebrations/calendar")
	public List<Celebration> calendar(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam LocalDate from, @RequestParam LocalDate to) {
		return celebrations.calendar(sessions.requireUser(token), from, to);
	}
}
