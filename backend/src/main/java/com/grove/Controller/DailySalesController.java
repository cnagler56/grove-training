package com.grove.Controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Domain.Dtos.DailySalesView;
import com.grove.Domain.Permission;
import com.grove.Service.DailySalesService;
import com.grove.Service.SalesHistoryService;
import com.grove.Service.PermissionService;
import com.grove.Service.SessionService;

/** The owner's daily business card on Home. */
@RestController
public class DailySalesController {

	private final DailySalesService dailySales;
	private final SalesHistoryService history;
	private final SessionService sessions;
	private final PermissionService perms;

	public DailySalesController(DailySalesService dailySales, SalesHistoryService history, SessionService sessions,
			PermissionService perms) {
		this.dailySales = dailySales;
		this.history = history;
		this.sessions = sessions;
		this.perms = perms;
	}

	/** Which owners get the daily sales summary notification (Settings). */
	@GetMapping("/api/owner/daily-sales/recipients")
	public List<DailySalesService.SummaryRecipient> recipients(
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireOwner(token);
		return dailySales.recipients();
	}

	@PutMapping("/api/owner/daily-sales/recipients")
	public List<DailySalesService.SummaryRecipient> setRecipient(
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestBody DailySalesService.SummaryRecipientInput body) {
		sessions.requireOwner(token);
		return dailySales.setRecipient(body == null ? null : body.userId(), body != null && body.on());
	}

	/** The ten highest sales days on record, for the roles the owner picks on Settings. */
	@GetMapping("/api/owner/best-days")
	public SalesHistoryService.BestDays bestDays(
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		perms.require(sessions.requireUser(token), Permission.VIEW_BEST_DAYS, "You don't have access to the Top 10 days");
		return history.bestDays();
	}

	@GetMapping("/api/owner/daily-sales")
	public DailySalesView dailySales(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireOwner(token);
		return dailySales.view();
	}

	/** Try again on a day that didn't come in, e.g. after a late timecard is closed. */
	@PostMapping("/api/owner/daily-sales/{date}/retry")
	public DailySalesView retry(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable LocalDate date) {
		sessions.requireOwner(token);
		return dailySales.retry(date);
	}
}
