package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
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
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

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
import com.grove.Domain.MeetingAssignment;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Domain.UserNotification;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.CallInRepository;
import com.grove.Repository.EmployeeMeetingRepository;
import com.grove.Repository.MeetingAssignmentRepository;
import com.grove.Repository.MeetingTopicRepository;
import com.grove.Repository.MeetingTopicDoneRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Repository.WeeklyStatRepository;
import com.grove.Service.StatsService;
import com.grove.Service.MeetingService;
import com.grove.Service.SessionService;
import com.jayway.jsonpath.JsonPath;

/** Employee meetings: who can assign them, record them, and read the notes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MeetingTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired MeetingAssignmentRepository assignments;
	@Autowired EmployeeMeetingRepository meetings;
	@Autowired UserNotificationRepository inbox;
	@Autowired WeeklyStatRepository stats;
	@Autowired StatsService statsService;
	@Autowired CallInRepository callIns;
	@Autowired MeetingTopicRepository topics;
	@Autowired MeetingTopicDoneRepository topicsDone;
	@Autowired MeetingService service;
	@MockBean JavaMailSender mailSender;

	private static final String NOTES = "Talked about retail goals";
	private final LocalDate today = LocalDate.now(ZoneId.of("America/Chicago"));
	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie mia;
	private Cookie ava;
	private Cookie rae;
	private long ownerId;
	private long gmId;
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
		ownerId = setRole("owner@grove.test", Role.OWNER);
		gmId = setRole("gia@grove.test", Role.GENERAL_MANAGER);
		maxId = setRole("max@grove.test", Role.MANAGER);
		miaId = setRole("mia@grove.test", Role.MANAGER);
		avaId = setRole("ava@grove.test", Role.STYLIST);
		raeId = setRole("rae@grove.test", Role.RECEPTIONIST);
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	// ---- Who can do what -----------------------------------------------------

	@Test
	void signedOutGetsNothing() throws Exception {
		mvc.perform(get("/api/meetings/mine")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/meetings/to-do")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/meetings/record")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/meetings/employees/" + avaId)).andExpect(status().isUnauthorized());
		mvc.perform(delete("/api/meetings/1")).andExpect(status().isUnauthorized());
		mvc.perform(delete("/api/meetings/assignments/1")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/meetings").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
		mvc.perform(put("/api/meetings/1").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/meetings/assignments").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
		mvc.perform(put("/api/meetings/assignments/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void onlyManagersAndUpAssignOrSeeTheRecord() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		long id = assignmentId(avaId);
		for (Cookie who : List.of(ava, rae)) {
			mvc.perform(get("/api/meetings/record").cookie(who)).andExpect(status().isForbidden());
			assign(who, miaId, "WEEKLY", null, raeId).andExpect(status().isForbidden());
			change(who, id, miaId, "MONTHLY", null).andExpect(status().isForbidden());
			mvc.perform(delete("/api/meetings/assignments/" + id).cookie(who)).andExpect(status().isForbidden());
		}
		assign(gm, maxId, "MONTHLY", null, raeId).andExpect(status().isCreated())
			.andExpect(jsonPath("$.assignments[*].employeeName").value(contains("Ava Stone", "Rae Cole")))
			.andExpect(jsonPath("$.assignments[1].nextDue").value(today.plusMonths(1).toString()));
	}

	@Test
	void managersAssignLikeGeneralManagersForPeopleRankedBelowThem() throws Exception {
		assign(owner, gmId, "WEEKLY", null, avaId, miaId).andExpect(status().isCreated());
		// Max sees who meets with Ava, but not other managers' own meetings; past notes stay with owners.
		mvc.perform(get("/api/meetings/record").cookie(max)).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignments[*].employeeName").value(contains("Ava Stone")))
			.andExpect(jsonPath("$.assignments[0].canChange").value(true))
			.andExpect(jsonPath("$.managers[*].name").value(contains("Gia Ray", "Max Hart", "Mia Lane")))
			.andExpect(jsonPath("$.employees[*].name").value(contains("Rae Cole")))
			.andExpect(jsonPath("$.history.length()").value(0));

		assign(max, maxId, "MONTHLY", null, raeId).andExpect(status().isCreated());
		change(max, assignmentId(avaId), miaId, "MONTHLY", null).andExpect(status().isOk());
		mvc.perform(delete("/api/meetings/assignments/" + assignmentId(raeId)).cookie(max)).andExpect(status().isOk());

		// Not other managers or themselves as the employee, not an owner as the manager, and not one an owner holds.
		change(max, assignmentId(miaId), maxId, "WEEKLY", null).andExpect(status().isForbidden());
		mvc.perform(delete("/api/meetings/assignments/" + assignmentId(miaId)).cookie(max)).andExpect(status().isForbidden());
		assign(max, gmId, "WEEKLY", null, maxId).andExpect(status().isForbidden());
		assign(max, ownerId, "WEEKLY", null, raeId).andExpect(status().isBadRequest());
		assign(owner, ownerId, "WEEKLY", null, raeId).andExpect(status().isCreated());
		change(max, assignmentId(raeId), maxId, "WEEKLY", null).andExpect(status().isForbidden());
	}

	@Test
	void aGeneralManagerOnlyHandlesPeopleRankedBelowThem() throws Exception {
		mvc.perform(get("/api/meetings/record").cookie(gm))
			.andExpect(jsonPath("$.managers[*].name").value(contains("Gia Ray", "Max Hart", "Mia Lane")))
			.andExpect(jsonPath("$.employees[*].name").value(contains("Ava Stone", "Max Hart", "Mia Lane", "Rae Cole")));
		// Not themselves as the employee, and not an owner as the manager.
		assign(gm, ownerId, "WEEKLY", null, gmId).andExpect(status().isBadRequest());
		assign(gm, ownerId, "WEEKLY", null, avaId).andExpect(status().isBadRequest());
		assign(owner, ownerId, "WEEKLY", null, gmId, maxId).andExpect(status().isCreated());

		// They see that the owner meets with Max, but can't change it, and don't see their own here.
		mvc.perform(get("/api/meetings/record").cookie(gm))
			.andExpect(jsonPath("$.assignments[*].employeeName").value(contains("Max Hart")))
			.andExpect(jsonPath("$.assignments[0].canChange").value(false));
		change(gm, assignmentId(maxId), gmId, "WEEKLY", null).andExpect(status().isForbidden());
		mvc.perform(delete("/api/meetings/assignments/" + assignmentId(gmId)).cookie(gm)).andExpect(status().isForbidden());
		// A general manager can take on a manager themselves.
		assign(gm, gmId, "MONTHLY", null, miaId).andExpect(status().isCreated());
	}

	@Test
	void onlyTheAssignedManagerRecordsMeetings() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		for (Cookie who : List.of(owner, gm, mia, ava, rae)) {
			record(who, avaId, today, NOTES).andExpect(status().isForbidden());
		}
		// Max isn't assigned to Rae.
		record(max, raeId, today, NOTES).andExpect(status().isForbidden());
		assertThat(meetings.count()).isZero();
		record(max, avaId, today, "  " + NOTES + "  ").andExpect(status().isCreated())
			.andExpect(jsonPath("$.notes").value(NOTES))
			.andExpect(jsonPath("$.managerName").value("Max Hart"))
			.andExpect(jsonPath("$.canEdit").value(true))
			.andExpect(jsonPath("$.canDelete").value(false));
	}

	@Test
	void notesAreReadByTheEmployeeTheirManagerAndOwnersOnly() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		assign(owner, miaId, "WEEKLY", null, raeId).andExpect(status().isCreated());
		record(max, avaId, today, NOTES).andExpect(status().isCreated());
		record(mia, raeId, today, "Front desk checklist").andExpect(status().isCreated());

		for (Cookie who : List.of(owner, max, ava)) {
			mvc.perform(get("/api/meetings/employees/" + avaId).cookie(who)).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].notes").value(NOTES));
		}
		for (Cookie who : List.of(gm, mia, rae)) {
			mvc.perform(get("/api/meetings/employees/" + avaId).cookie(who)).andExpect(status().isForbidden());
		}
		// Each employee's own page has only their own.
		mvc.perform(get("/api/meetings/mine").cookie(ava))
			.andExpect(jsonPath("$.people.length()").value(0))
			.andExpect(jsonPath("$.withMe.managerName").value("Max Hart"))
			.andExpect(jsonPath("$.meetings[*].notes").value(contains(NOTES)))
			.andExpect(jsonPath("$.meetings[0].canEdit").value(false));
		mvc.perform(get("/api/meetings/mine").cookie(rae))
			.andExpect(jsonPath("$.meetings[*].notes").value(contains("Front desk checklist")));
		// The record never carries notes; only owners get the list of people to look up.
		String gmRecord = mvc.perform(get("/api/meetings/record").cookie(gm)).andExpect(jsonPath("$.history.length()").value(0))
			.andReturn().getResponse().getContentAsString();
		assertThat(gmRecord).doesNotContain(NOTES);
		mvc.perform(get("/api/meetings/record").cookie(owner))
			.andExpect(jsonPath("$.history[*].name").value(contains("Ava Stone", "Rae Cole")));
	}

	@Test
	void customersAreKeptOut() throws Exception {
		setRole("rae@grove.test", Role.CUSTOMER);
		mvc.perform(get("/api/meetings/mine").cookie(rae)).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/to-do").cookie(rae)).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/employees/" + raeId).cookie(rae)).andExpect(status().isForbidden());
		assign(owner, maxId, "WEEKLY", null, raeId).andExpect(status().isBadRequest());
	}

	// ---- Assigning -----------------------------------------------------------

	@Test
	void assigningIsCheckedAndAllOrNothing() throws Exception {
		// A manager can't be given another manager, or themselves; a stylist can't be the manager.
		assign(owner, maxId, "WEEKLY", null, avaId, miaId).andExpect(status().isBadRequest())
			.andExpect(status().reason(containsString("Max Hart can't be assigned to meet with Mia Lane")));
		assign(owner, maxId, "WEEKLY", null, maxId).andExpect(status().isBadRequest());
		assign(owner, avaId, "WEEKLY", null, raeId).andExpect(status().isBadRequest());
		assign(owner, maxId, "WEEKLY", null).andExpect(status().isBadRequest());
		assign(owner, maxId, "WEEKLY", today.minusDays(1), avaId).andExpect(status().isBadRequest());
		assign(owner, maxId, "DAILY", null, avaId).andExpect(status().isBadRequest());
		assertThat(assignments.count()).isZero();

		assign(owner, maxId, "WEEKLY", today, avaId).andExpect(status().isCreated())
			.andExpect(jsonPath("$.assignments[0].status").value("DUE_TODAY"))
			.andExpect(jsonPath("$.employees[*].name").value(not(hasItem("Ava Stone"))));
		// One manager per employee at a time.
		assign(owner, miaId, "WEEKLY", null, raeId, avaId).andExpect(status().isConflict());
		assertThat(assignments.count()).isEqualTo(1);
		assertThat(bodies(maxId)).containsExactly("Meet weekly with Ava Stone.");
	}

	@Test
	void changingTheManagerMovesTheWorkAndTheNotes() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		long meetingId = id(record(max, avaId, today.minusDays(3), NOTES).andExpect(status().isCreated()));
		change(gm, assignmentId(avaId), miaId, "MONTHLY", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignments[0].managerName").value("Mia Lane"))
			.andExpect(jsonPath("$.assignments[0].nextDue").value(today.minusDays(3).plusMonths(1).toString()));

		mvc.perform(get("/api/meetings/mine").cookie(mia)).andExpect(jsonPath("$.people[*].employeeName").value(contains("Ava Stone")));
		mvc.perform(get("/api/meetings/employees/" + avaId).cookie(mia)).andExpect(jsonPath("$[0].managerName").value("Max Hart"))
			.andExpect(jsonPath("$[0].canEdit").value(false));
		assertThat(bodies(miaId)).containsExactly("Meet monthly with Ava Stone.");
		// Max is done: no list, no notes, no changes.
		mvc.perform(get("/api/meetings/mine").cookie(max)).andExpect(jsonPath("$.people.length()").value(0));
		mvc.perform(get("/api/meetings/employees/" + avaId).cookie(max)).andExpect(status().isForbidden());
		edit(max, meetingId, today, "Changed").andExpect(status().isForbidden());
		edit(mia, meetingId, today, "Changed").andExpect(status().isForbidden());
	}

	@Test
	void endingStopsTheTaskAndKeepsTheRecord() throws Exception {
		assign(owner, maxId, "WEEKLY", today, avaId).andExpect(status().isCreated());
		record(max, avaId, today, NOTES).andExpect(status().isCreated());
		long id = assignmentId(avaId);
		mvc.perform(delete("/api/meetings/assignments/" + id).cookie(gm)).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignments.length()").value(0))
			.andExpect(jsonPath("$.employees[*].name").value(hasItem("Ava Stone")));
		mvc.perform(delete("/api/meetings/assignments/" + id).cookie(gm)).andExpect(status().isNotFound());
		record(max, avaId, today.minusDays(1), NOTES).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/mine").cookie(ava)).andExpect(jsonPath("$.withMe").value(nullValue()))
			.andExpect(jsonPath("$.meetings.length()").value(1));
		for (Cookie who : List.of(owner, max)) {
			mvc.perform(get("/api/meetings/employees/" + avaId).cookie(who)).andExpect(jsonPath("$.length()").value(1));
		}

		// Starting again uses the new first due date, and still shows when they last met.
		assign(owner, miaId, "MONTHLY", today.plusDays(5), avaId).andExpect(status().isCreated())
			.andExpect(jsonPath("$.assignments[0].nextDue").value(today.plusDays(5).toString()))
			.andExpect(jsonPath("$.assignments[0].lastMeeting").value(today.toString()))
			.andExpect(jsonPath("$.assignments[0].started").value(false));
	}

	// ---- Due dates, to-dos and reminders -------------------------------------

	@Test
	void dueDatesFollowTheLastMeetingAndDriveTheToDoList() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		assign(owner, maxId, "MONTHLY", null, raeId).andExpect(status().isCreated());
		// Due in a week: on the list. Due in a month: not yet.
		mvc.perform(get("/api/meetings/to-do").cookie(max)).andExpect(jsonPath("$[*].employeeName").value(contains("Ava Stone")));
		mvc.perform(get("/api/meetings/to-do").cookie(ava)).andExpect(jsonPath("$.length()").value(0));

		firstDue(avaId, today.minusDays(10));
		firstDue(raeId, today.minusDays(2));
		mvc.perform(get("/api/meetings/to-do").cookie(max))
			.andExpect(jsonPath("$[*].employeeName").value(contains("Ava Stone", "Rae Cole")))
			.andExpect(jsonPath("$[*].status").value(contains("OVERDUE", "OVERDUE")));

		// An 8-day-old meeting still leaves this week's overdue by a day; one today settles it.
		record(max, avaId, today.minusDays(8), NOTES).andExpect(status().isCreated());
		mvc.perform(get("/api/meetings/to-do").cookie(max)).andExpect(jsonPath("$[0].nextDue").value(today.minusDays(2).toString()))
			.andExpect(jsonPath("$[1].nextDue").value(today.minusDays(1).toString()));
		record(max, avaId, today, NOTES).andExpect(status().isCreated());
		record(max, raeId, today, NOTES).andExpect(status().isCreated());
		mvc.perform(get("/api/meetings/mine").cookie(max))
			.andExpect(jsonPath("$.people[*].nextDue").value(contains(today.plusDays(7).toString(), today.plusMonths(1).toString())))
			.andExpect(jsonPath("$.people[*].status").value(contains("UPCOMING", "UPCOMING")));
	}

	@Test
	void theFirstDueDateMovesOnlyUntilTheFirstMeeting() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		long id = assignmentId(avaId);
		change(owner, id, maxId, "WEEKLY", today.plusDays(2)).andExpect(jsonPath("$.assignments[0].nextDue").value(today.plusDays(2).toString()));
		record(max, avaId, today, NOTES).andExpect(status().isCreated());
		change(owner, id, maxId, "WEEKLY", today.plusDays(20)).andExpect(jsonPath("$.assignments[0].nextDue").value(today.plusDays(7).toString()));
	}

	@Test
	void managersAreRemindedWhenDueThenWeeklyWhileOverdue() throws Exception {
		assign(owner, maxId, "WEEKLY", today, avaId, raeId).andExpect(status().isCreated());
		inbox.deleteAll();
		service.remind(today.minusDays(1));
		assertThat(bodies(maxId)).isEmpty();
		service.remind(today);
		assertThat(bodies(maxId)).containsExactly("Ava Stone (today), Rae Cole (today)");
		service.remind(today.plusDays(3));
		assertThat(bodies(maxId)).hasSize(1);
		service.remind(today.plusDays(7));
		assertThat(bodies(maxId)).hasSize(2).anyMatch(b -> b.contains("Ava Stone (was due "));
		assertThat(inbox.count()).isEqualTo(2);
	}

	@Test
	void leaveAndRoleChangesShowOnTheRecord() throws Exception {
		assign(owner, maxId, "WEEKLY", today, avaId, raeId).andExpect(status().isCreated());
		User a = users.findById(avaId).orElseThrow();
		a.setInactiveSince(today);
		users.save(a);
		mvc.perform(get("/api/meetings/to-do").cookie(max)).andExpect(jsonPath("$[*].employeeName").value(contains("Rae Cole")));

		// Max steps down: he loses access, and the record says someone new is needed.
		setRole("max@grove.test", Role.STYLIST);
		mvc.perform(get("/api/meetings/record").cookie(owner))
			.andExpect(jsonPath("$.assignments[*].status").value(contains("NEEDS_MANAGER", "NEEDS_MANAGER")));
		mvc.perform(get("/api/meetings/mine").cookie(max)).andExpect(jsonPath("$.people.length()").value(0));
		record(max, raeId, today, NOTES).andExpect(status().isForbidden());
		mvc.perform(get("/api/meetings/employees/" + raeId).cookie(max)).andExpect(status().isForbidden());
	}

	// ---- Recording -----------------------------------------------------------

	@Test
	void aMeetingNeedsADateAndNotesAndTheEmployeeIsTold() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		record(max, avaId, today.plusDays(1), NOTES).andExpect(status().isBadRequest());
		record(max, avaId, today.minusYears(1).minusDays(1), NOTES).andExpect(status().isBadRequest());
		record(max, avaId, null, NOTES).andExpect(status().isBadRequest());
		record(max, avaId, today, "   ").andExpect(status().isBadRequest());
		record(max, avaId, today, "x".repeat(4001)).andExpect(status().isBadRequest());
		record(max, avaId, today, NOTES).andExpect(status().isCreated());
		record(max, avaId, today, "Again").andExpect(status().isConflict());
		// The notification doesn't repeat the notes.
		assertThat(bodies(avaId)).hasSize(1).allMatch(b -> b.startsWith("Max Hart added notes") && !b.contains(NOTES));
	}

	@Test
	void theManagerCanFixTheirNotesAndOnlyOwnersDelete() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		long id = id(record(max, avaId, today.minusDays(1), NOTES).andExpect(status().isCreated())
			.andExpect(jsonPath("$.editedAt").value(nullValue())));
		record(max, avaId, today, "Another").andExpect(status().isCreated());
		for (Cookie who : List.of(owner, gm, mia, ava)) edit(who, id, today, "Changed").andExpect(status().isForbidden());
		edit(max, id, today, "Changed").andExpect(status().isConflict());
		edit(max, id, today.minusDays(2), "Fixed").andExpect(status().isOk())
			.andExpect(jsonPath("$.notes").value("Fixed"))
			.andExpect(jsonPath("$.editedAt").value(not(nullValue())));

		for (Cookie who : List.of(gm, max, ava)) {
			mvc.perform(delete("/api/meetings/" + id).cookie(who)).andExpect(status().isForbidden());
		}
		mvc.perform(delete("/api/meetings/" + id).cookie(owner)).andExpect(status().isNoContent());
		mvc.perform(delete("/api/meetings/" + id).cookie(owner)).andExpect(status().isNotFound());
	}

	@Test
	void deletingAccountsClearsTheirOwnMeetingsAndKeepsOnesTheyHeld() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId, raeId).andExpect(status().isCreated());
		record(max, avaId, today, NOTES).andExpect(status().isCreated());
		record(max, raeId, today, NOTES).andExpect(status().isCreated());
		mvc.perform(delete("/api/admin/team/" + raeId).cookie(owner)).andExpect(status().isNoContent());
		mvc.perform(delete("/api/admin/team/" + maxId).cookie(owner)).andExpect(status().isNoContent());
		mvc.perform(get("/api/meetings/record").cookie(owner))
			.andExpect(jsonPath("$.assignments[*].managerName").value(contains("Former employee")))
			.andExpect(jsonPath("$.assignments[0].status").value("NEEDS_MANAGER"))
			.andExpect(jsonPath("$.history[*].name").value(containsInAnyOrder("Ava Stone")));
		mvc.perform(get("/api/meetings/mine").cookie(ava)).andExpect(jsonPath("$.meetings[0].managerName").value("Former employee"));
		// A general manager can give it to someone new.
		change(gm, assignmentId(avaId), miaId, "WEEKLY", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignments[0].managerName").value("Mia Lane"));
	}

	// ---- Numbers since the last review ---------------------------------------

	@Test
	void numbersCompareSinceTheLastReviewWithThePeriodBeforeIt() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		User a = users.findById(avaId).orElseThrow();
		a.setSalonUltimateName("Ava Stone");
		users.save(a);
		// The last finished Friday. Reviews on the Fridays one and three weeks before it.
		LocalDate friday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
		record(max, avaId, friday.minusWeeks(3), NOTES).andExpect(status().isCreated());
		record(max, avaId, friday.minusWeeks(1), NOTES).andExpect(status().isCreated());
		week("Ava Stone", friday, "1200", "30", 24);
		week("Ava Stone", friday.minusWeeks(1), "1100", "20", 22);
		week("Ava Stone", friday.minusWeeks(2), "900", "20", 18);
		week("Ava Stone", friday.minusWeeks(3), "5000", "20", 90); // Before the previous period.
		week("Someone Else", friday, "9999", "30", 99);
		callIns.save(new CallIn(avaId, friday.minusWeeks(2), null, maxId, null));

		numbers(max, avaId).andExpect(status().isOk())
			.andExpect(jsonPath("$.linked").value(true))
			.andExpect(jsonPath("$.lastMeeting").value(friday.minusWeeks(1).toString()))
			.andExpect(jsonPath("$.beforeIsReview").value(true))
			.andExpect(jsonPath("$.since.weeks").value(1))
			.andExpect(jsonPath("$.before.weeks").value(2))
			.andExpect(jsonPath("$.lines[0].label").value("Service sales"))
			.andExpect(jsonPath("$.lines[0].since").value(1200.0))
			.andExpect(jsonPath("$.lines[0].before").value(1000.0))
			.andExpect(jsonPath("$.lines[?(@.label=='PPH')].since").value(contains(40.0)))
			.andExpect(jsonPath("$.lines[?(@.label=='PPH')].before").value(contains(50.0)))
			.andExpect(jsonPath("$.lines[?(@.label=='Clients')].before").value(contains(20.0)))
			.andExpect(jsonPath("$.lines[?(@.label=='Call ins')].since").value(contains(0)))
			.andExpect(jsonPath("$.lines[?(@.label=='Call ins')].before").value(contains(1)))
			// Nothing recorded for colors in either period, so no row of blanks.
			.andExpect(jsonPath("$.lines[*].label").value(not(hasItem("Colors"))));

		// Right after a review there's nothing since, and the period before it is still there.
		if (!today.equals(friday.minusWeeks(1))) record(max, avaId, today, NOTES).andExpect(status().isCreated());
		numbers(max, avaId).andExpect(jsonPath("$.since.weeks").value(0)).andExpect(jsonPath("$.lines[0].since").value(nullValue()))
			.andExpect(jsonPath("$.lines[0].before").value(1200.0));
	}

	@Test
	void numbersIncludeEachOfTheLastEightFinishedWeeks() throws Exception {
		assign(owner, maxId, "WEEKLY", null, avaId).andExpect(status().isCreated());
		User a = users.findById(avaId).orElseThrow();
		a.setSalonUltimateName("Ava Stone");
		users.save(a);
		LocalDate friday = statsService.latestCompleteWeek().plusDays(6);
		week("Ava Stone", friday, "1200", "30", 24);
		week("Ava Stone", friday.minusWeeks(1), "0", "0", 0); // Didn't work.
		week("Ava Stone", friday.minusWeeks(7), "800", "20", 16);
		week("Ava Stone", friday.minusWeeks(8), "7777", "20", 70); // Too long ago.

		numbers(max, avaId).andExpect(status().isOk())
			.andExpect(jsonPath("$.weeks.length()").value(8))
			.andExpect(jsonPath("$.weeks[0]").value(friday.minusWeeks(7).minusDays(6).toString()))
			.andExpect(jsonPath("$.weeks[7]").value(friday.minusDays(6).toString()))
			.andExpect(jsonPath("$.lines[0].label").value("Service sales"))
			.andExpect(jsonPath("$.lines[0].weekly").value(contains(800.0, null, null, null, null, null, null, 1200.0)))
			.andExpect(jsonPath("$.lines[?(@.label=='PPH')].weekly[7]").value(contains(40.0)));
	}

	@Test
	void numbersAreOnlyForTheAssignedManagerAndWorkBeforeTheFirstReview() throws Exception {
		assign(owner, maxId, "MONTHLY", null, avaId).andExpect(status().isCreated());
		mvc.perform(get("/api/meetings/employees/" + avaId + "/numbers")).andExpect(status().isUnauthorized());
		for (Cookie who : List.of(owner, gm, mia, ava, rae)) numbers(who, avaId).andExpect(status().isForbidden());
		numbers(max, avaId).andExpect(status().isOk())
			.andExpect(jsonPath("$.linked").value(false))
			.andExpect(jsonPath("$.lastMeeting").value(nullValue()))
			.andExpect(jsonPath("$.beforeIsReview").value(false))
			.andExpect(jsonPath("$.since.from").value(today.minusMonths(1).plusDays(1).toString()))
			.andExpect(jsonPath("$.lines[*].label").value(contains("Call ins", "Training videos watched")));
	}

	// ---- Topics owners want brought up ----------------------------------------

	@Test
	void onlyOwnersSetTopicsAndTheyAreChecked() throws Exception {
		mvc.perform(get("/api/meetings/topics")).andExpect(status().isUnauthorized());
		for (Cookie who : List.of(gm, max, ava, rae)) {
			addTopic(who, "Retail goals", null).andExpect(status().isForbidden());
			mvc.perform(get("/api/meetings/topics").cookie(who)).andExpect(status().isForbidden());
		}
		addTopic(owner, "  ", null).andExpect(status().isBadRequest());
		addTopic(owner, "x".repeat(501), null).andExpect(status().isBadRequest());
		// An owner isn't someone meetings are held with.
		addTopic(owner, "Retail goals", ownerId).andExpect(status().isBadRequest());
		long id = id(addTopic(owner, "  Retail goals  ", null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.text").value("Retail goals"))
			.andExpect(jsonPath("$.employeeName").value(nullValue()))
			.andExpect(jsonPath("$.addedBy").value("Owner Person")));
		mvc.perform(delete("/api/meetings/topics/" + id).cookie(gm)).andExpect(status().isForbidden());
		mvc.perform(delete("/api/meetings/topics/" + id).cookie(owner)).andExpect(status().isNoContent());
		mvc.perform(delete("/api/meetings/topics/" + id).cookie(owner)).andExpect(status().isNotFound());
	}

	@Test
	void topicsShowOnTheManagersFormUntilCheckedOff() throws Exception {
		assign(owner, maxId, "MONTHLY", null, avaId, raeId).andExpect(status().isCreated());
		addTopic(owner, "New booking rules", null).andExpect(status().isCreated());
		addTopic(owner, "Running late on color", avaId).andExpect(status().isCreated());

		for (Cookie who : List.of(owner, gm, mia, ava, rae)) topicsFor(who, avaId).andExpect(status().isForbidden());
		topicsFor(max, avaId).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].text").value(contains("New booking rules", "Running late on color")))
			.andExpect(jsonPath("$[*].forEveryone").value(contains(true, false)));
		topicsFor(max, raeId).andExpect(jsonPath("$[*].text").value(contains("New booking rules")));
		// Every employee can be picked, and a topic for everyone waits for all of them, assigned or not.
		mvc.perform(get("/api/meetings/topics").cookie(owner))
			.andExpect(jsonPath("$.people[*].name").value(contains("Ava Stone", "Gia Ray", "Max Hart", "Mia Lane", "Rae Cole")))
			.andExpect(jsonPath("$.topics[*].text").value(contains("Running late on color", "New booking rules")))
			.andExpect(jsonPath("$.topics[0].employeeName").value("Ava Stone"))
			.andExpect(jsonPath("$.topics[1].waitingWith").value(contains("Ava Stone", "Gia Ray", "Max Hart", "Mia Lane", "Rae Cole")));

		long everyoneTopic = ((Number) JsonPath.read(topicsFor(max, raeId).andReturn().getResponse().getContentAsString(), "$[0].id")).longValue();
		long avaTopic = ((Number) JsonPath.read(topicsFor(max, avaId).andReturn().getResponse().getContentAsString(), "$[1].id")).longValue();

		// A meeting without checking anything off leaves them for next time.
		record(max, raeId, today.minusDays(1), NOTES).andExpect(status().isCreated());
		topicsFor(max, raeId).andExpect(jsonPath("$[*].text").value(contains("New booking rules")));
		// Checking them off clears them for that person only; another person's topic id is ignored.
		recordWithTopics(max, avaId, today, NOTES, everyoneTopic, avaTopic).andExpect(status().isCreated());
		topicsFor(max, avaId).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
		topicsFor(max, raeId).andExpect(jsonPath("$[*].text").value(contains("New booking rules")));
		recordWithTopics(max, raeId, today, NOTES, avaTopic).andExpect(status().isCreated());
		topicsFor(max, raeId).andExpect(jsonPath("$[*].text").value(contains("New booking rules")));
		mvc.perform(get("/api/meetings/topics").cookie(owner))
			.andExpect(jsonPath("$.topics[0].waitingWith").isEmpty())
			.andExpect(jsonPath("$.topics[1].waitingWith").value(contains("Gia Ray", "Max Hart", "Mia Lane", "Rae Cole")));

		// One for someone with no manager yet waits for whoever is assigned to them.
		addTopic(owner, "Moving to full time", miaId).andExpect(status().isCreated()).andExpect(jsonPath("$.employeeName").value("Mia Lane"));

		// One added after her meeting waits for the next one.
		addTopic(owner, "Holiday hours", null).andExpect(status().isCreated());
		topicsFor(max, avaId).andExpect(jsonPath("$[*].text").value(contains("Holiday hours")));
		// Removing a topic takes its check-offs with it.
		mvc.perform(delete("/api/meetings/topics/" + everyoneTopic).cookie(owner)).andExpect(status().isNoContent());
	}

	// ---- Helpers -------------------------------------------------------------

	private ResultActions addTopic(Cookie who, String text, Long employeeId) throws Exception {
		return mvc.perform(post("/api/meetings/topics").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\":\"" + text + "\",\"employeeId\":" + employeeId + "}"));
	}

	private ResultActions recordWithTopics(Cookie who, long employeeId, LocalDate date, String notes, long... topicIds) throws Exception {
		return mvc.perform(post("/api/meetings").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"employeeId\":" + employeeId + ",\"date\":" + json(date) + ",\"notes\":\"" + notes + "\",\"topicIds\":["
				+ Arrays.stream(topicIds).mapToObj(String::valueOf).collect(Collectors.joining(",")) + "]}"));
	}

	private ResultActions topicsFor(Cookie who, long employeeId) throws Exception {
		return mvc.perform(get("/api/meetings/employees/" + employeeId + "/topics").cookie(who));
	}

	private ResultActions assign(Cookie who, long managerId, String frequency, LocalDate firstDue, long... employees) throws Exception {
		return mvc.perform(post("/api/meetings/assignments").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"managerId\":" + managerId + ",\"frequency\":\"" + frequency + "\",\"firstDue\":" + json(firstDue) + ",\"employeeIds\":["
				+ Arrays.stream(employees).mapToObj(String::valueOf).collect(Collectors.joining(",")) + "]}"));
	}

	private ResultActions change(Cookie who, long id, long managerId, String frequency, LocalDate firstDue) throws Exception {
		return mvc.perform(put("/api/meetings/assignments/" + id).cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"managerId\":" + managerId + ",\"frequency\":\"" + frequency + "\",\"firstDue\":" + json(firstDue) + "}"));
	}

	private ResultActions record(Cookie who, long employeeId, LocalDate date, String notes) throws Exception {
		return mvc.perform(post("/api/meetings").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"employeeId\":" + employeeId + ",\"date\":" + json(date) + ",\"notes\":\"" + notes + "\"}"));
	}

	private ResultActions edit(Cookie who, long id, LocalDate date, String notes) throws Exception {
		return mvc.perform(put("/api/meetings/" + id).cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"date\":" + json(date) + ",\"notes\":\"" + notes + "\"}"));
	}

	private ResultActions numbers(Cookie who, long employeeId) throws Exception {
		return mvc.perform(get("/api/meetings/employees/" + employeeId + "/numbers").cookie(who));
	}

	private void week(String name, LocalDate friday, String sales, String hours, int clients) {
		WeeklyStat s = new WeeklyStat();
		s.setSuName(name);
		s.setWeekStart(friday.minusDays(6));
		s.setServiceSales(new BigDecimal(sales));
		s.setNetServiceSales(new BigDecimal(sales));
		s.setFloorHours(new BigDecimal(hours));
		s.setClients(clients);
		stats.save(s);
	}

	private static String json(LocalDate d) {
		return d == null ? "null" : "\"" + d + "\"";
	}

	private static long id(ResultActions r) throws Exception {
		return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private long assignmentId(long employeeId) {
		return assignments.findFirstByEmployeeIdAndEndedAtIsNull(employeeId).orElseThrow().getId();
	}

	private void firstDue(long employeeId, LocalDate due) {
		MeetingAssignment a = assignments.findFirstByEmployeeIdAndEndedAtIsNull(employeeId).orElseThrow();
		a.setFirstDue(due);
		assignments.save(a);
	}

	private List<String> bodies(long userId) {
		return inbox.findAll().stream().filter(n -> n.getUserId().equals(userId)).map(UserNotification::getBody).toList();
	}

	private long setRole(String email, Role role) {
		User u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		return users.save(u).getUserId();
	}

	private void clear() {
		topicsDone.deleteAll();
		topics.deleteAll();
		stats.deleteAll();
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
