package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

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
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.TemplateModRepository;
import com.grove.Repository.TemplateNoteRepository;
import com.grove.Repository.TemplateShiftRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;

/** The salon's usual week: who can see and change it, and what it accepts. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScheduleTemplateTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired ShiftRepository shifts;
	@Autowired TemplateShiftRepository templateShifts;
	@Autowired TemplateNoteRepository templateNotes;
	@Autowired TemplateModRepository templateMods;
	@Autowired AppSettingRepository settings;
	@MockBean JavaMailSender mailSender;

	private Cookie owner;
	private Cookie gm;
	private Cookie manager;
	private long giaId;
	private long maxId;
	private long avaId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person", Role.OWNER);
		gm = signUp("gia@grove.test", "Gia", "Ray", Role.GENERAL_MANAGER);
		manager = signUp("max@grove.test", "Max", "Hart", Role.MANAGER);
		signUp("ava@grove.test", "Ava", "Stone", Role.STYLIST);
		giaId = idOf("gia@grove.test");
		maxId = idOf("max@grove.test");
		avaId = idOf("ava@grove.test");
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void savingReplacesTheWholeTemplateAndLeavesWeeksAlone() throws Exception {
		save(owner, work(avaId, 0, "09:00", "17:00") + "," + off(avaId, 6) + "," + work(maxId, 2, "16:00", "20:00"),
				"\"" + avaId + "\":\"Prefers mornings\"", mod(0, maxId) + "," + mod(1, giaId))
			.andExpect(status().isOk());
		mvc.perform(get("/api/schedule/template").cookie(gm))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.roster[*].name").value(contains("Ava Stone", "Gia Ray", "Max Hart")))
			.andExpect(jsonPath("$.shifts.length()").value(3))
			.andExpect(jsonPath("$.notes['" + avaId + "']").value("Prefers mornings"))
			.andExpect(jsonPath("$.managersOnDuty[*].userId").value(contains((int) maxId, (int) giaId)));

		save(gm, work(avaId, 0, "10:00", "14:00") + "," + off(avaId, 1), "", mod(0, giaId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.shifts.length()").value(2))
			.andExpect(jsonPath("$.shifts[0].start").value("10:00:00"))
			.andExpect(jsonPath("$.shifts[1].type").value("REQUESTED_OFF"))
			.andExpect(jsonPath("$.shifts[1].start").doesNotExist())
			.andExpect(jsonPath("$.notes").isEmpty())
			.andExpect(jsonPath("$.managersOnDuty.length()").value(1));
		assertThat(shifts.count()).isZero();
	}

	@Test
	void onlyPeopleWhoBuildOrApproveTheScheduleGetIt() throws Exception {
		mvc.perform(get("/api/schedule/template")).andExpect(status().isUnauthorized());
		for (Role role : new Role[] {Role.LEAD, Role.STYLIST, Role.RECEPTIONIST, Role.CUSTOMER}) {
			Cookie c = signUp(role.name().toLowerCase() + "2@grove.test", "Pat", "Two", role);
			mvc.perform(get("/api/schedule/template").cookie(c)).andExpect(status().isForbidden());
			save(c, "", "", "").andExpect(status().isForbidden());
		}
		// Managers build the schedule, so they get the template too.
		mvc.perform(get("/api/schedule/template").cookie(manager)).andExpect(status().isOk());
		// It follows the owner's Settings.
		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"roles\":{\"EDIT_SCHEDULE\":[\"MANAGER\"],\"APPROVE_SCHEDULE\":[]}}"))
			.andExpect(status().isOk());
		save(manager, work(avaId, 3, "10:00", "15:00"), "", "").andExpect(status().isOk());
		mvc.perform(get("/api/schedule/template").cookie(gm)).andExpect(status().isForbidden());
	}

	@Test
	void badTemplatesAreRejectedAndTheSavedOneStays() throws Exception {
		save(owner, work(avaId, 0, "09:00", "17:00"), "", "").andExpect(status().isOk());
		String[] bad = {
			work(avaId, 7, "09:00", "17:00"),
			work(avaId, 1, "17:00", "09:00"),
			work(avaId, 1, "09:00", "12:00") + "," + off(avaId, 1),
			work(idOf("owner@grove.test"), 1, "09:00", "17:00"),
		};
		for (String s : bad) save(owner, s, "", "").andExpect(status().isBadRequest());
		save(owner, "", "", mod(0, avaId)).andExpect(status().isBadRequest());
		save(owner, "", "", mod(0, maxId) + "," + mod(0, giaId)).andExpect(status().isBadRequest());
		save(owner, "", "\"" + avaId + "\":\"" + "x".repeat(501) + "\"", "").andExpect(status().isBadRequest());
		assertThat(templateShifts.count()).isEqualTo(1);
	}

	@Test
	void timeAwayKeepsTheirRowAndDeletingTheAccountRemovesIt() throws Exception {
		save(owner, work(maxId, 0, "09:00", "17:00"), "\"" + maxId + "\":\"Every other weekend\"", mod(0, maxId))
			.andExpect(status().isOk());
		var max = users.findByEmail("max@grove.test").orElseThrow();
		max.setInactiveSince(LocalDate.now());
		users.save(max);
		mvc.perform(get("/api/schedule/template").cookie(owner)).andExpect(jsonPath("$.shifts.length()").value(1));

		mvc.perform(delete("/api/admin/team/" + maxId).cookie(owner)).andExpect(status().is2xxSuccessful());
		assertThat(templateShifts.count() + templateNotes.count() + templateMods.count()).isZero();
	}

	@Test
	void someoneCanBeTakenOffAndAddedBack() throws Exception {
		save(owner, work(avaId, 0, "09:00", "17:00") + "," + work(maxId, 0, "09:00", "17:00"), "\"" + maxId + "\":\"Weekends\"", "")
			.andExpect(jsonPath("$.removed").isEmpty());
		mvc.perform(put("/api/schedule/template").cookie(gm).contentType(MediaType.APPLICATION_JSON)
				.content("{\"shifts\":[" + work(avaId, 0, "09:00", "17:00") + "],\"notes\":{\"" + maxId + "\":\"Weekends\"},\"managersOnDuty\":[],\"removed\":[" + maxId + ",999999]}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.removed").value(contains((int) maxId)))
			.andExpect(jsonPath("$.shifts.length()").value(1))
			.andExpect(jsonPath("$.notes").isEmpty());
		// Someone new still gets a row, and a save that doesn't mention it keeps him off.
		signUp("lou@grove.test", "Lou", "Park", Role.STYLIST);
		save(owner, "", "", "").andExpect(jsonPath("$.removed").value(contains((int) maxId)))
			.andExpect(jsonPath("$.roster.length()").value(4));
		save(owner, work(maxId, 0, "09:00", "17:00"), "", "").andExpect(status().isBadRequest());

		mvc.perform(put("/api/schedule/template").cookie(owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"shifts\":[" + work(maxId, 0, "09:00", "17:00") + "],\"notes\":{},\"managersOnDuty\":[],\"removed\":[]}"))
			.andExpect(jsonPath("$.removed").isEmpty()).andExpect(jsonPath("$.shifts.length()").value(1));
	}

	private static String work(long userId, int day, String start, String end) {
		return "{\"userId\":" + userId + ",\"day\":" + day + ",\"type\":\"WORK\",\"start\":\"" + start + "\",\"end\":\"" + end + "\"}";
	}

	private static String off(long userId, int day) {
		return "{\"userId\":" + userId + ",\"day\":" + day + ",\"type\":\"REQUESTED_OFF\"}";
	}

	private static String mod(int day, long userId) {
		return "{\"day\":" + day + ",\"userId\":" + userId + "}";
	}

	private ResultActions save(Cookie who, String shiftsJson, String notesJson, String modsJson) throws Exception {
		return mvc.perform(put("/api/schedule/template").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"shifts\":[" + shiftsJson + "],\"notes\":{" + notesJson + "},\"managersOnDuty\":[" + modsJson + "]}"));
	}

	private long idOf(String email) {
		return users.findByEmail(email).orElseThrow().getUserId();
	}

	private void clear() {
		templateMods.deleteAll();
		templateNotes.deleteAll();
		templateShifts.deleteAll();
		settings.findAll().stream().filter(s -> s.getKey().startsWith("permission.") || s.getKey().startsWith("schedule.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
	}

	private Cookie signUp(String email, String first, String last, Role role) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
					+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		users.save(u);
		return c;
	}
}
