package com.grove.Controller;

import java.time.LocalDate;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.PayrollCostService;
import com.grove.Service.SessionService;

/** Payroll cost against sales (Numbers menu). Owners only. */
@RestController
public class PayrollCostController {

	private final PayrollCostService costs;
	private final SessionService sessions;

	public PayrollCostController(PayrollCostService costs, SessionService sessions) {
		this.costs = costs;
		this.sessions = sessions;
	}

	@GetMapping("/api/owner/payroll-costs")
	public PayrollCostService.CostView view(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireOwner(token);
		return costs.view();
	}

	@PutMapping("/api/owner/payroll-costs")
	public PayrollCostService.CostView save(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestBody PayrollCostService.CostInput body) {
		sessions.requireOwner(token);
		return costs.save(body);
	}

	@DeleteMapping("/api/owner/payroll-costs/{checkDate}")
	public PayrollCostService.CostView remove(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@PathVariable LocalDate checkDate) {
		sessions.requireOwner(token);
		return costs.remove(checkDate);
	}
}
