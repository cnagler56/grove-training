package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.grove.Domain.EmployeeInfo;
import com.grove.Domain.Role;
import com.grove.Repository.ChecklistMarkRepository;
import com.grove.Repository.EmployeeInfoRepository;
import com.grove.Repository.NewHireChecklistRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;

/** Stylist new hire checklists: who can mark them, and onboarding checking off its own items. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChecklistTests {

	private static final String API = "/api/admin/checklists";

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired EmployeeInfoRepository infos;
	@Autowired NewHireChecklistRepository checklists;
	@Autowired ChecklistMarkRepository marks;
	@MockBean JavaMailSender mailSender;

	private Cookie owner;
	private Cookie max;
	private Cookie lou;
	private Cookie ava;
	private long avaId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", Role.OWNER);
		max = signUp("max@grove.test", "Max", Role.MANAGER);
		lou = signUp("lou@grove.test", "Lou", Role.LEAD);
		ava = signUp("ava@grove.test", "Ava", Role.STYLIST);
		avaId = id("ava@grove.test");
	}

	@AfterEach
	void tearDown() { clear(); }

	@Test
	void managersAndUpMarkWhatsDoneAndNobodyBelow() throws Exception {
		String one = API + "/" + avaId;
		for (Cookie c : new Cookie[] {lou, ava}) {
			send(get(API), c, null).andExpect(status().isForbidden());
			send(get(one), c, null).andExpect(status().isForbidden());
			send(post(one), c, null).andExpect(status().isForbidden());
			mark(c, "paper.i9", true).andExpect(status().isForbidden());
		}
		mark(max, "paper.i9", true).andExpect(status().isBadRequest()); // not started
		send(get(API), max, null).andExpect(jsonPath("$.notStarted[*].name").value(org.hamcrest.Matchers.contains("Ava Person", "Lou Person")));
		send(post(one), max, null).andExpect(jsonPath("$.started").value(true)).andExpect(jsonPath("$.done").value(0));

		mark(max, "paper.i9", true).andExpect(jsonPath("$.marks['paper.i9'].by").value("Max Person"));
		mark(owner, "paper.i9", true).andExpect(jsonPath("$.marks['paper.i9'].by").value("Max Person")).andExpect(jsonPath("$.done").value(1));
		mark(owner, "cut.fade:training", true).andExpect(jsonPath("$.done").value(2));
		mark(owner, "cut.fade", true).andExpect(status().isBadRequest()); // a service has four boxes, not one
		mark(owner, "nope", true).andExpect(status().isBadRequest());
		mark(owner, "paper.i9", false).andExpect(jsonPath("$.done").value(1)).andExpect(jsonPath("$.marks['paper.i9']").doesNotExist());

		send(put(one + "/notes"), max, "{\"classes\":\"Color class\",\"notes\":\" Doing great \"}").andExpect(jsonPath("$.notes").value("Doing great"));
		send(delete(one), max, null).andExpect(status().isBadRequest()); // not empty
		send(get(API), max, null).andExpect(jsonPath("$.started[0].done").value(1));

		mvc.perform(delete("/api/admin/team/" + avaId).cookie(owner)).andExpect(status().isNoContent());
		assertThat(checklists.count()).isZero();
		assertThat(marks.count()).isZero();
	}

	@Test
	void whatOnboardingFinishesIsCheckedByItself() throws Exception {
		send(post(API + "/" + avaId), max, null);
		EmployeeInfo info = new EmployeeInfo(avaId);
		info.setPersonalDoneAt(LocalDateTime.now());
		info.setTermsSentAt(LocalDateTime.now().minusDays(1));
		infos.save(info);
		send(get(API + "/" + avaId), max, null).andExpect(jsonPath("$.done").value(0)); // emergency contact and signature to go
		info.setEmergencyDoneAt(LocalDateTime.now());
		info.setFavoritesDoneAt(LocalDateTime.now());
		infos.save(info);
		send(get(API + "/" + avaId), max, null).andExpect(jsonPath("$.done").value(1))
			.andExpect(jsonPath("$.marks['paper.favorites'].auto").value(true));
		info.setSignedAt(LocalDateTime.now());
		infos.save(info);
		send(get(API + "/" + avaId), max, null).andExpect(jsonPath("$.done").value(2))
			.andExpect(jsonPath("$.marks['paper.personalInfo'].auto").value(true));
		send(get(API), max, null).andExpect(jsonPath("$.started[0].done").value(2));
		mark(max, "paper.favorites", false).andExpect(status().isBadRequest());
	}

	@Test
	void aNewStylistStartsWithOneAndAReceptionistDoesnt() throws Exception {
		for (String role : new String[] {"STYLIST", "RECEPTIONIST"}) {
			send(post("/api/employee-info/hire"), owner, "{\"employee\":{\"firstName\":\"" + role + "\",\"email\":\"" + role + "@grove.test\","
				+ "\"hireDate\":\"2026-12-28\",\"role\":\"" + role + "\"},\"hiring\":{\"position\":\"x\",\"payRate\":\"16\"}}").andExpect(status().isOk());
		}
		long stylist = id("stylist@grove.test");
		send(get(API), max, null).andExpect(jsonPath("$.started.length()").value(1)).andExpect(jsonPath("$.started[0].userId").value(stylist))
			.andExpect(jsonPath("$.notStarted[*].name").value(not(hasItem("RECEPTIONIST"))));
		send(post(API + "/" + id("receptionist@grove.test")), max, null).andExpect(status().isBadRequest());
		send(delete(API + "/" + stylist), max, null).andExpect(status().isNoContent()); // still empty
	}

	private ResultActions mark(Cookie who, String key, boolean done) throws Exception {
		return send(put(API + "/" + avaId + "/mark"), who, "{\"key\":\"" + key + "\",\"done\":" + done + "}");
	}

	private ResultActions send(MockHttpServletRequestBuilder req, Cookie who, String body) throws Exception {
		req.cookie(who);
		if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
		return mvc.perform(req);
	}

	private long id(String email) { return users.findByEmail(email).orElseThrow().getUserId(); }

	private void clear() {
		marks.deleteAll();
		checklists.deleteAll();
		infos.deleteAll();
		sessions.deleteAll();
		users.deleteAll();
	}

	private Cookie signUp(String email, String first, Role role) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\"" + first + "\",\"lastName\":\"Person\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		users.save(u);
		return c;
	}
}
