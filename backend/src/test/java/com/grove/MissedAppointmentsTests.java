package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.Cookie;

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

import com.grove.Domain.MissedAppointment;
import com.grove.Domain.MissedAppointment.Kind;
import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.MissedAppointmentRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SalonUltimateClient;
import com.grove.Service.SessionService;

/** No-shows and last-minute cancellations. Made-up clients and report pages only. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MissedAppointmentsTests {

	private static final DateTimeFormatter US = DateTimeFormatter.ofPattern("MM/dd/yyyy");

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired MissedAppointmentRepository missed;
	@Autowired AppSettingRepository settings;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	private final LocalDate today = LocalDate.now(ZoneId.of("America/Chicago"));

	@BeforeEach
	void clean() throws Exception {
		missed.deleteAll();
		for (String k : new String[] { "missed.oldest", "missed.refreshedOn", "missed.refreshedAt", "missed.problem", "permission.VIEW_MISSED" }) {
			settings.findById(k).ifPresent(settings::delete);
		}
		sessions.deleteAll();
		users.deleteAll();
		when(salonUltimate.isConfigured()).thenReturn(true);
		when(salonUltimate.missedPages(any(), any(), any())).thenAnswer(inv -> {
			Map<LocalDate, String> books = new LinkedHashMap<>();
			for (Object d : (Collection<?>) inv.getArgument(2)) {
				LocalDate day = (LocalDate) d;
				books.put(day, day.equals(today.minusDays(1)) ? NO_SHOW_BOOK : book(""));
			}
			return new SalonUltimateClient.MissedPages(audit(), books, EMPLOYEES);
		});
		when(salonUltimate.appointmentBook(any())).thenAnswer(inv ->
			today.plusDays(1).equals(inv.getArgument(0)) ? BOOKED_TOMORROW : book(""));
	}

	@Test
	void managersSeeWhoMissesAppointments() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");

		mvc.perform(post("/api/missed/refresh").cookie(ava)).andExpect(status().isForbidden());
		mvc.perform(get("/api/missed").cookie(ava)).andExpect(status().isForbidden());

		mvc.perform(post("/api/missed/refresh").cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.problem").doesNotExist())
			.andExpect(jsonPath("$.coveredFrom").value(today.minusDays(2).toString()))
			.andExpect(jsonPath("$.noShows").value(1))
			.andExpect(jsonPath("$.noShowValue").value(100))
			// Two cancellations in time to count; one a week ahead doesn't.
			.andExpect(jsonPath("$.lateCancels").value(2))
			// Newest miss first: Pat cancelled at 3 PM today, Kim at 9 AM.
			.andExpect(jsonPath("$.clients[0].name").value("Pat Lee"))
			.andExpect(jsonPath("$.clients[0].noShows").value(1))
			.andExpect(jsonPath("$.clients[0].lateCancels").value(1))
			.andExpect(jsonPath("$.clients[0].visits.length()").value(2))
			.andExpect(jsonPath("$.clients[1].name").value("Kim Fox"))
			.andExpect(jsonPath("$.stylists[*].name").value(org.hamcrest.Matchers.contains("Ava Stone", "Bo Hart")))
			// A cut and color cancelled together count as one visit.
			.andExpect(jsonPath("$.clients[0].visits[0].kind").value("LATE_CANCEL"))
			.andExpect(jsonPath("$.clients[0].visits[0].services").value("Cut, Color"))
			.andExpect(jsonPath("$.clients[0].visits[0].stylist").value("Ava Stone"))
			.andExpect(jsonPath("$.clients[0].visits[0].noticeMinutes").value(120))
			.andExpect(jsonPath("$.clients[0].visits[0].online").value(true))
			.andExpect(jsonPath("$.clients[0].visits[1].kind").value("NO_SHOW"))
			.andExpect(jsonPath("$.clients[0].visits[1].services").value("Cut, Color"))
			// Cancelled after the appointment should have started.
			.andExpect(jsonPath("$.clients[1].name").value("Kim Fox"))
			.andExpect(jsonPath("$.clients[1].visits[0].noticeMinutes").value(-15))
			.andExpect(jsonPath("$.clients[1].visits[0].online").value(false))
			.andExpect(jsonPath("$.stylists[0].name").value("Ava Stone"))
			.andExpect(jsonPath("$.stylists[0].noShows").value(1))
			// Pat is booked tomorrow; Lou has never missed.
			.andExpect(jsonPath("$.bookedSoon.length()").value(1))
			.andExpect(jsonPath("$.bookedSoon[0].clientName").value("Pat Lee"))
			.andExpect(jsonPath("$.bookedSoon[0].date").value(today.plusDays(1).toString()));

		// The Home page's list: just who is booked soon, and only for people with access.
		mvc.perform(get("/api/missed/booked-soon").cookie(ava)).andExpect(status().isForbidden());
		mvc.perform(get("/api/missed/booked-soon").cookie(owner))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].clientName").value("Pat Lee"))
			.andExpect(jsonPath("$[0].noShows").value(1));

		// Pulling the same days again replaces them rather than adding duplicates.
		mvc.perform(post("/api/missed/refresh").cookie(owner)).andExpect(jsonPath("$.lateCancels").value(2));
		assertThat(missed.count()).isEqualTo(3);

		mvc.perform(get("/api/missed").param("days", "2").cookie(owner)).andExpect(status().isBadRequest());
	}

	@Test
	void cancellationsSavedUnderTheOldDayCutoffNoLongerCount() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		missed.save(new MissedAppointment(Kind.LATE_CANCEL, 601L, "Jo Wren", today, LocalTime.NOON, "Ava Stone", "Cut", null,
			today.atTime(2, 0), 600, false));
		missed.save(new MissedAppointment(Kind.LATE_CANCEL, 602L, "Max Reed", today, LocalTime.NOON, "Ava Stone", "Cut", null,
			today.atTime(10, 0), 120, false));
		mvc.perform(get("/api/missed").cookie(owner)).andExpect(status().isOk())
			.andExpect(jsonPath("$.lateCancels").value(1))
			.andExpect(jsonPath("$.clients[*].name").value(org.hamcrest.Matchers.contains("Max Reed")));
	}

	@Test
	void theOwnerDecidesWhoSeesIt() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");
		mvc.perform(get("/api/me/permissions").cookie(ava)).andExpect(jsonPath("$.viewMissed").value(false));
		mvc.perform(get("/api/missed").cookie(ava)).andExpect(status().isForbidden());

		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"roles\":{\"VIEW_MISSED\":[\"STYLIST\"]}}"))
			.andExpect(status().isOk());
		mvc.perform(get("/api/me/permissions").cookie(ava)).andExpect(jsonPath("$.viewMissed").value(true));
		mvc.perform(get("/api/missed").cookie(ava)).andExpect(status().isOk());
	}

	private static final String EMPLOYEES = "{\"response\":[{\"id\":10,\"fullName\":\"Ava Stone\"},{\"id\":11,\"fullName\":\"Bo Hart\"}]}";

	private String audit() {
		String t = today.format(US);
		return "<table><tr><td><span>App Date</span></td><td><span>Who Booked</span></td><td>Client Name</td><td>Appointment Time</td>"
			+ "<td>Provider</td><td>Service</td><td>Action</td><td>Comments</td><td>Appt Remarks</td></tr>"
			+ row(t, 501, "Pat Lee", "03:00 PM-03:30 PM", 10, "Cut", "Canceled on " + t + " 1:00 PM By: WEBAPPT, ID:1")
			+ row(t, 501, "Pat Lee", "03:30 PM-04:30 PM", 10, "Color", "Canceled on " + t + " 1:00 PM By: WEBAPPT, ID:2")
			+ row(today.plusDays(5).format(US), 502, "Sam Ray", "10:00 AM-10:30 AM", 11, "Cut", "Canceled on " + t + " 9:00 AM By: 70, ID:3")
			// Five hours' notice: too early to count.
			+ row(t, 505, "Lee Moss", "06:00 PM-06:30 PM", 10, "Cut", "Canceled on " + t + " 1:00 PM By: 70, ID:5")
			+ row(t, 504, "Kim Fox", "09:00 AM-09:30 AM", 11, "Cut", "Canceled on " + t + " 9:15 AM By: 70, ID:4")
			+ "</table>";
	}

	private static String row(String date, long client, String name, String time, long emp, String service, String action) {
		return "<tr class=\"notodd\"><td><span>" + date + "</span></td><td><span><a href=\"#\">70</a></span></td>"
			+ "<td><span><a href=\"#\" onclick=\"displayClient(" + client + "); return false\">" + name + "</a></span></td>"
			+ "<td><div>" + time + "</div></td>"
			+ "<td><span><a href=\"#\" onclick=\"displayEmployee(" + emp + "); return false\">70</a></span></td>"
			+ "<td><span><a href=\"#\" onclick=\"displayService(1); return false\">" + service + "</a></span></td>"
			+ "<td><span>" + action + "</span></td><td><span></span></td><td><span></span></td></tr>";
	}

	private static String appt(long id, long group, long client, String name, String time, String service, int price,
			boolean noShow) {
		return "{\"id\":" + id + ",\"appointmentGroupId\":" + group + ",\"isDeleted\":false,\"fromTime\":\"" + time + "\","
			+ "\"price\":" + price + ",\"client\":{\"id\":" + client + ",\"fullName\":\"" + name + "\"},"
			+ "\"employee\":{\"id\":10,\"fullName\":\"Ava Stone\"},\"service\":{\"description\":\"" + service + "\"},"
			+ "\"badgeData\":{\"isNoShow\":" + noShow + ",\"isCashedOut\":false}}";
	}

	private static String book(String appts) {
		return "{\"response\":{\"appointments\":[" + appts + "]}}";
	}

	private static final String NO_SHOW_BOOK = book(
		appt(1, 900, 501, "Pat Lee", "11:00:00", "Cut", 40, true) + ","
		+ appt(2, 900, 501, "Pat Lee", "11:30:00", "Color", 60, true) + ","
		+ appt(3, 901, 503, "Lou Park", "13:00:00", "Cut", 40, false));

	private static final String BOOKED_TOMORROW = book(
		appt(4, 902, 501, "Pat Lee", "10:00:00", "Cut", 40, false) + ","
		+ appt(5, 903, 503, "Lou Park", "12:00:00", "Cut", 40, false));

	private Cookie signUp(String email, String first, String last) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
					+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		if (email.startsWith("owner")) {
			var u = users.findByEmail(email).orElseThrow();
			u.setRoles(Role.OWNER);
			users.save(u);
		}
		return c;
	}
}
