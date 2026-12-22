package com.grove.Controller;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.MissedAppointmentService;
import com.grove.Service.SessionService;

/** No-shows and last-minute cancellations from Salon Ultimate (managers and up). */
@RestController
public class MissedController {

	private final MissedAppointmentService missed;
	private final SessionService sessions;

	public MissedController(MissedAppointmentService missed, SessionService sessions) {
		this.missed = missed;
		this.sessions = sessions;
	}

	@GetMapping("/api/missed")
	public MissedAppointmentService.MissedView view(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam(defaultValue = "90") int days) {
		sessions.requireAdmin(token);
		return missed.view(days);
	}

	/** Pull the last few days from Salon Ultimate now. */
	@PostMapping("/api/missed/refresh")
	public MissedAppointmentService.MissedView refresh(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam(defaultValue = "90") int days) {
		sessions.requireAdmin(token);
		missed.refresh();
		return missed.view(days);
	}
}
