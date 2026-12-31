package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Set;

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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.grove.Domain.NotificationKind;
import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.ScheduleSignOffRepository;
import com.grove.Repository.ScheduleWeekRepository;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.PushService;
import com.grove.Service.ScheduleService;
import com.grove.Service.SessionService;

/** Submit a draft, the other two roles say it looks good or send it back, then an owner or general manager posts it. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScheduleReviewTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired ShiftRepository shifts;
	@Autowired ScheduleWeekRepository weeks;
	@Autowired ScheduleSignOffRepository signOffs;
	@Autowired AppSettingRepository settings;
	@Autowired ScheduleService schedule;
	@MockBean JavaMailSender mailSender;
	@MockBean PushService push;

	private final LocalDate week = ScheduleService.weekStart(LocalDate.now().plusDays(30));
	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie mia;
	private Cookie ava;
	private Cookie lou;
	private Cookie rae;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner", "Owner", "Person", Role.OWNER);
		gm = signUp("gia", "Gia", "Ray", Role.GENERAL_MANAGER);
		max = signUp("max", "Max", "Hart", Role.MANAGER);
		mia = signUp("mia", "Mia", "Lane", Role.MANAGER);
		ava = signUp("ava", "Ava", "Stone", Role.STYLIST);
		lou = signUp("lou", "Lou", "Park", Role.LEAD);
		rae = signUp("rae", "Rae", "Cole", Role.RECEPTIONIST);
		reset(push);
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void aManagersDraftNeedsTheOwnerAndTheGeneralManager() throws Exception {
		save(max, "10:00").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DRAFT"));
		post(owner).andExpect(status().isBadRequest()).andExpect(status().reason(containsString("Submit this draft first")));

		submit(max).andExpect(status().isOk())
			.andExpect(jsonPath("$.state").value("PENDING"))
			.andExpect(jsonPath("$.submittedByName").value("Max Hart"))
			.andExpect(jsonPath("$.reviews[*].role").value(contains("OWNER", "GENERAL_MANAGER")))
			.andExpect(jsonPath("$.canSignOff").value(false))
			.andExpect(jsonPath("$.canSendBack").value(false));
		verify(push).notify(eq(NotificationKind.SCHEDULE), to("owner", "gia"), eq("Schedule to review"), anyString(), anyString());
		see(ava).andExpect(jsonPath("$.shifts.length()").value(0)).andExpect(jsonPath("$.reviews.length()").value(0));

		// One isn't enough, and it isn't a manager's turn: Max stands for managers.
		looksGood(max).andExpect(status().isBadRequest());
		looksGood(mia).andExpect(status().isBadRequest());
		looksGood(gm).andExpect(status().isOk())
			.andExpect(jsonPath("$.reviews[1].signedByName").value("Gia Ray"))
			.andExpect(jsonPath("$.canSignOff").value(false))
			.andExpect(jsonPath("$.canPost").value(false));
		looksGood(gm).andExpect(status().isBadRequest());
		post(gm).andExpect(status().isBadRequest()).andExpect(status().reason(containsString("owner")));
		verify(push, never()).notify(any(), any(), eq("Schedule ready to post"), anyString(), anyString());

		waiting(owner).andExpect(jsonPath("$[0].ready").value(false));
		waiting(gm).andExpect(jsonPath("$.length()").value(0));
		looksGood(owner).andExpect(jsonPath("$.canPost").value(true));
		verify(push).notify(eq(NotificationKind.SCHEDULE), to("gia", "max"), eq("Schedule ready to post"), anyString(), anyString());
		waiting(gm).andExpect(jsonPath("$[0].ready").value(true));
		waiting(max).andExpect(jsonPath("$.length()").value(0));

		// Owners and general managers post; managers don't.
		post(max).andExpect(status().isForbidden());
		post(gm).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("POSTED"));
		see(ava).andExpect(jsonPath("$.shifts.length()").value(1));
		save(max, "11:00").andExpect(status().isForbidden());

		// Taken down unchanged, it can go back up.
		mvc.perform(put(url("/published")).cookie(owner).contentType(MediaType.APPLICATION_JSON).content("{\"published\":false}"))
			.andExpect(jsonPath("$.state").value("PENDING"));
		post(owner).andExpect(status().isOk());
	}

	@Test
	void anyOfTheThreeCanSubmitAndOnePersonSignsForEachRole() throws Exception {
		save(owner, "10:00").andExpect(status().isOk());
		submit(owner).andExpect(jsonPath("$.reviews[*].role").value(contains("GENERAL_MANAGER", "MANAGER")));
		verify(push).notify(eq(NotificationKind.SCHEDULE), to("gia", "max", "mia"), eq("Schedule to review"), anyString(), anyString());
		submit(gm).andExpect(status().isBadRequest());
		looksGood(gm).andExpect(status().isOk());
		looksGood(mia).andExpect(status().isOk());
		looksGood(max).andExpect(status().isBadRequest());
		post(owner).andExpect(status().isOk());

		clearWeek();
		save(gm, "10:00").andExpect(status().isOk());
		submit(gm).andExpect(jsonPath("$.reviews[*].role").value(contains("OWNER", "MANAGER")));
		looksGood(max).andExpect(status().isOk());
		looksGood(owner).andExpect(status().isOk());
		post(gm).andExpect(status().isOk());
	}

	@Test
	void sendingBackNeedsCommentsAndStartsTheReviewsOver() throws Exception {
		save(max, "10:00");
		submit(max);
		looksGood(gm).andExpect(status().isOk());
		sendBack(owner, "  ").andExpect(status().isBadRequest());
		sendBack(max, "Never mind").andExpect(status().isBadRequest());
		sendBack(owner, "Need a closer Monday").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DRAFT"));
		verify(push).notify(eq(NotificationKind.SCHEDULE), to("max"), eq("Schedule sent back"), argThat(m -> m.contains("Need a closer Monday")), anyString());
		see(max).andExpect(jsonPath("$.returnNote").value("Need a closer Monday"))
			.andExpect(jsonPath("$.returnedByName").value("Owner Person"));
		looksGood(owner).andExpect(status().isBadRequest());
		assertThat(signOffs.count()).isZero();

		submit(max).andExpect(jsonPath("$.returnNote").isEmpty())
			.andExpect(jsonPath("$.reviews[1].signedByName").isEmpty());
	}

	@Test
	void changingTheWeekAfterALooksGoodMeansLookingAgain() throws Exception {
		save(max, "10:00");
		submit(max);
		looksGood(gm).andExpect(status().isOk());
		reset(push);
		// Saving the same thing keeps it.
		save(max, "10:00").andExpect(jsonPath("$.reviews[1].signedByName").value("Gia Ray"));
		save(max, "12:00").andExpect(jsonPath("$.state").value("PENDING"))
			.andExpect(jsonPath("$.reviews[1].signedByName").isEmpty());
		verify(push).notify(eq(NotificationKind.SCHEDULE), to("gia"), eq("Schedule changed"), anyString(), anyString());
		looksGood(owner);
		looksGood(gm).andExpect(jsonPath("$.canPost").value(true));
	}

	@Test
	void aReviewedWeekCanPostLaterOnItsOwn() throws Exception {
		LocalDateTime at = LocalDateTime.now(ZoneId.of("America/Chicago")).plusDays(2).withSecond(0).withNano(0);
		save(max, "10:00");
		submit(max);
		postLater(gm, "\"" + at + "\"").andExpect(status().isBadRequest());
		looksGood(gm);
		looksGood(owner);
		postLater(max, "\"" + at + "\"").andExpect(status().isForbidden());
		postLater(ava, "\"" + at + "\"").andExpect(status().isForbidden());
		postLater(gm, "\"" + at.minusDays(3) + "\"").andExpect(status().isBadRequest());
		postLater(gm, "\"" + at + "\"").andExpect(status().isOk())
			.andExpect(jsonPath("$.postAt").value(org.hamcrest.Matchers.startsWith(at.toString())))
			.andExpect(jsonPath("$.postByName").value("Gia Ray"))
			.andExpect(jsonPath("$.state").value("PENDING"));
		waiting(owner).andExpect(jsonPath("$.length()").value(0));
		see(ava).andExpect(jsonPath("$.postAt").isEmpty()).andExpect(jsonPath("$.shifts.length()").value(0));

		postDue(at.minusMinutes(1));
		see(ava).andExpect(jsonPath("$.published").value(false));
		postDue(at);
		see(ava).andExpect(jsonPath("$.published").value(true)).andExpect(jsonPath("$.shifts.length()").value(1));
		verify(push).notify(eq(NotificationKind.SCHEDULE), any(), eq("New schedule posted"), anyString(), anyString());
		// Once it's up, taking it down doesn't put it back up.
		mvc.perform(put(url("/published")).cookie(owner).contentType(MediaType.APPLICATION_JSON).content("{\"published\":false}"));
		postDue(at.plusDays(1));
		see(ava).andExpect(jsonPath("$.published").value(false));
	}

	@Test
	void changingSendingBackOrCancellingStopsItPostingLater() throws Exception {
		LocalDateTime at = LocalDateTime.now(ZoneId.of("America/Chicago")).plusDays(2).withSecond(0).withNano(0);
		save(max, "10:00");
		submit(max);
		looksGood(gm);
		looksGood(owner);
		postLater(gm, "\"" + at + "\"").andExpect(status().isOk());
		postLater(owner, "null").andExpect(status().isOk()).andExpect(jsonPath("$.postAt").isEmpty());
		postLater(gm, "\"" + at + "\"").andExpect(status().isOk());
		save(max, "12:00").andExpect(jsonPath("$.postAt").isEmpty());
		verify(push).notify(eq(NotificationKind.SCHEDULE), to("gia"), eq("Schedule won't post on its own"), anyString(), anyString());
		postDue(at);
		see(ava).andExpect(jsonPath("$.published").value(false));

		looksGood(gm);
		looksGood(owner);
		postLater(gm, "\"" + at + "\"").andExpect(status().isOk());
		sendBack(owner, "Hold on").andExpect(jsonPath("$.postAt").isEmpty());
		postDue(at);
		see(ava).andExpect(jsonPath("$.published").value(false));
	}

	@Test
	void otherRolesCantBuildOrReview() throws Exception {
		save(max, "10:00");
		for (Cookie c : new Cookie[] {ava, lou, rae}) submit(c).andExpect(status().isForbidden());
		submit(max).andExpect(status().isOk());
		for (Cookie c : new Cookie[] {ava, lou, rae}) {
			looksGood(c).andExpect(status().isForbidden());
			sendBack(c, "No").andExpect(status().isForbidden());
			post(c).andExpect(status().isForbidden());
			save(c, "11:00").andExpect(status().isForbidden());
			waiting(c).andExpect(jsonPath("$.length()").value(0));
		}
	}

	@Test
	void aRoleWithNobodyInItIsntWaitedFor() throws Exception {
		for (String who : new String[] {"max", "mia"}) {
			var u = users.findByEmail(who + "@grove.test").orElseThrow();
			u.setRoles(Role.STYLIST);
			users.save(u);
		}
		save(gm, "10:00");
		submit(gm).andExpect(jsonPath("$.reviews[*].role").value(containsInAnyOrder("OWNER")));
		looksGood(owner).andExpect(jsonPath("$.canPost").value(true));
	}

	private String url(String action) {
		return "/api/schedule/" + week + action;
	}

	private ResultActions save(Cookie who, String start) throws Exception {
		return mvc.perform(put(url("")).cookie(who).contentType(MediaType.APPLICATION_JSON).content("{\"shifts\":[{\"userId\":"
			+ idOf("ava") + ",\"date\":\"" + week + "\",\"type\":\"WORK\",\"start\":\"" + start + "\",\"end\":\"17:00\"}],\"managersOnDuty\":[]}"));
	}

	@Test
	void someoneCanBeTakenOffOneWeeksList() throws Exception {
		save(max, "10:00").andExpect(jsonPath("$.removed").isEmpty());
		String shift = "{\"userId\":" + idOf("ava") + ",\"date\":\"" + week + "\",\"type\":\"WORK\",\"start\":\"10:00\",\"end\":\"17:00\"}";
		// Someone who still has a shift can't be off the list.
		mvc.perform(put(url("")).cookie(max).contentType(MediaType.APPLICATION_JSON).content("{\"shifts\":[" + shift
				+ "],\"removed\":[" + idOf("lou") + "," + idOf("ava") + ",999999]}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.removed").value(contains((int) idOf("lou"))));
		// A save that doesn't mention it leaves it alone, staff aren't told, and other weeks still list them.
		save(max, "11:00").andExpect(jsonPath("$.removed").value(contains((int) idOf("lou"))));
		see(ava).andExpect(jsonPath("$.removed").isEmpty());
		mvc.perform(get("/api/schedule").param("date", week.plusDays(7).toString()).cookie(max)).andExpect(jsonPath("$.removed").isEmpty());

		mvc.perform(put(url("")).cookie(max).contentType(MediaType.APPLICATION_JSON).content("{\"shifts\":["
				+ shift.replace("\"userId\":" + idOf("ava"), "\"userId\":" + idOf("lou")) + "]}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.removed").isEmpty());
		mvc.perform(put(url("")).cookie(max).contentType(MediaType.APPLICATION_JSON).content("{\"shifts\":[" + shift + "],\"removed\":[]}"))
			.andExpect(jsonPath("$.removed").isEmpty());
	}

	private ResultActions submit(Cookie who) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.post(url("/submit")).cookie(who));
	}

	private ResultActions looksGood(Cookie who) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.post(url("/looks-good")).cookie(who));
	}

	private ResultActions sendBack(Cookie who, String note) throws Exception {
		return mvc.perform(MockMvcRequestBuilders.post(url("/send-back")).cookie(who)
			.contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"" + note + "\"}"));
	}

	private ResultActions post(Cookie who) throws Exception {
		return mvc.perform(put(url("/published")).cookie(who).contentType(MediaType.APPLICATION_JSON).content("{\"published\":true}"));
	}

	private ResultActions postLater(Cookie who, String at) throws Exception {
		return mvc.perform(put(url("/post-at")).cookie(who).contentType(MediaType.APPLICATION_JSON).content("{\"postAt\":" + at + "}"));
	}

	/** The every-minute job, as if it were this time. */
	private void postDue(LocalDateTime now) {
		org.springframework.test.util.ReflectionTestUtils.invokeMethod(schedule, "postDue", now);
	}

	private ResultActions see(Cookie who) throws Exception {
		return mvc.perform(get("/api/schedule").param("date", week.toString()).cookie(who));
	}

	private ResultActions waiting(Cookie who) throws Exception {
		return mvc.perform(get("/api/schedule/waiting").cookie(who)).andExpect(status().isOk());
	}

	private Collection<Long> to(String... who) {
		Set<Long> ids = new java.util.HashSet<>();
		for (String w : who) ids.add(idOf(w));
		return argThat(got -> got != null && got.size() == ids.size() && ids.containsAll(got));
	}

	private long idOf(String who) {
		return users.findByEmail(who + "@grove.test").orElseThrow().getUserId();
	}

	private void clearWeek() {
		signOffs.deleteAll();
		shifts.deleteAll();
		weeks.deleteAll();
		reset(push);
	}

	private void clear() {
		clearWeek();
		settings.findAll().stream().filter(s -> s.getKey().startsWith("permission.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
	}

	private Cookie signUp(String who, String first, String last, Role role) throws Exception {
		Cookie c = mvc.perform(MockMvcRequestBuilders.post("/register")
				.contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + who
					+ "@grove.test\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		var u = users.findByEmail(who + "@grove.test").orElseThrow();
		u.setRoles(role);
		users.save(u);
		return c;
	}
}
