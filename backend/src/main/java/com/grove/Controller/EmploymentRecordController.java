package com.grove.Controller;

import java.util.List;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.EmploymentRecordService;
import com.grove.Service.EmploymentRecordService.DisciplineInput;
import com.grove.Service.EmploymentRecordService.FormerView;
import com.grove.Service.EmploymentRecordService.Records;
import com.grove.Service.EmploymentRecordService.TerminationInput;
import com.grove.Service.SessionService;

/** Termination details and the discipline log, on Employee info profiles. The owner decides who can use them. */
@RestController
@RequestMapping("/api/employment-records")
public class EmploymentRecordController {

	private final EmploymentRecordService records;
	private final SessionService sessions;

	public EmploymentRecordController(EmploymentRecordService records, SessionService sessions) {
		this.records = records;
		this.sessions = sessions;
	}

	@GetMapping("/former")
	public List<FormerView> former(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return records.former(sessions.requireUser(token));
	}

	@GetMapping("/{userId}")
	public Records get(@PathVariable Long userId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return records.records(sessions.requireUser(token), userId);
	}

	/** Also disables the account if it still works. */
	@PutMapping("/{userId}/termination")
	public Records terminate(@PathVariable Long userId, @RequestBody TerminationInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return records.terminate(sessions.requireUser(token), userId, body);
	}

	@PostMapping("/{userId}/discipline")
	public Records addDiscipline(@PathVariable Long userId, @RequestBody DisciplineInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return records.addDiscipline(sessions.requireUser(token), userId, body);
	}

	@DeleteMapping("/{userId}/discipline/{id}")
	public Records deleteDiscipline(@PathVariable Long userId, @PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return records.deleteDiscipline(sessions.requireUser(token), userId, id);
	}
}
