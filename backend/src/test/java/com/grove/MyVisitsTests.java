package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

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

import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SalonUltimateClient;
import com.grove.Service.SessionService;

/** An owner's own visits from Salon Ultimate. Made-up clients and visits in Salon Ultimate's JSON shape. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MyVisitsTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired AppSettingRepository settings;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Chicago"));

	@BeforeEach
	void clean() throws Exception {
		settings.deleteAll(settings.findAll().stream().filter(s -> s.getKey().startsWith("myVisits.")).toList());
		sessions.deleteAll();
		users.deleteAll();
		when(salonUltimate.isConfigured()).thenReturn(true);
		when(salonUltimate.clientHistory(anyLong())).thenReturn(new SalonUltimateClient.ClientHistory(history(), formulas()));
	}

	@Test
	void onlyOwnersCanSeeIt() throws Exception {
		when(salonUltimate.clientSearch(anyString())).thenReturn(search(client(501, "Owner Person", null, false)));
		Cookie stylist = signUp("ava@grove.test", "Ava", "Stone");
		Cookie manager = signUp("max@grove.test", "Max", "Lee");
		var max = users.findByEmail("max@grove.test").orElseThrow();
		max.setRoles(Role.GENERAL_MANAGER);
		users.save(max);

		mvc.perform(get("/api/owner/my-visits")).andExpect(status().isUnauthorized());
		for (Cookie c : List.of(stylist, manager)) {
			mvc.perform(get("/api/owner/my-visits").cookie(c)).andExpect(status().isForbidden());
			mvc.perform(get("/api/owner/my-visits/search").param("name", "Owner").cookie(c)).andExpect(status().isForbidden());
			mvc.perform(put("/api/owner/my-visits/client").cookie(c)
					.contentType(MediaType.APPLICATION_JSON).content("{\"clientId\":501,\"name\":\"Owner Person\"}"))
				.andExpect(status().isForbidden());
		}
		verify(salonUltimate, never()).clientSearch(anyString());
		verify(salonUltimate, never()).clientHistory(anyLong());
	}

	@Test
	void findsHerByNameAndShowsTheLastYear() throws Exception {
		// A deleted copy and a longer name don't count; the one exact match is her.
		when(salonUltimate.clientSearch("Owner Person")).thenReturn(search(
			client(501, "Owner Person", null, false), client(502, "Owner Personson", null, false), client(503, "Owner Person", null, true)));
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");

		mvc.perform(get("/api/owner/my-visits").cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("OK"))
			.andExpect(jsonPath("$.clientId").value(501))
			.andExpect(jsonPath("$.lastVisit.date").value(TODAY.minusDays(10).toString()))
			// The voided ticket and the visit over a year ago are left out of the list.
			.andExpect(jsonPath("$.visits.length()").value(3))
			.andExpect(jsonPath("$.visits[0].services[0].service").value("Men's Cut"))
			.andExpect(jsonPath("$.visits[0].services[0].stylist").value("Ava Stone"))
			// "House _" is Salon Ultimate's house account.
			.andExpect(jsonPath("$.visits[0].services[1].stylist").value("House"))
			.andExpect(jsonPath("$.visits[1].notes[0]").value("6g light ash + 6g natural\n10 min"))
			.andExpect(jsonPath("$.visits[2].date").value(TODAY.minusDays(80).toString()))
			// Visits 80, 45 and 10 days ago: 35 days apart on average.
			.andExpect(jsonPath("$.usualDays").value(35))
			.andExpect(jsonPath("$.nextAbout").value(TODAY.plusDays(25).toString()))
			.andExpect(jsonPath("$.services.length()").value(2))
			.andExpect(jsonPath("$.services[0].service").value("Men's Cut"))
			.andExpect(jsonPath("$.services[0].times").value(3))
			.andExpect(jsonPath("$.services[1].service").value("Grey Blending"))
			.andExpect(jsonPath("$.services[1].lastStylist").value("House"))
			.andExpect(jsonPath("$.services[1].times").value(2));

		// Kept: opening the page again, or Pull again right away, doesn't go back to Salon Ultimate.
		mvc.perform(get("/api/owner/my-visits").cookie(owner)).andExpect(jsonPath("$.status").value("OK"));
		mvc.perform(get("/api/owner/my-visits").param("refresh", "true").cookie(owner)).andExpect(jsonPath("$.status").value("OK"));
		verify(salonUltimate, times(1)).clientSearch(anyString());
		verify(salonUltimate, times(1)).clientHistory(501L);
		// And the client found is remembered, so the search isn't run again later.
		assertThat(settings.findAll()).anyMatch(s -> s.getKey().startsWith("myVisits.client.") && s.getValue().startsWith("501|"));
	}

	@Test
	void twoClientsWithHerNameUseTheOneWithHerEmail() throws Exception {
		when(salonUltimate.clientSearch("Owner Person")).thenReturn(search(
			client(601, "Owner Person", "someone@example.test", false), client(602, "owner person", "OWNER@grove.test", false)));
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");

		mvc.perform(get("/api/owner/my-visits").cookie(owner))
			.andExpect(jsonPath("$.status").value("OK"))
			.andExpect(jsonPath("$.clientId").value(602));
		verify(salonUltimate).clientHistory(602L);
	}

	@Test
	void whenItCantTellSheChooses() throws Exception {
		when(salonUltimate.clientSearch("Owner Person")).thenReturn(search(
			client(701, "Owner Person", null, false), client(702, "Owner Person", "someone@example.test", false)));
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");

		mvc.perform(get("/api/owner/my-visits").cookie(owner))
			.andExpect(jsonPath("$.status").value("CHOOSE"))
			.andExpect(jsonPath("$.searchedName").value("Owner Person"))
			.andExpect(jsonPath("$.matches.length()").value(2));
		verify(salonUltimate, never()).clientHistory(anyLong());

		mvc.perform(get("/api/owner/my-visits/search").param("name", "Owner Person").cookie(owner))
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[1].email").value("someone@example.test"));
		mvc.perform(put("/api/owner/my-visits/client").cookie(owner)
				.contentType(MediaType.APPLICATION_JSON).content("{\"clientId\":701,\"name\":\"Owner Person\"}"))
			.andExpect(jsonPath("$.status").value("OK"))
			.andExpect(jsonPath("$.clientId").value(701))
			.andExpect(jsonPath("$.clientName").value("Owner Person"));
		verify(salonUltimate).clientHistory(701L);
	}

	@Test
	void noClientByHerNameSaysSo() throws Exception {
		when(salonUltimate.clientSearch(anyString())).thenReturn(search());
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		mvc.perform(get("/api/owner/my-visits").cookie(owner))
			.andExpect(jsonPath("$.status").value("NOT_FOUND"))
			.andExpect(jsonPath("$.problem").value("No client in Salon Ultimate is named Owner Person."));
	}

	@Test
	void withoutSalonUltimateSetUpItSaysSo() throws Exception {
		when(salonUltimate.isConfigured()).thenReturn(false);
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		mvc.perform(get("/api/owner/my-visits").cookie(owner))
			.andExpect(jsonPath("$.status").value("NOT_SET_UP"));
	}

	// ---- Made-up Salon Ultimate JSON ----

	private static String client(long id, String name, String email, boolean deleted) {
		return """
			{"id":%d,"isDeleted":%s,"isStore":true,"name":"%s","address":"","visit":"","email":%s,
			 "phoneNumbers":{"cellPhone":null,"homePhone":"555-0100","workPhone":null},"zip":null}
			""".formatted(id, deleted, name, email == null ? "null" : "\"" + email + "\"");
	}

	private static String search(String... clients) {
		return """
			{"response":{"storeClients":{"total":%d,"skip":0,"pageSize":15,"totalReturned":%d,"response":[%s]},
			 "globalClients":{"total":0,"skip":0,"pageSize":15,"totalReturned":0,"response":[]}},"result":1}
			""".formatted(clients.length, clients.length, String.join(",", clients));
	}

	private static String service(LocalDate date, String txn, String service, String employee) {
		return """
			{"id":1,"date":"%sT00:00:00","txnId":"%s","store":"Test Store","quantity":1,"service":"%s","employee":"%s",
			 "amount":30,"discount":30,"total":0,"promotion":"Owner discount","isOpenable":true}
			""".formatted(date, txn, service, employee);
	}

	/** Visits 10, 45 and 80 days ago, a voided ticket 100 days ago, and one over a year ago. */
	private static String history() {
		String services = String.join(",",
			service(TODAY.minusDays(10), "T3", "Men's Cut", "Ava Stone"),
			service(TODAY.minusDays(10), "T3", "Grey Blending", "House _"),
			service(TODAY.minusDays(45), "T2", "Men's Cut", "Mia Cruz"),
			service(TODAY.minusDays(45), "T2", "Grey Blending", "Mia Cruz"),
			service(TODAY.minusDays(80), "T1", "Men's Cut", "Ava Stone"),
			service(TODAY.minusDays(100), "TV", "Men's Cut", "Ava Stone"),
			service(TODAY.minusDays(400), "T0", "Color", "Zed Old"));
		return """
			{"response":{"services":[%s],"retails":[],"voided":[{"id":9,"date":"%sT00:00:00","txnId":"TV","total":30}]},"result":1}
			""".formatted(services, TODAY.minusDays(100));
	}

	private static String formulas() {
		return """
			{"response":[
			 {"id":1,"isDeleted":false,"stylistName":"Mia Cruz","storeName":"Test Store","date":"%sT00:00:00","formulaType":0,
			  "notes":"6g light ash + 6g natural\\r\\n10 min","isGlobal":false},
			 {"id":2,"isDeleted":true,"stylistName":"Mia Cruz","storeName":"Test Store","date":"%sT00:00:00","formulaType":0,
			  "notes":"deleted note","isGlobal":false},
			 {"id":3,"isDeleted":false,"stylistName":"Zed Old","storeName":"Test Store","date":"%sT00:00:00","formulaType":0,
			  "notes":"old formula","isGlobal":false}
			],"result":1}
			""".formatted(TODAY.minusDays(45), TODAY.minusDays(10), TODAY.minusDays(400));
	}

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
