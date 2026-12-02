package com.grove.Controller;

import java.util.List;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.MyVisitsService;
import com.grove.Service.MyVisitsService.Match;
import com.grove.Service.MyVisitsService.MyVisits;
import com.grove.Service.SessionService;

/** An owner's own visits as a client, from Salon Ultimate. Owners only, and each sees only her own. */
@RestController
public class MyVisitsController {

	public record Choice(Long clientId, String name) {}

	private final MyVisitsService visits;
	private final SessionService sessions;

	public MyVisitsController(MyVisitsService visits, SessionService sessions) {
		this.visits = visits;
		this.sessions = sessions;
	}

	@GetMapping("/api/owner/my-visits")
	public MyVisits mine(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam(defaultValue = "false") boolean refresh) {
		return visits.mine(sessions.requireOwner(token), refresh);
	}

	/** Salon Ultimate clients by name, when the one found isn't her. */
	@GetMapping("/api/owner/my-visits/search")
	public List<Match> search(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam String name) {
		sessions.requireOwner(token);
		return visits.search(name);
	}

	@PutMapping("/api/owner/my-visits/client")
	public MyVisits choose(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestBody Choice body) {
		return visits.choose(sessions.requireOwner(token), body.clientId(), body.name());
	}
}
