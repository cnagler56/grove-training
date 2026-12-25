package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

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

import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Repository.EmployeeMeetingRepository;
import com.grove.Repository.MeetingAssignmentRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SalonUltimateClient;
import com.grove.Service.SessionService;

/** Haircut times on the Meetings page: real minutes next to the booked minutes, from Salon Ultimate. Made-up names only. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HaircutTimesTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired MeetingAssignmentRepository assignments;
	@Autowired EmployeeMeetingRepository meetings;
	@Autowired UserNotificationRepository inbox;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	/** The report's layout: a row of stylist links, then a row per service; blank where they did none. */
	private static final String REPORT = "<table>"
		+ "<tr><td><span></span></td>"
		+ "<td><span><a onclick=\"displayEmployee(501); return false\">Ava Stone</a></span></td>"
		+ "<td><span><a onclick=\"displayEmployee(502); return false\">Bo Reed</a></span></td>"
		+ "<td><span>Average</span></td></tr>"
		+ "<tr class=\"odd\"><td><span>Beard Trim</span></td><td><span><a>9</a></span></td><td><span><a></a></span></td><td><span>9</span></td></tr>"
		+ "<tr class=\"odd\"><td><span>Men&#039;s Cut</span></td><td><span><a onclick=\"displayServiceTimes(1,2)\">22</a></span></td>"
		+ "<td><span><a>18</a></span></td><td><span>20</span></td></tr>"
		+ "<tr><td><span>Women&#039;s Cut</span></td><td><span><a>31</a></span></td><td><span><a></a></span></td><td><span>31</span></td></tr>"
		+ "</table>";
	/** Ava's Services tab: the salon books 25 and 30 minutes; her own women's cut time is 35. */
	private static final String AVA_SERVICES = "{\"response\":{\"services\":["
		+ "{\"serviceId\":10,\"name\":\"Men's Cut\",\"duration\":1500},"
		+ "{\"serviceId\":11,\"name\":\"Women's Cut\",\"duration\":1800}],"
		+ "\"overrides\":[{\"serviceId\":10,\"duration\":null},{\"serviceId\":11,\"duration\":2100}]}}";
	private static final String CY_SERVICES = "{\"response\":{\"services\":["
		+ "{\"serviceId\":10,\"name\":\"Men's Cut\",\"duration\":1500},"
		+ "{\"serviceId\":11,\"name\":\"Women's Cut\",\"duration\":1800}],\"overrides\":[]}}";

	private final LocalDate today = LocalDate.now(ZoneId.of("America/Chicago"));
	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie mia;
	private Cookie ava;
	private long maxId;
	private long avaId;
	private long cyId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person");
		gm = signUp("gia@grove.test", "Gia", "Ray");
		max = signUp("max@grove.test", "Max", "Hart");
		mia = signUp("mia@grove.test", "Mia", "Lane");
		ava = signUp("ava@grove.test", "Ava", "Stone");
		signUp("cy@grove.test", "Cy", "Park");
		setRole("owner@grove.test", Role.OWNER, null);
		setRole("gia@grove.test", Role.GENERAL_MANAGER, null);
		maxId = setRole("max@grove.test", Role.MANAGER, null);
		setRole("mia@grove.test", Role.MANAGER, null);
		avaId = setRole("ava@grove.test", Role.STYLIST, "Ava Stone");
		cyId = setRole("cy@grove.test", Role.STYLIST, null);
		when(salonUltimate.isConfigured()).thenReturn(true);
		when(salonUltimate.serviceEfficiency(any(), any())).thenReturn(REPORT);
		when(salonUltimate.employeeServices(anyLong())).thenAnswer(inv -> (long) inv.getArgument(0) == 501 ? AVA_SERVICES : CY_SERVICES);
		when(salonUltimate.employeeList()).thenReturn("{\"response\":[{\"id\":501,\"fullName\":\"Ava Stone\"},{\"id\":503,\"fullName\":\"Cy Park\"}]}");
		mvc.perform(post("/api/meetings/assignments").cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"managerId\":" + maxId + ",\"frequency\":\"MONTHLY\",\"firstDue\":null,\"employeeIds\":[" + avaId + "," + cyId + "]}"))
			.andExpect(status().isCreated());
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void onlyTheManagerTheyMeetWithSeesThem() throws Exception {
		mvc.perform(get("/api/meetings/employees/" + avaId + "/haircut-times")).andExpect(status().isUnauthorized());
		for (Cookie who : List.of(owner, gm, mia, ava)) times(who, avaId).andExpect(status().isForbidden());
		times(max, avaId).andExpect(status().isOk());
	}

	@Test
	void realMinutesSitNextToTheTimeBookedForThem() throws Exception {
		times(max, avaId).andExpect(status().isOk())
			.andExpect(jsonPath("$.linked").value(true))
			.andExpect(jsonPath("$.problem").value(nullValue()))
			.andExpect(jsonPath("$.to").value(today.minusDays(1).toString()))
			.andExpect(jsonPath("$.from").value(today.minusDays(30).toString()))
			.andExpect(jsonPath("$.cuts[*].label").value(contains("Men's cut", "Women's cut")))
			.andExpect(jsonPath("$.cuts[*].actual").value(contains(22, 31)))
			// Her own women's cut time wins over the salon's.
			.andExpect(jsonPath("$.cuts[*].set").value(contains(25, 35)));
	}

	@Test
	void aStylistWithNoCutsLatelyStillShowsTheirBookedTime() throws Exception {
		User cy = users.findById(cyId).orElseThrow();
		cy.setSalonUltimateName("Cy  Park");
		users.save(cy);
		times(max, cyId).andExpect(status().isOk())
			.andExpect(jsonPath("$.cuts[0].actual").value(nullValue()))
			.andExpect(jsonPath("$.cuts[*].set").value(contains(25, 30)));
	}

	@Test
	void anUnmatchedAccountOrAFailedPullSaysSo() throws Exception {
		times(max, cyId).andExpect(jsonPath("$.linked").value(false)).andExpect(jsonPath("$.cuts").isEmpty());
		// Set times failing still shows the averages, and says why the set times are blank.
		when(salonUltimate.employeeServices(anyLong())).thenThrow(new java.io.IOException("Salon Ultimate answered 500"));
		times(max, avaId).andExpect(status().isOk())
			.andExpect(jsonPath("$.problem").value(nullValue()))
			.andExpect(jsonPath("$.cuts[*].actual").value(contains(22, 31)))
			.andExpect(jsonPath("$.cuts[0].set").value(nullValue()))
			.andExpect(jsonPath("$.setProblem").value(org.hamcrest.Matchers.containsString("answered 500")));
	}

	private ResultActions times(Cookie who, long employeeId) throws Exception {
		return mvc.perform(get("/api/meetings/employees/" + employeeId + "/haircut-times").cookie(who));
	}

	private long setRole(String email, Role role, String salonUltimateName) {
		User u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		u.setSalonUltimateName(salonUltimateName);
		return users.save(u).getUserId();
	}

	private void clear() {
		meetings.deleteAll();
		assignments.deleteAll();
		inbox.deleteAll();
		sessions.deleteAll();
		users.deleteAll();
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
