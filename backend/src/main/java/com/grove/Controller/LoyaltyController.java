package com.grove.Controller;

import java.time.LocalDate;
import java.util.List;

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

	/** Names, phone numbers and visits of one client: a switch of its own, on top of the tab's. */
	private void allowClients(String token) {
		allow(token);
		perms.require(sessions.requireUser(token), Permission.LOOK_UP_CLIENTS, "You don't have access to look up clients");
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
		allowClients(token);
		return loyalty.client(phone);
	}

	/** Salon Ultimate clients whose name or phone starts with {@code q}. */
	@GetMapping("/search")
	public List<com.grove.Service.SalonClients.Match> search(@RequestParam String q,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allowClients(token);
		return loyalty.search(q);
	}

	/** Check-ins by stylist over a range of days. */
	@GetMapping("/stylists")
	public LoyaltyService.Stylists stylists(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.stylists(from, to);
	}

	@GetMapping("/coupons")
	public LoyaltyService.Coupons coupons(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.coupons(from, to);
	}

	/** Texts sent over a range of days, by campaign, followed to the kiosk. */
	@GetMapping("/campaigns")
	public LoyaltyService.Campaigns campaigns(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.campaigns(from, to);
	}

	@GetMapping("/text-list")
	public LoyaltyService.TextList textList(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		allow(token);
		return loyalty.textList();
	}
}
