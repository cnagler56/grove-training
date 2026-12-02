package com.grove.Controller;

import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Domain.HomeContent;
import com.grove.Service.SessionService;
import com.grove.Service.SiteContentService;

/** The public home page's prices, hours and wording: anyone can read them, owners edit them. */
@RestController
public class SiteContentController {

	private final SiteContentService content;
	private final SessionService sessions;

	public SiteContentController(SiteContentService content, SessionService sessions) {
		this.content = content;
		this.sessions = sessions;
	}

	/** Public, no sign-in: the home page and staff pages read the hours from here. */
	@GetMapping("/api/site-content/home")
	public HomeContent home() {
		return content.home();
	}

	@PutMapping("/api/owner/site-content/home")
	public HomeContent saveHome(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token,
			@RequestBody HomeContent body) {
		return content.saveHome(body, sessions.requireOwner(token));
	}
}
