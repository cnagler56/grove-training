package com.grove.Controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Service.CallInService;
import com.grove.Service.CallInService.CallInInput;
import com.grove.Service.CallInService.CallInView;
import com.grove.Service.CallInService.CallIns;
import com.grove.Service.SessionService;

/** The Call ins tab and each person's call ins on their Employee info profile. The owner decides who can use it. */
@RestController
@RequestMapping("/api/call-ins")
public class CallInController {

	private final CallInService callIns;
	private final SessionService sessions;

	public CallInController(CallInService callIns, SessionService sessions) {
		this.callIns = callIns;
		this.sessions = sessions;
	}

	/** Everyone's call ins, newest first, or one person's with {@code userId}. */
	@GetMapping
	public CallIns list(@RequestParam(required = false) Long userId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return callIns.list(sessions.requireUser(token), userId);
	}

	@PostMapping
	public ResponseEntity<CallInView> add(@RequestBody CallInInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return ResponseEntity.status(HttpStatus.CREATED).body(callIns.add(sessions.requireUser(token), body));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		callIns.delete(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}
}
