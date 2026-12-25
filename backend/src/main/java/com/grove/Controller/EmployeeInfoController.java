package com.grove.Controller;

import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Domain.User;
import com.grove.Service.EmployeeInfoService;
import com.grove.Service.EmployeeInfoService.Hired;
import com.grove.Service.EmployeeInfoService.Info;
import com.grove.Service.EmployeeInfoService.Invite;
import com.grove.Service.EmployeeInfoService.Invited;
import com.grove.Service.EmployeeInfoService.NewHire;
import com.grove.Service.EmployeeInfoService.People;
import com.grove.Service.EmployeeInfoService.SaveInput;
import com.grove.Service.EmployeeInfoService.Section;
import com.grove.Service.SessionService;

/** Onboarding: your own information, and (for people the owner allows) everyone else's. */
@RestController
@RequestMapping("/api/employee-info")
public class EmployeeInfoController {

	public record InviteToken(String token, String password) {}
	public record Sign(String name, String version) {}
	public record AdpDone(boolean done) {}
	public record AdpLink(String link) {}
	public record Reinvite(boolean email) {}

	private final EmployeeInfoService info;
	private final SessionService sessions;
	private final AuthenticationController auth;

	public EmployeeInfoController(EmployeeInfoService info, SessionService sessions, AuthenticationController auth) {
		this.info = info;
		this.sessions = sessions;
		this.auth = auth;
	}

	/** Nothing here may be kept in a browser's cache. */
	@ModelAttribute
	void noStore(HttpServletResponse res) {
		res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
	}

	// ---- The private link (no sign-in) ----

	@PostMapping("/invite/check")
	public Invited check(@RequestBody InviteToken body) {
		return info.checkInvite(body.token());
	}

	/** Sets their password and signs them in. */
	@PostMapping("/invite/accept")
	public void accept(@RequestBody InviteToken body, HttpServletResponse res) {
		User user = info.acceptInvite(body.token(), body.password());
		res.addHeader(HttpHeaders.SET_COOKIE, auth.sessionCookie(user.getUserId()));
	}

	// ---- Your own ----

	@GetMapping("/me")
	public Info mine(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.mine(sessions.requireUser(token));
	}

	@PutMapping("/me/{section}")
	public Info saveMine(@PathVariable Section section, @RequestBody SaveInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.saveMine(sessions.requireUser(token), section, body);
	}

	@PostMapping("/me/sign")
	public Info sign(@RequestBody Sign body, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.sign(sessions.requireUser(token), body.name(), body.version());
	}

	/** They found the email ADP sent them. */
	@PostMapping("/me/adp-got")
	public Info adpGot(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.adpGot(sessions.requireUser(token));
	}

	/** They finished (or haven't, after all) their setup on ADP's site. */
	@PutMapping("/me/adp")
	public Info adpDone(@RequestBody AdpDone body, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.adpDone(sessions.requireUser(token), body.done());
	}

	// ---- Everyone else's ----

	@GetMapping("/people")
	public People people(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.people(sessions.requireUser(token));
	}

	@GetMapping("/people/{id}")
	public Info get(@PathVariable Long id, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.get(sessions.requireUser(token), id);
	}

	/** Managers and up add new hires, in roles below their own. Only an owner's hiring terms are kept. */
	@PostMapping("/hire")
	public Hired hire(@RequestBody NewHire body, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.hire(sessions.requireAdmin(token), body);
	}

	@PostMapping("/people/{id}/invite")
	public Invite reinvite(@PathVariable Long id, @RequestBody Reinvite body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.reinvite(sessions.requireAdmin(token), id, body.email());
	}

	// Owners only from here down.

	@PostMapping("/ask-everyone")
	public Map<String, Integer> askEveryone(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		sessions.requireOwner(token);
		return Map.of("asked", info.askEveryone());
	}

	@PutMapping("/people/{id}/{section}")
	public Info save(@PathVariable Long id, @PathVariable Section section, @RequestBody SaveInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.save(sessions.requireOwner(token), id, section, body);
	}

	@PostMapping("/people/{id}/ask")
	public Info ask(@PathVariable Long id, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.ask(sessions.requireOwner(token), id);
	}

	@PostMapping("/people/{id}/send-terms")
	public Info sendTerms(@PathVariable Long id, @CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.sendTerms(sessions.requireOwner(token), id);
	}

	/** The owner sent their invite from ADP (or didn't, after all). */
	@PutMapping("/people/{id}/adp-sent")
	public Info adpSent(@PathVariable Long id, @RequestBody AdpDone body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.adpSent(sessions.requireOwner(token), id, body.done());
	}

	/** The link ADP gave the owner for this person. Blank removes it. */
	@PutMapping("/people/{id}/adp-link")
	public Info adpLink(@PathVariable Long id, @RequestBody AdpLink body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.adpLink(sessions.requireOwner(token), id, body.link());
	}

	@PutMapping("/people/{id}/adp-done")
	public Info adpDone(@PathVariable Long id, @RequestBody AdpDone body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return info.adpDone(sessions.requireOwner(token), id, body.done());
	}
}
