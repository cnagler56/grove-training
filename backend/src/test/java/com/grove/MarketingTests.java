package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.MarketingItemRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;

/** Marketing on the calendar: who sees it, who adds it, and what's refused. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MarketingTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired MarketingItemRepository items;
	@Autowired AppSettingRepository settings;
	@MockBean JavaMailSender mailSender;

	private final ObjectMapper json = new ObjectMapper();
	private Cookie owner;
	private Cookie manager;
	private Cookie stylist;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person");
		manager = signUp("max@grove.test", "Max", "Hart");
		stylist = signUp("ava@grove.test", "Ava", "Stone");
		setRole("max@grove.test", Role.MANAGER);
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void ownerAddsAnAdAndManagersSeeItButStylistsDont() throws Exception {
		long id = idOf(save(owner, post("/api/marketing"), "Valpak mailer", "2026-12-03", "2026-12-20", "$5 off any haircut\nFree bang trim", "violet")
			.andExpect(status().isCreated()));

		// A month view that only overlaps the end of the ad still finds it.
		mvc.perform(get("/api/marketing").param("from", "2026-12-15").param("to", "2027-01-15").cookie(manager))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].medium").value("Valpak mailer"))
			.andExpect(jsonPath("$[0].offers").value(containsString("Free bang trim")))
			.andExpect(jsonPath("$[0].color").value("violet"));
		mvc.perform(get("/api/marketing").param("from", "2026-12-21").param("to", "2027-01-31").cookie(manager))
			.andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/marketing").param("from", "2026-12-01").param("to", "2026-12-31").cookie(stylist))
			.andExpect(status().isForbidden());
		mvc.perform(get("/api/me/permissions").cookie(manager))
			.andExpect(jsonPath("$.viewMarketing").value(true))
			.andExpect(jsonPath("$.manageMarketing").value(false));

		save(owner, put("/api/marketing/" + id), "Valpak mailer", "2026-12-03", "2026-12-24", "$5 off any haircut", "teal")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.endDate").value("2026-12-24"));
		mvc.perform(delete("/api/marketing/" + id).cookie(owner)).andExpect(status().isNoContent());
		assertThat(items.count()).isZero();
	}

	@Test
	void addingIsOwnerOnlyUntilSettingsAllowIt() throws Exception {
		save(manager, post("/api/marketing"), "Radio", "2026-12-01", "2026-12-07", "", "amber").andExpect(status().isForbidden());

		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"roles\":{\"MANAGE_MARKETING\":[\"MANAGER\"],\"VIEW_MARKETING\":[]}}"))
			.andExpect(status().isOk());

		// Adding includes seeing, even with "see marketing" turned off for managers.
		save(manager, post("/api/marketing"), "Radio", "2026-12-01", "2026-12-07", "", "amber").andExpect(status().isCreated());
		mvc.perform(get("/api/marketing").param("from", "2026-12-01").param("to", "2026-12-31").cookie(manager))
			.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
		mvc.perform(get("/api/me/permissions").cookie(manager)).andExpect(jsonPath("$.viewMarketing").value(true));
	}

	@Test
	void badAdsAreRefused() throws Exception {
		save(owner, post("/api/marketing"), " ", "2026-12-01", "2026-12-07", "", "amber")
			.andExpect(status().isBadRequest()).andExpect(status().reason(containsString("where the ad ran")));
		save(owner, post("/api/marketing"), "Radio", "2026-12-07", "2026-12-01", "", "amber")
			.andExpect(status().isBadRequest()).andExpect(status().reason(containsString("expire before")));
		save(owner, post("/api/marketing"), "Radio", "2026-12-01", "2028-12-01", "", "amber")
			.andExpect(status().isBadRequest()).andExpect(status().reason(containsString("a year at most")));
		save(owner, post("/api/marketing"), "Radio", "2026-12-01", "2026-12-07", "", "plaid")
			.andExpect(status().isBadRequest()).andExpect(status().reason(containsString("colors")));
		assertThat(items.count()).isZero();
	}

	private ResultActions save(Cookie who, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
			String medium, String start, String end, String offers, String color) throws Exception {
		var body = json.createObjectNode().put("medium", medium).put("startDate", start).put("endDate", end)
			.put("offers", offers).put("color", color);
		return mvc.perform(req.cookie(who).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
	}

	private long idOf(ResultActions r) throws Exception {
		return json.readTree(r.andReturn().getResponse().getContentAsString()).get("id").asLong();
	}

	private void clear() {
		items.deleteAll();
		settings.findAll().stream().filter(s -> s.getKey().startsWith("permission.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
	}

	private void setRole(String email, Role role) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		users.save(u);
	}

	private Cookie signUp(String email, String first, String last) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
					+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		assertThat(c).isNotNull();
		return c;
	}
}
