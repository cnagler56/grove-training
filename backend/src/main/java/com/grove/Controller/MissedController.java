package com.grove.Controller;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Domain.Permission;
import com.grove.Service.MissedAppointmentService;
import com.grove.Service.PermissionService;
import com.grove.Service.SessionService;

/** No-shows and last-minute cancellations from Salon Ultimate (who sees them is set on the Settings page). */
@RestController
public class MissedController {

	private final MissedAppointmentService missed;
	private final SessionService sessions;
	private final PermissionService perms;

	public MissedController(MissedAppointmentService missed, SessionService sessions, PermissionService perms) {
		this.missed = missed;
		this.sessions = sessions;
		this.perms = perms;
	}

	private void requireAccess(String token) {
		perms.require(sessions.requireUser(token), Permission.VIEW_MISSED, "You don't have access to missed appointments");
	}

	@GetMapping("/api/missed")
	public MissedAppointmentService.MissedView view(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam(defaultValue = "90") int days) {
		requireAccess(token);
		return missed.view(days);
	}

	/** Clients booked today or tomorrow who have missed before (the Home page's tomorrow strip). */
	@GetMapping("/api/missed/booked-soon")
	public java.util.List<MissedAppointmentService.BookedSoon> bookedSoon(
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		requireAccess(token);
		return missed.bookedSoon();
	}

	/** Pull the last few days from Salon Ultimate now. */
	@PostMapping("/api/missed/refresh")
	public MissedAppointmentService.MissedView refresh(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestParam(defaultValue = "90") int days) {
		requireAccess(token);
		missed.refresh();
		return missed.view(days);
	}
}
