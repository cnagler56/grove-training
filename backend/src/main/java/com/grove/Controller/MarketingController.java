package com.grove.Controller;

import java.time.LocalDate;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.MarketingService;
import com.grove.Service.MarketingService.MarketingInput;
import com.grove.Service.MarketingService.MarketingView;
import com.grove.Service.SessionService;

/** Ads on the calendar: seen and added by whoever the owner's Settings allow. */
@RestController
public class MarketingController {

	private final MarketingService marketing;
	private final SessionService sessions;

	public MarketingController(MarketingService marketing, SessionService sessions) {
		this.marketing = marketing;
		this.sessions = sessions;
	}

	@GetMapping("/api/marketing")
	public List<MarketingView> between(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam LocalDate from, @RequestParam LocalDate to) {
		return marketing.between(sessions.requireUser(token), from, to);
	}

	@PostMapping("/api/marketing")
	public ResponseEntity<MarketingView> add(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestBody MarketingInput body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(marketing.add(sessions.requireUser(token), body));
	}

	@PutMapping("/api/marketing/{id}")
	public MarketingView update(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id, @RequestBody MarketingInput body) {
		return marketing.update(sessions.requireUser(token), id, body);
	}

	@DeleteMapping("/api/marketing/{id}")
	public ResponseEntity<Void> delete(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable Long id) {
		marketing.delete(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}
}
