package com.grove.Controller;

import java.time.LocalDate;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Domain.Permission;
import com.grove.Service.LoyaltyService;
import com.grove.Service.PermissionService;
import com.grove.Service.SessionService;

/** iVision numbers: the Home check-in rate card and the Loyalty tab. The owner decides who sees them. */
@RestController
@RequestMapping("/api/loyalty")
public class LoyaltyController {

	private final LoyaltyService loyalty;
	private final SessionService sessions;
	private final PermissionService perms;

	public LoyaltyController(LoyaltyService loyalty, SessionService sessions, PermissionService perms) {
		this.loyalty = loyalty;
		this.sessions = sessions;
		this.perms = perms;
	}

	private void allow(String token) {
		perms.require(sessions.requireUser(token), Permission.VIEW_LOYALTY, "You don't have access to loyalty numbers");
	}

	@GetMapping("/home")
	public LoyaltyService.Home home(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.home();
	}

	/** One client's kiosk visits, by phone number. */
	@GetMapping("/client")
	public LoyaltyService.Client client(@RequestParam String phone,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.client(phone);
	}

	@GetMapping("/coupons")
	public LoyaltyService.Coupons coupons(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.coupons(from, to);
	}

	@GetMapping("/text-list")
	public LoyaltyService.TextList textList(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.textList();
	}
}
