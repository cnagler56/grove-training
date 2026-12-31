package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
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

import com.grove.Domain.CallIn;
import com.grove.Domain.DailySales;
import com.grove.Domain.DailyStat;
import com.grove.Domain.GoalMeasure;
import com.grove.Domain.MeetingGoal;
import com.grove.Domain.Role;
import com.grove.Domain.ScheduleWeek;
import com.grove.Domain.Shift;
import com.grove.Domain.User;
import com.grove.Domain.UserNotification;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.CallInRepository;
import com.grove.Repository.ClosedDayRepository;
import com.grove.Repository.DailySalesRepository;
import com.grove.Repository.DailyStatRepository;
import com.grove.Repository.EmployeeMeetingRepository;
import com.grove.Repository.MeetingAssignmentRepository;
import com.grove.Repository.MeetingGoalRepository;
import com.grove.Repository.MeetingTopicRepository;
import com.grove.Repository.OpenMeetingRepository;
import com.grove.Repository.ScheduleWeekRepository;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Repository.WeeklyStatRepository;
import com.grove.Service.MeetingGoalService;
import com.grove.Service.SessionService;
import com.jayway.jsonpath.JsonPath;

/** What an employee sees of their meeting while it's going on and afterwards, their goals, and goal reminders. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MeetingSharingTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired MeetingAssignmentRepository assignments;
	@Autowired EmployeeMeetingRepository meetings;
	@Autowired OpenMeetingRepository open;
	@Autowired MeetingGoalRepository goals;
	@Autowired com.grove.Repository.MeetingSkipRepository skips;
	@Autowired MeetingTopicRepository topics;
	@Autowired WeeklyStatRepository weeks;
	@Autowired DailyStatRepository days;
	@Autowired DailySalesRepository dailySales;
	@Autowired CallInRepository callIns;
	@Autowired ShiftRepository shifts;
	@Autowired ScheduleWeekRepository schedule;
	@Autowired ClosedDayRepository closedDays;
	@Autowired AppSettingRepository settings;
	@Autowired UserNotificationRepository inbox;
	@Autowired MeetingGoalService service;
	@MockBean JavaMailSender mailSender;

	private static final String NOTES = "Talked about retail";
	/** A made-up week far from any holiday, for reminders: Saturday, then the Wednesday in it. */
	private static final LocalDate SAT = LocalDate.of(2027, 3, 6);
	private static final LocalDate WED = SAT.plusDays(4);
	private final LocalDate today = LocalDate.now(ZoneId.of("America/Chicago"));
	private final LocalDate thisWeek = today.minusDays((today.getDayOfWeek().getValue() + 1) % 7);
	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie mia;
	private Cookie ava;
	private Cookie rae;
	private long maxId;
	private long miaId;
	private long avaId;
	private long raeId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person");
		gm = signUp("gia@grove.test", "Gia", "Ray");
		max = signUp("max@grove.test", "Max", "Hart");
		mia = signUp("mia@grove.test", "Mia", "Lane");
		ava = signUp("ava@grove.test", "Ava", "Stone");
		rae = signUp("rae@grove.test", "Rae", "Cole");
		setUser("owner@grove.test", Role.OWNER, null);
		setUser("gia@grove.test", Role.GENERAL_MANAGER, null);
		maxId = setUser("max@grove.test", Role.MANAGER, null);
		miaId = setUser("mia@grove.test", Role.MANAGER, null);
		avaId = setUser("ava@grove.test", Role.STYLIST, "Ava Stone");
		raeId = setUser("rae@grove.test", Role.RECEPTIONIST, "Rae Cole");
		assign(maxId, avaId);
		inbox.deleteAll();
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	// ---- While the meeting is going on -----------------------------------------

	@Test
	void theEmployeeSeesTheSameNumbersFromStartUntilItIsClosed() throws Exception {
		week("Ava Stone", thisWeek.minusWeeks(1), "1200", "180");
		numbers(ava).andExpect(status().isForbidden());
		haircuts(ava).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/mine").cookie(ava)).andExpect(jsonPath("$.withMe.openSince").value(nullValue()));

		start(max, avaId).andExpect(status().isOk()).andExpect(jsonPath("$.openSince").value(not(nullValue())));
		mvc.perform(get("/api/meetings/mine").cookie(ava)).andExpect(jsonPath("$.withMe.openSince").value(not(nullValue())));
		assertThat(bodies(avaId)).hasSize(1).allMatch(b -> b.startsWith("Max Hart started your meeting"));
		// Starting again (a second tap, another device) doesn't tell them twice.
		start(max, avaId).andExpect(status().isOk());
		assertThat(bodies(avaId)).hasSize(1);

		String managers = numbers(max).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String own = numbers(ava).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat((Object) JsonPath.read(own, "$.lines[?(@.label=='Service sales')]"))
			.isEqualTo(JsonPath.read(managers, "$.lines[?(@.label=='Service sales')]"));
		assertThat((Object) JsonPath.read(own, "$.since")).isEqualTo(JsonPath.read(managers, "$.since"));
		haircuts(ava).andExpect(status().isOk());

		mvc.perform(delete("/api/meetings/employees/" + avaId + "/open").cookie(max)).andExpect(status().isNoContent());
		numbers(ava).andExpect(status().isForbidden());
		assertThat(meetings.count()).isZero();
	}

	@Test
	void callInsAndTheOwnersTopicsStayWithTheManager() throws Exception {
		callIns.save(new CallIn(avaId, today, null, maxId, null));
		mvc.perform(post("/api/meetings/topics").cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"Running late\",\"employeeId\":" + avaId + "}")).andExpect(status().isCreated());
		start(max, avaId).andExpect(status().isOk());

		numbers(max).andExpect(jsonPath("$.lines[*].label").value(hasItem("Call ins")));
		numbers(ava).andExpect(status().isOk()).andExpect(jsonPath("$.lines[*].label").value(not(hasItem("Call ins"))));
		mvc.perform(get("/api/meetings/employees/" + avaId + "/topics").cookie(ava)).andExpect(status().isForbidden());

		// Nor afterwards, while the manager and owners still see them.
		long id = record(max, avaId, today);
		savedNumbers(ava, id).andExpect(status().isOk()).andExpect(jsonPath("$.numbers.lines[*].label").value(not(hasItem("Call ins"))));
		for (Cookie who : List.of(max, owner)) {
			savedNumbers(who, id).andExpect(jsonPath("$.numbers.lines[*].label").value(hasItem("Call ins")));
		}
	}

	@Test
	void aManagerSeesTheirOwnMeetingAsAnEmployeeDoes() throws Exception {
		// Max can track call ins, but doesn't see his own in a meeting someone holds with him.
		assign(gmId(), maxId);
		callIns.save(new CallIn(maxId, today, null, gmId(), null));
		start(gm, maxId).andExpect(status().isOk());
		mvc.perform(get("/api/meetings/employees/" + maxId + "/numbers").cookie(max)).andExpect(status().isOk())
			.andExpect(jsonPath("$.lines[*].label").value(not(hasItem("Call ins"))));
	}

	@Test
	void onlyTheirManagerStartsOrClosesAMeetingAndNoOneElseSeesIt() throws Exception {
		mvc.perform(post("/api/meetings/employees/" + avaId + "/open")).andExpect(status().isUnauthorized());
		for (Cookie who : List.of(owner, gm, mia, ava, rae)) start(who, avaId).andExpect(status().isForbidden());
		assertThat(open.count()).isZero();
		start(max, avaId).andExpect(status().isOk());
		for (Cookie who : List.of(owner, gm, mia, rae)) {
			numbers(who).andExpect(status().isForbidden());
			mvc.perform(delete("/api/meetings/employees/" + avaId + "/open").cookie(who)).andExpect(status().isForbidden());
		}
		mvc.perform(delete("/api/meetings/employees/" + avaId + "/open").cookie(ava)).andExpect(status().isForbidden());

		// A new manager starts fresh: the one Max left open is gone.
		mvc.perform(put("/api/meetings/assignments/" + assignments.findFirstByEmployeeIdAndEndedAtIsNull(avaId).orElseThrow().getId())
			.cookie(owner).contentType(MediaType.APPLICATION_JSON).content("{\"managerId\":" + miaId + ",\"frequency\":\"WEEKLY\"}"))
			.andExpect(status().isOk());
		numbers(ava).andExpect(status().isForbidden());
		// So does one whose manager steps down in the middle.
		start(mia, avaId).andExpect(status().isOk());
		setUser("mia@grove.test", Role.STYLIST, null);
		numbers(ava).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/mine").cookie(ava)).andExpect(jsonPath("$.withMe").value(nullValue()));
	}

	// ---- After it's saved ---------------------------------------------------------

	@Test
	void savingKeepsTheNumbersThatWereOnScreen() throws Exception {
		week("Ava Stone", thisWeek.minusWeeks(1), "1200", "180");
		start(max, avaId).andExpect(status().isOk());
		long id = record(max, avaId, today);
		assertThat(open.count()).isZero();
		// The meeting is over, and a later correction to the week doesn't rewrite what they talked about.
		numbers(ava).andExpect(status().isForbidden());
		weeks.deleteAll();
		week("Ava Stone", thisWeek.minusWeeks(1), "9999", "180");
		for (Cookie who : List.of(ava, max, owner)) {
			savedNumbers(who, id).andExpect(status().isOk())
				.andExpect(jsonPath("$.numbers.lines[?(@.label=='Service sales')].weekly[*]").value(allOf(hasItem(1200.0), not(hasItem(9999.0)))));
		}
		for (Cookie who : List.of(gm, mia, rae)) savedNumbers(who, id).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/" + id + "/numbers")).andExpect(status().isUnauthorized());
	}

	@Test
	void aMeetingFromBeforeNumbersWereKeptIsWorkedOutAsOfItsDay() throws Exception {
		week("Ava Stone", thisWeek.minusWeeks(3), "800", "100");
		week("Ava Stone", thisWeek.minusWeeks(1), "1200", "180");
		long id = record(max, avaId, thisWeek.minusWeeks(2));
		var m = meetings.findById(id).orElseThrow();
		m.setNumbers(null);
		meetings.save(m);
		savedNumbers(ava, id).andExpect(status().isOk())
			.andExpect(jsonPath("$.haircuts").value(nullValue()))
			// The week that came later isn't in it.
			.andExpect(jsonPath("$.numbers.weeks[7]").value(thisWeek.minusWeeks(3).toString()))
			.andExpect(jsonPath("$.numbers.lines[0].since").value(800.0));
	}

	// ---- Goals ----------------------------------------------------------------------

	@Test
	void theManagerSetsAGoalAndTheEmployeeSeesWhereTheyAre() throws Exception {
		week("Ava Stone", thisWeek.minusWeeks(1), "1200", "180.75");
		day("Ava Stone", thisWeek, "40.25", 5);
		day("Someone Else", thisWeek, "999", 9);

		goal(max, avaId, "RETAIL", "250", today.plusWeeks(4)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.canSet").value(true));
		goalList(ava).andExpect(status().isOk())
			.andExpect(jsonPath("$.canSet").value(false))
			.andExpect(jsonPath("$.measures.length()").value(0))
			.andExpect(jsonPath("$.through").value(thisWeek.toString()))
			.andExpect(jsonPath("$.goals[0].label").value("Retail"))
			.andExpect(jsonPath("$.goals[0].target").value(250.0))
			.andExpect(jsonPath("$.goals[0].setByName").value("Max Hart"))
			.andExpect(jsonPath("$.goals[0].startedAt.value").value(180.75))
			.andExpect(jsonPath("$.goals[0].latest.weekStart").value(thisWeek.minusWeeks(1).toString()))
			.andExpect(jsonPath("$.goals[0].soFar").value(40.25))
			.andExpect(jsonPath("$.goals[0].reached").value(false));

		// Set before this week's Friday, whatever day the tests run.
		MeetingGoal g = goals.findAll().get(0);
		g.setSetOn(thisWeek);
		goals.save(g);
		// The week's total gets there. Once the week's own report is in, that's what counts.
		days.deleteAll();
		day("Ava Stone", thisWeek, "260", 5);
		goalList(ava).andExpect(jsonPath("$.goals[0].reached").value(true));
		week("Ava Stone", thisWeek, "1300", "255");
		goalList(ava).andExpect(jsonPath("$.through").value(nullValue()))
			.andExpect(jsonPath("$.goals[0].soFar").value(nullValue()))
			.andExpect(jsonPath("$.goals[0].latest.value").value(255.0))
			.andExpect(jsonPath("$.goals[0].weeksReached").value(1))
			.andExpect(jsonPath("$.goals[0].weeksCounted").value(1));

		// It's still there at the next meeting, whoever holds it.
		record(max, avaId, today);
		goalList(max).andExpect(jsonPath("$.goals.length()").value(1));
		goalList(owner).andExpect(jsonPath("$.goals.length()").value(1)).andExpect(jsonPath("$.canSet").value(false));
	}

	@Test
	void onlyTheirManagerSetsGoalsAndOnlyTheRightPeopleSeeThem() throws Exception {
		mvc.perform(get("/api/meetings/employees/" + avaId + "/goals")).andExpect(status().isUnauthorized());
		for (Cookie who : List.of(owner, gm, mia, ava, rae)) {
			goal(who, avaId, "RETAIL", "250", today.plusWeeks(4)).andExpect(status().isForbidden());
		}
		assertThat(goals.count()).isZero();
		goal(max, avaId, "RETAIL", "250", today.plusWeeks(4)).andExpect(status().isCreated());
		long id = goals.findAll().get(0).getId();
		for (Cookie who : List.of(gm, mia, rae)) goalList(who).andExpect(status().isForbidden());
		for (Cookie who : List.of(owner, gm, mia, ava, rae)) {
			changeGoal(who, id, "1", today.plusWeeks(1)).andExpect(status().isForbidden());
			// Owners can stop one, just not set or change it.
			if (who != owner) mvc.perform(delete("/api/meetings/goals/" + id).cookie(who)).andExpect(status().isForbidden());
		}
		assertThat(goals.findById(id).orElseThrow().getTarget()).isEqualByComparingTo("250");
	}

	@Test
	void goalsAreChecked() throws Exception {
		assign(maxId, raeId);
		goal(max, avaId, "TIPS", "250", today.plusWeeks(4)).andExpect(status().isBadRequest());
		goal(max, avaId, "RETAIL", "0", today.plusWeeks(4)).andExpect(status().isBadRequest());
		goal(max, avaId, "RETAIL", "-5", today.plusWeeks(4)).andExpect(status().isBadRequest());
		goal(max, avaId, "COLORS", "0.2", today.plusWeeks(4)).andExpect(status().isBadRequest());
		goal(max, avaId, "RETAIL", "250", today).andExpect(status().isBadRequest());
		goal(max, avaId, "RETAIL", "250", today.plusYears(2)).andExpect(status().isBadRequest());
		// Receptionists have no color numbers, and an unmatched account has none at all.
		goal(max, raeId, "COLORS", "5", today.plusWeeks(4)).andExpect(status().isBadRequest());
		goal(max, raeId, "RETAIL", "50", today.plusWeeks(4)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.measures[*].measure").value(not(hasItem("COLORS"))));
		setUser("ava@grove.test", Role.STYLIST, null);
		goal(max, avaId, "RETAIL", "250", today.plusWeeks(4)).andExpect(status().isBadRequest());
		setUser("ava@grove.test", Role.STYLIST, "Ava Stone");

		goal(max, avaId, "RETAIL", "250", today.plusWeeks(4)).andExpect(status().isCreated());
		goal(max, avaId, "RETAIL", "300", today.plusWeeks(4)).andExpect(status().isConflict());
		long id = goals.findByEmployeeIdOrderByIdAsc(avaId).get(0).getId();
		changeGoal(max, id, "300", today.plusWeeks(6)).andExpect(status().isOk()).andExpect(jsonPath("$.goals[0].target").value(300.0));
		// Set today by mistake: gone. An older one is kept as a past goal.
		mvc.perform(delete("/api/meetings/goals/" + id).cookie(max)).andExpect(status().isOk()).andExpect(jsonPath("$.goals.length()").value(0));
		long older = pastGoal(GoalMeasure.RETAIL, "250", today.minusWeeks(3), today.plusWeeks(1));
		mvc.perform(delete("/api/meetings/goals/" + older).cookie(max)).andExpect(status().isOk())
			.andExpect(jsonPath("$.goals[0].current").value(false))
			.andExpect(jsonPath("$.goals[0].stoppedOn").value(today.toString()));
		changeGoal(max, older, "300", today.plusWeeks(6)).andExpect(status().isBadRequest());
	}

	@Test
	void laterMeetingsShowHowAnEarlierGoalWent() throws Exception {
		pastGoal(GoalMeasure.RETAIL, "200", thisWeek.minusWeeks(4), thisWeek.minusWeeks(2).minusDays(1));
		week("Ava Stone", thisWeek.minusWeeks(5), "900", "500"); // Before it was set.
		week("Ava Stone", thisWeek.minusWeeks(4), "900", "210");
		week("Ava Stone", thisWeek.minusWeeks(3), "900", "150");
		week("Ava Stone", thisWeek.minusWeeks(1), "900", "500"); // After it ended.
		goal(max, avaId, "PPH", "40", today.plusWeeks(4)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.goals[*].label").value(contains("PPH", "Retail")))
			.andExpect(jsonPath("$.goals[1].current").value(false))
			.andExpect(jsonPath("$.goals[1].weeksReached").value(1))
			.andExpect(jsonPath("$.goals[1].weeksCounted").value(2))
			.andExpect(jsonPath("$.goals[1].latest.value").value(150.0))
			.andExpect(jsonPath("$.goals[1].reached").value(true));
	}

	@Test
	void onTrackGoesByTheWeeklyAverageSinceItWasSet() throws Exception {
		LocalDate setOn = thisWeek.minusWeeks(3);
		pastGoal(GoalMeasure.RETAIL, "200", setOn, setOn.plusWeeks(4).minusDays(1));
		goalList(ava).andExpect(jsonPath("$.goals[0].standing").value("STARTED")).andExpect(jsonPath("$.goals[0].average").value(nullValue()))
			.andExpect(jsonPath("$.goals[0].weeksLeft").value(1)).andExpect(jsonPath("$.goals[0].needed").value(nullValue()));
		week("Ava Stone", setOn.minusWeeks(1), "900", "900"); // Before it was set.
		week("Ava Stone", setOn, "900", "260");
		week("Ava Stone", setOn.plusWeeks(1), "900", "150");
		goalList(ava).andExpect(jsonPath("$.goals[0].standing").value("ON_TRACK")).andExpect(jsonPath("$.goals[0].average").value(205.0))
			.andExpect(jsonPath("$.goals[0].needed").value(nullValue()));
		// (260 + 150 + 145) / 3 = 185: within 10%. The last week has to be 245 to average 200.
		week("Ava Stone", setOn.plusWeeks(2), "900", "145");
		goalList(ava).andExpect(jsonPath("$.goals[0].standing").value("CLOSE")).andExpect(jsonPath("$.goals[0].average").value(185.0))
			.andExpect(jsonPath("$.goals[0].needed").value(245));
		MeetingGoal g = goals.findAll().get(0);
		g.setTarget(new BigDecimal("300"));
		goals.save(g);
		goalList(ava).andExpect(jsonPath("$.goals[0].standing").value("BEHIND"));
		// Once it's over: made it or not.
		g.setReachBy(thisWeek.minusDays(1));
		goals.save(g);
		goalList(ava).andExpect(jsonPath("$.goals[0].standing").value("MISSED")).andExpect(jsonPath("$.goals[0].weeksLeft").value(0));
		g.setTarget(new BigDecimal("180"));
		goals.save(g);
		goalList(ava).andExpect(jsonPath("$.goals[0].standing").value("MET"));
	}

	@Test
	void deletingAnAccountTakesItsGoalsAndOpenMeeting() throws Exception {
		goal(max, avaId, "RETAIL", "250", today.plusWeeks(4)).andExpect(status().isCreated());
		start(max, avaId).andExpect(status().isOk());
		mvc.perform(delete("/api/admin/team/" + avaId).cookie(owner)).andExpect(status().isNoContent());
		assertThat(goals.count()).isZero();
		assertThat(open.count()).isZero();
	}

	// ---- Reminders ---------------------------------------------------------------------

	@Test
	void remindersSayWhichDaysTheNumbersCover() throws Exception {
		pastGoal(GoalMeasure.RETAIL, "250", SAT, SAT.plusWeeks(4));
		pastGoal(GoalMeasure.PPH, "42", SAT, SAT.plusWeeks(4));
		pastGoal(GoalMeasure.COLORS, "3", SAT, SAT.plusWeeks(4));
		week("Ava Stone", SAT.minusWeeks(1), "1200", "180.75");

		// The first morning of a week: last week's number, with its dates.
		service.remind(SAT);
		assertThat(last(avaId)).startsWith("No numbers for this week yet.")
			.contains("Retail: goal $250, $180 the week of Feb 27 to Mar 5").contains("Colors: goal 3.");
		// Wednesday: Saturday and Monday are in, Sunday and Tuesday aren't.
		day("Ava Stone", SAT, "40", 2);
		day("Ava Stone", SAT.plusDays(2), "80.50", 2);
		service.remind(WED);
		assertThat(last(avaId)).isEqualTo("This week through Mon, Mar 8. Retail: $120 of $250. PPH: $50.00, goal $42.00. "
			+ "Colors: 4, goal of 3 reached. Not counting Sun.");
		// Sunday turns out to have been closed, so nothing is missing.
		DailySales sunday = new DailySales(SAT.plusDays(1));
		sunday.setStatus(DailySales.Status.OK);
		sunday.setStaffWorked(0);
		dailySales.save(sunday);
		service.remind(WED);
		assertThat(last(avaId)).doesNotContain("Not counting");
		// Weeks later with nothing new, the old numbers aren't brought up.
		service.remind(SAT.plusWeeks(4));
		assertThat(last(avaId)).startsWith("No numbers for this week yet. Retail: goal $250. PPH: goal $42.00.");
		// Past its date: silence.
		inbox.deleteAll();
		service.remind(SAT.plusWeeks(4).plusDays(1));
		assertThat(bodies(avaId)).isEmpty();
	}

	@Test
	void todaysTargetsSplitWhatIsLeftOverTheirShifts() throws Exception {
		pastGoal(GoalMeasure.RETAIL, "250", SAT, SAT.plusWeeks(4));
		pastGoal(GoalMeasure.PPH, "42", SAT, SAT.plusWeeks(4));
		pastGoal(GoalMeasure.COLORS, "3", SAT, SAT.plusWeeks(4));
		pastGoal(GoalMeasure.CLIENTS, "20", SAT, SAT.plusWeeks(4));
		ScheduleWeek w = new ScheduleWeek();
		w.setWeekStart(SAT);
		w.setPublished(true);
		schedule.save(w);
		shift(SAT, 10, 18);
		shift(WED, 10, 18);
		shift(WED.plusDays(2), 10, 14);
		// Worked Saturday, but its numbers aren't in: no telling what's left.
		service.remind(WED);
		assertThat(last(avaId)).startsWith("No numbers for this week yet.");
		// $250 - $40 = $210 over 8 and 4 hours. One color left for two shifts. 12 clients over them.
		day("Ava Stone", SAT, "40", 2);
		service.remind(WED);
		assertThat(last(avaId)).isEqualTo("Retail: $140. PPH: $42.00. Colors: 1 more this week. Clients: 8.");
		// Someone else's Sunday doesn't matter, and a color goal that's done says so.
		days.deleteAll();
		day("Ava Stone", SAT, "40", 3);
		service.remind(WED);
		assertThat(last(avaId)).contains("Colors: this week's goal reached");
		// The first shift of a week starts from the whole goal.
		days.deleteAll();
		service.remind(SAT);
		assertThat(last(avaId)).startsWith("Retail: $100. PPH: $42.00. Colors: 2.");
	}

	@Test
	void theListHasTodaysTargetOnlyWhenTheScheduleIsPosted() throws Exception {
		pastGoal(GoalMeasure.RETAIL, "250", today.minusDays(1), today.plusWeeks(4));
		goalList(ava).andExpect(jsonPath("$.plan.posted").value(false)).andExpect(jsonPath("$.goals[0].today").value(nullValue()))
			.andExpect(jsonPath("$.goals[0].leftThisWeek").value(nullValue()));
		ScheduleWeek w = new ScheduleWeek();
		w.setWeekStart(thisWeek);
		w.setPublished(true);
		schedule.save(w);
		// Off today: what's left, but no target.
		goalList(ava).andExpect(jsonPath("$.plan.worksToday").value(false)).andExpect(jsonPath("$.goals[0].today").value(nullValue()))
			.andExpect(jsonPath("$.goals[0].leftThisWeek").value(250.0));
		mvc.perform(put("/api/closed-days/" + today).cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"closed\":false}"));
		shift(today, 10, 18);
		goalList(ava).andExpect(jsonPath("$.plan.worksToday").value(true)).andExpect(jsonPath("$.plan.shiftsLeft").value(1))
			.andExpect(jsonPath("$.goals[0].today").value(250));
		// Tonight's numbers are in: today is done.
		day("Ava Stone", today, "60", 1);
		goalList(ava).andExpect(jsonPath("$.plan.worksToday").value(false)).andExpect(jsonPath("$.goals[0].today").value(nullValue()))
			.andExpect(jsonPath("$.goals[0].leftThisWeek").value(190.0));
	}

	@Test
	void theEmployeeTurnsRemindersOffAndOn() throws Exception {
		pastGoal(GoalMeasure.RETAIL, "250", SAT, SAT.plusWeeks(4));
		mvc.perform(get("/api/notifications/choices").cookie(ava))
			.andExpect(jsonPath("$[?(@.kind=='GOAL_REMINDERS')].on").value(contains(true)));
		reminders(ava, false);
		service.remind(WED);
		assertThat(bodies(avaId)).isEmpty();
		// Still told when their meeting starts.
		start(max, avaId).andExpect(status().isOk());
		assertThat(bodies(avaId)).hasSize(1);
		reminders(ava, true);
		service.remind(WED);
		assertThat(bodies(avaId)).hasSize(2);
		// No one else hears about it.
		assertThat(inbox.findAll()).allMatch(n -> n.getUserId() == avaId);
	}

	@Test
	void noReminderOnADayOffAClosedDayOrLeave() throws Exception {
		pastGoal(GoalMeasure.RETAIL, "250", SAT, SAT.plusWeeks(4));
		ScheduleWeek w = new ScheduleWeek();
		w.setWeekStart(SAT);
		schedule.save(w);
		service.remind(WED); // Not posted yet, so no telling who's off.
		assertThat(bodies(avaId)).hasSize(1);
		w.setPublished(true);
		schedule.save(w);
		service.remind(WED);
		assertThat(bodies(avaId)).hasSize(1);
		Shift s = new Shift();
		s.setUserId(avaId);
		s.setDate(WED);
		s.setStart(LocalTime.of(10, 0));
		s.setEnd(LocalTime.of(18, 0));
		shifts.save(s);
		service.remind(WED);
		assertThat(bodies(avaId)).hasSize(2);

		mvc.perform(put("/api/closed-days/" + WED).cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"closed\":true,\"note\":\"Painting\"}")).andExpect(status().isOk());
		service.remind(WED);
		assertThat(bodies(avaId)).hasSize(2);
		closedDays.deleteAll();
		User a = users.findById(avaId).orElseThrow();
		a.setInactiveSince(SAT);
		users.save(a);
		service.remind(WED);
		assertThat(bodies(avaId)).hasSize(2);
	}

	// ---- Helpers -------------------------------------------------------------------------

	// ---- Ending and skipping --------------------------------------------------------

	private ResultActions end(Cookie who, long assignmentId) throws Exception {
		return mvc.perform(delete("/api/meetings/assignments/" + assignmentId).cookie(who));
	}

	private long currentAssignment(long employeeId) {
		return assignments.findFirstByEmployeeIdAndEndedAtIsNull(employeeId).orElseThrow().getId();
	}

	private ResultActions skip(Cookie who, long employeeId, String reason) throws Exception {
		return mvc.perform(post("/api/meetings/employees/" + employeeId + "/skips").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\":\"" + reason + "\"}"));
	}

	@Test
	void meetingsDoNotEndWithGoalsRunningOrAMeetingInProgress() throws Exception {
		long id = currentAssignment(avaId);
		goal(max, avaId, "RETAIL", "150", today.plusWeeks(4)).andExpect(status().isCreated());
		long goalId = goals.findAll().get(0).getId();
		end(max, id).andExpect(status().isConflict());
		mvc.perform(get("/api/meetings/mine").cookie(max)).andExpect(jsonPath("$.people[?(@.employeeId == " + avaId + ")].goals").value(1));
		// Whoever doesn't meet with them can't stop it, a general manager included.
		for (Cookie who : List.of(gm, mia, ava, rae)) {
			mvc.perform(delete("/api/meetings/goals/" + goalId).cookie(who)).andExpect(status().isForbidden());
		}
		// An owner can, though only the manager sets them.
		goalList(owner).andExpect(jsonPath("$.canStop").value(true)).andExpect(jsonPath("$.canSet").value(false));
		goalList(ava).andExpect(jsonPath("$.canStop").value(false));
		mvc.perform(delete("/api/meetings/goals/" + goalId).cookie(owner)).andExpect(status().isOk());

		start(max, avaId).andExpect(status().isOk());
		end(owner, id).andExpect(status().isConflict());
		mvc.perform(delete("/api/meetings/employees/" + avaId + "/open").cookie(max)).andExpect(status().isNoContent());
		end(max, id).andExpect(status().isOk());
	}

	@Test
	void afterMeetingsEndTheHistoryStaysAndLeftoverGoalsCanBeStopped() throws Exception {
		record(max, avaId, today);
		// Ended back when that was allowed with goals still running.
		pastGoal(GoalMeasure.RETAIL, "150", today.minusDays(10), today.plusWeeks(2));
		var a = assignments.findFirstByEmployeeIdAndEndedAtIsNull(avaId).orElseThrow();
		a.setEndedAt(java.time.LocalDateTime.now());
		assignments.save(a);
		for (Cookie who : List.of(owner, max)) {
			mvc.perform(get("/api/meetings/record").cookie(who))
				.andExpect(jsonPath("$.ended.length()").value(1))
				.andExpect(jsonPath("$.ended[0].employeeName").value("Ava Stone"))
				.andExpect(jsonPath("$.ended[0].managerName").value("Max Hart"))
				.andExpect(jsonPath("$.ended[0].goals").value(1));
			mvc.perform(get("/api/meetings/employees/" + avaId).cookie(who)).andExpect(jsonPath("$.length()").value(1));
		}
		for (Cookie who : List.of(gm, mia)) {
			mvc.perform(get("/api/meetings/record").cookie(who)).andExpect(jsonPath("$.ended.length()").value(0));
			mvc.perform(get("/api/meetings/employees/" + avaId).cookie(who)).andExpect(status().isForbidden());
		}
		// They can stop it, but not set or change goals anymore.
		long goalId = goals.findAll().get(0).getId();
		changeGoal(max, goalId, "200", today.plusWeeks(3)).andExpect(status().isForbidden());
		mvc.perform(delete("/api/meetings/goals/" + goalId).cookie(max)).andExpect(status().isOk());
		mvc.perform(get("/api/meetings/record").cookie(max)).andExpect(jsonPath("$.ended[0].goals").value(0));

		// Assigned to someone else: the history comes along, and the last manager is done with it.
		assign(miaId, avaId);
		mvc.perform(get("/api/meetings/employees/" + avaId).cookie(mia)).andExpect(jsonPath("$[0].managerName").value("Max Hart"));
		mvc.perform(get("/api/meetings/employees/" + avaId).cookie(max)).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/record").cookie(owner)).andExpect(jsonPath("$.ended.length()").value(0));
	}

	@Test
	void skippingMovesTheNextMeetingAndKeepsTheReason() throws Exception {
		LocalDate due = assignments.findFirstByEmployeeIdAndEndedAtIsNull(avaId).orElseThrow().getFirstDue();
		for (Cookie who : List.of(owner, gm, mia, ava, rae)) skip(who, avaId, "Out sick").andExpect(status().isForbidden());
		skip(max, avaId, "  ").andExpect(status().isBadRequest());
		start(max, avaId).andExpect(status().isOk());
		skip(max, avaId, "Out sick").andExpect(status().isConflict());
		mvc.perform(delete("/api/meetings/employees/" + avaId + "/open").cookie(max)).andExpect(status().isNoContent());

		LocalDate next = (due.isBefore(today) ? today : due).plusWeeks(1);
		skip(max, avaId, " Out sick ").andExpect(status().isOk()).andExpect(jsonPath("$.nextDue").value(next.toString()));
		for (Cookie who : List.of(owner, max, ava)) {
			mvc.perform(get("/api/meetings/employees/" + avaId + "/skips").cookie(who))
				.andExpect(jsonPath("$[0].reason").value("Out sick"))
				.andExpect(jsonPath("$[0].dueDate").value(due.toString()))
				.andExpect(jsonPath("$[0].managerName").value("Max Hart"));
		}
		for (Cookie who : List.of(gm, mia, rae)) {
			mvc.perform(get("/api/meetings/employees/" + avaId + "/skips").cookie(who)).andExpect(status().isForbidden());
		}
		// A long overdue one counts from the day it's skipped, so the next isn't overdue too.
		skips.deleteAll();
		var a = assignments.findFirstByEmployeeIdAndEndedAtIsNull(avaId).orElseThrow();
		a.setFirstDue(today.minusWeeks(5));
		assignments.save(a);
		skip(max, avaId, "Holiday rush").andExpect(jsonPath("$.nextDue").value(today.plusWeeks(1).toString()))
			.andExpect(jsonPath("$.status").value("UPCOMING"));
	}

	private long gmId() {
		return users.findByEmail("gia@grove.test").orElseThrow().getUserId();
	}

	private void assign(long managerId, long employeeId) throws Exception {
		mvc.perform(post("/api/meetings/assignments").cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"managerId\":" + managerId + ",\"frequency\":\"WEEKLY\",\"employeeIds\":[" + employeeId + "]}"))
			.andExpect(status().isCreated());
	}

	private ResultActions start(Cookie who, long employeeId) throws Exception {
		return mvc.perform(post("/api/meetings/employees/" + employeeId + "/open").cookie(who));
	}

	private ResultActions numbers(Cookie who) throws Exception {
		return mvc.perform(get("/api/meetings/employees/" + avaId + "/numbers").cookie(who));
	}

	private ResultActions haircuts(Cookie who) throws Exception {
		return mvc.perform(get("/api/meetings/employees/" + avaId + "/haircut-times").cookie(who));
	}

	private ResultActions savedNumbers(Cookie who, long meetingId) throws Exception {
		return mvc.perform(get("/api/meetings/" + meetingId + "/numbers").cookie(who));
	}

	private long record(Cookie who, long employeeId, LocalDate date) throws Exception {
		return ((Number) JsonPath.read(mvc.perform(post("/api/meetings").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"employeeId\":" + employeeId + ",\"date\":\"" + date + "\",\"notes\":\"" + NOTES + "\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private ResultActions goalList(Cookie who) throws Exception {
		return mvc.perform(get("/api/meetings/employees/" + avaId + "/goals").cookie(who));
	}

	private ResultActions goal(Cookie who, long employeeId, String measure, String target, LocalDate by) throws Exception {
		return mvc.perform(post("/api/meetings/employees/" + employeeId + "/goals").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"measure\":\"" + measure + "\",\"target\":" + target + ",\"reachBy\":\"" + by + "\"}"));
	}

	private ResultActions changeGoal(Cookie who, long id, String target, LocalDate by) throws Exception {
		return mvc.perform(put("/api/meetings/goals/" + id).cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"target\":" + target + ",\"reachBy\":\"" + by + "\"}"));
	}

	private void reminders(Cookie who, boolean on) throws Exception {
		mvc.perform(put("/api/notifications/choices").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"kind\":\"GOAL_REMINDERS\",\"on\":" + on + "}")).andExpect(status().isOk());
	}

	/** One of Ava's, set on any day. */
	private long pastGoal(GoalMeasure measure, String target, LocalDate setOn, LocalDate by) {
		MeetingGoal g = new MeetingGoal();
		g.setEmployeeId(avaId);
		g.setMeasure(measure);
		g.setTarget(new BigDecimal(target));
		g.setSetOn(setOn);
		g.setReachBy(by);
		g.setSetBy(maxId);
		return goals.save(g).getId();
	}

	private void shift(LocalDate date, int from, int to) {
		Shift s = new Shift();
		s.setUserId(avaId);
		s.setDate(date);
		s.setStart(LocalTime.of(from, 0));
		s.setEnd(LocalTime.of(to, 0));
		shifts.save(s);
	}

	private void week(String name, LocalDate saturday, String sales, String retail) {
		WeeklyStat s = new WeeklyStat();
		s.setSuName(name);
		s.setWeekStart(saturday);
		s.setServiceSales(new BigDecimal(sales));
		s.setNetServiceSales(new BigDecimal(sales));
		s.setRetailSales(new BigDecimal(retail));
		s.setFloorHours(new BigDecimal("30"));
		weeks.save(s);
	}

	/** $300 of services in 6 hours. */
	private void day(String name, LocalDate date, String retail, int colors) {
		DailyStat s = new DailyStat(date, name);
		s.setServiceSales(new BigDecimal("300"));
		s.setNetServiceSales(new BigDecimal("300"));
		s.setFloorHours(new BigDecimal("6"));
		s.setRetailSales(new BigDecimal(retail));
		s.setClients(8);
		s.setColors(colors);
		days.save(s);
	}

	private String last(long userId) {
		List<String> all = bodies(userId);
		return all.get(all.size() - 1);
	}

	private List<String> bodies(long userId) {
		return inbox.findAll().stream().filter(n -> n.getUserId().equals(userId)).map(UserNotification::getBody).toList();
	}

	private long setUser(String email, Role role, String salonUltimateName) {
		User u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		u.setSalonUltimateName(salonUltimateName);
		return users.save(u).getUserId();
	}

	private void clear() {
		settings.deleteById("notify.off.GOAL_REMINDERS");
		closedDays.deleteAll();
		shifts.deleteAll();
		schedule.deleteAll();
		open.deleteAll();
		goals.deleteAll();
		skips.deleteAll();
		topics.deleteAll();
		weeks.deleteAll();
		days.deleteAll();
		dailySales.deleteAll();
		callIns.deleteAll();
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
