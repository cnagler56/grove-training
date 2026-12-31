package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.grove.Domain.DailyStat;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.Role;
import com.grove.Repository.ChallengeEntryRepository;
import com.grove.Repository.ChallengeRepository;
import com.grove.Repository.DailyStatRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.ChallengeService;
import com.grove.Service.PushService;
import com.grove.Service.SessionService;
import com.jayway.jsonpath.JsonPath;

/** Challenges: who's in, who sees the numbers, and who hears about trading places. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChallengeTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired ChallengeRepository challenges;
	@Autowired ChallengeEntryRepository entries;
	@Autowired DailyStatRepository stats;
	@Autowired ChallengeService service;
	@SpyBean PushService push;
	@MockBean JavaMailSender mailSender;

	private final LocalDate day = LocalDate.now(ZoneId.of("America/Chicago"));
	private Cookie owner;
	private Cookie max;
	private Cookie ava;
	private Cookie lou;
	private Cookie mia;
	private Cookie rae;
	private long avaId;
	private long louId;
	private long miaId;
	private long raeId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person");
		max = signUp("max@grove.test", "Max", "Hart");
		ava = signUp("ava@grove.test", "Ava", "Stone");
		lou = signUp("lou@grove.test", "Lou", "Park");
		mia = signUp("mia@grove.test", "Mia", "Lane");
		rae = signUp("rae@grove.test", "Rae", "Cole");
		set("owner@grove.test", Role.OWNER, null);
		set("max@grove.test", Role.MANAGER, null);
		avaId = set("ava@grove.test", Role.STYLIST, "Ava Stone");
		louId = set("lou@grove.test", Role.STYLIST, "Lou Park");
		miaId = set("mia@grove.test", Role.LEAD, "Mia Lane");
		raeId = set("rae@grove.test", Role.RECEPTIONIST, "Rae Cole");
		clearInvocations(push);
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void tradingPlacesTellsBothUnlessTheyTurnedItOff() throws Exception {
		long id = create(ava, "RETAIL", day.plusDays(6), louId);
		told(louId, "Ava Stone challenged you", "Most Retail, ");
		answer(lou, id, "{\"accept\":true}").andExpect(status().isOk());
		told(avaId, "Retail challenge", "Lou Park accepted your challenge.");

		clearInvocations(push);
		numbers(day, 10, 1, 50, 2);
		service.checkAll(day.plusDays(1));
		service.checkAll(day.plusDays(1));
		verify(push, never()).notify(any(), any(), any(), any(), any());
		list(ava).andExpect(jsonPath("$.challenges[0].entries[*].name").value(contains("Lou Park", "Ava Stone")))
			.andExpect(jsonPath("$.challenges[0].entries[1].rank").value(2)).andExpect(jsonPath("$.challenges[0].entries[1].values[0]").value(10.0));

		numbers(day.plusDays(1), 60, 0, 0, 0);
		service.checkAll(day.plusDays(2));
		told(avaId, "Retail challenge", "You moved ahead of Lou Park. You're 1st of 2.");
		told(louId, "Retail challenge", "Ava Stone moved ahead of you. You're 2nd of 2.");

		clearInvocations(push);
		answer(ava, id, "{\"tellChanges\":false}").andExpect(jsonPath("$.mine.tellChanges").value(false)).andExpect(jsonPath("$.mine.accepted").value(true));
		numbers(day.plusDays(2), 0, 0, 20, 0);
		service.checkAll(day.plusDays(3));
		told(louId, "Retail challenge", "You're now tied with Ava Stone. You're tied for 1st of 2.");
		verify(push, never()).notify(any(), eq(List.of(avaId)), any(), any(), any());
	}

	@Test
	void severalItemsGiveAPointForEachPersonYoureAheadOfAndTheEndIsAnnounced() throws Exception {
		long id = create(ava, "RETAIL\",\"WAXES", day.plusDays(1), louId, miaId);
		answer(lou, id, "{\"accept\":true}");
		answer(mia, id, "{\"accept\":true}");
		numbers(day, 10, 3, 50, 2);
		// Lou 2 for retail and 1 for waxes, Ava 1 and 2, Mia none.
		list(ava).andExpect(jsonPath("$.challenges[0].entries[*].points").value(contains(3, 3, 0)));
		numbers(day.plusDays(1), 0, 0, 0, 2);

		clearInvocations(push);
		service.checkAll(day.plusDays(2));
		// Lou 2 and 2, Ava 1 and 1.
		told(louId, "Retail and Waxes challenge is over", "You won!");
		told(avaId, "Retail and Waxes challenge is over", "Lou Park won. You finished 2nd of 3.");
		told(miaId, "Retail and Waxes challenge is over", "Lou Park won. You finished 3rd of 3.");
		clearInvocations(push);
		service.checkAll(day.plusDays(3));
		verify(push, never()).notify(any(), any(), any(), any(), any());
		list(ava).andExpect(jsonPath("$.challenges[0].status").value("FINISHED"));
	}

	@Test
	void missingNumbersHoldTheEndAndNeverPickAWinnerFromAHole() throws Exception {
		long id = create(ava, "COLORS", day.plusDays(1), louId);
		answer(lou, id, "{\"accept\":true}");
		numbers(day, 10, 1, 50, 2);
		clearInvocations(push);
		service.checkAll(day.plusDays(2));
		assertThat(challenges.findById(id).orElseThrow().getFinishedAt()).isNull();
		service.checkAll(day.plusDays(4));
		assertThat(challenges.findById(id).orElseThrow().getFinishedAt()).isNotNull();
		told(avaId, "Colors challenge is over", "The numbers never came in, so there's no winner.");
	}

	@Test
	void onlyPeopleInItAndManagersSeeTheNumbers() throws Exception {
		long id = create(ava, "RETAIL", day.plusDays(6), louId, miaId);
		answer(lou, id, "{\"accept\":true}");
		numbers(day, 10, 1, 50, 2);
		// Asked but not in: who's in it, no numbers.
		list(mia).andExpect(jsonPath("$.challenges[0].mine.accepted").value(nullValue()))
			.andExpect(jsonPath("$.challenges[0].entries[?(@.values != null)]").isEmpty());
		// No one's numbers show before they accept.
		list(ava).andExpect(jsonPath("$.challenges[0].entries[?(@.name == 'Mia Lane')].values").value(contains(nullValue())));
		for (Cookie boss : new Cookie[] {owner, max}) {
			list(boss).andExpect(jsonPath("$.canChallenge").value(false)).andExpect(jsonPath("$.challenges[0].entries[0].values[0]").value(50.0));
		}
		answer(mia, id, "{\"accept\":false}").andExpect(status().isOk());
		list(mia).andExpect(jsonPath("$.challenges").isEmpty());
		list(rae).andExpect(status().isForbidden());
		mvc.perform(get("/api/challenges")).andExpect(status().isUnauthorized());

		long other = create(ava, "WAXES", day.plusDays(6), louId);
		list(mia).andExpect(jsonPath("$.challenges").isEmpty());
		answer(mia, other, "{\"accept\":true}").andExpect(status().isNotFound());
		cancel(mia, other).andExpect(status().isNotFound());
	}

	@Test
	void whoCanBeChallengedAndWhoCanCancel() throws Exception {
		list(ava).andExpect(jsonPath("$.people[*].name").value(containsInAnyOrder("Lou Park", "Mia Lane")));
		for (long id : new long[] {avaId, raeId, 999_999}) tryCreate(ava, "RETAIL", day, day, id).andExpect(status().isBadRequest());
		tryCreate(ava, "RETAIL", day, day).andExpect(status().isBadRequest());
		tryCreate(ava, "RETAIL", day.minusDays(1), day, louId).andExpect(status().isBadRequest());
		tryCreate(ava, "RETAIL", day, day.minusDays(1), louId).andExpect(status().isBadRequest());
		tryCreate(ava, "RETAIL", day, day.plusDays(60), louId).andExpect(status().isBadRequest());
		tryCreate(max, "RETAIL", day, day, louId).andExpect(status().isBadRequest());
		tryCreate(rae, "RETAIL", day, day, louId).andExpect(status().isForbidden());

		long id = create(ava, "RETAIL", day, louId);
		cancel(lou, id).andExpect(status().isForbidden());
		answer(ava, id, "{\"accept\":false}").andExpect(status().isBadRequest());
		cancel(ava, id).andExpect(status().isNoContent());
		told(louId, "Retail challenge", "Ava Stone cancelled this challenge.");
		cancel(max, create(ava, "RETAIL", day, louId)).andExpect(status().isNoContent());
		assertThat(entries.count()).isZero();

		// Deleting an account takes the challenges they made, and takes them out of others.
		create(ava, "RETAIL", day, louId);
		create(lou, "RETAIL", day, avaId, miaId);
		mvc.perform(delete("/api/admin/team/" + avaId).cookie(owner)).andExpect(status().isNoContent());
		assertThat(challenges.count()).isEqualTo(1);
		assertThat(entries.count()).isEqualTo(2);
	}

	/** One day's retail and waxes for Ava, then Lou. Colors couldn't be read. */
	private void numbers(LocalDate date, int avaRetail, int avaWaxes, int louRetail, int louWaxes) {
		stats.save(stat(date, "Ava Stone", avaRetail, avaWaxes));
		stats.save(stat(date, "Lou Park", louRetail, louWaxes));
	}

	private static DailyStat stat(LocalDate date, String name, int retail, int waxes) {
		DailyStat s = new DailyStat(date, name);
		s.setRetailSales(BigDecimal.valueOf(retail));
		s.setWaxes(waxes);
		return s;
	}

	private void told(long userId, String title, String textStart) {
		verify(push).notify(eq(NotificationKind.CHALLENGES), argThat((Collection<Long> to) -> to != null && Set.copyOf(to).contains(userId)),
			eq(title), argThat(text -> text != null && text.startsWith(textStart)), eq("/challenges"));
	}

	private ResultActions list(Cookie who) throws Exception {
		return mvc.perform(get("/api/challenges").cookie(who));
	}

	private long create(Cookie who, String measures, LocalDate end, long... ids) throws Exception {
		return ((Number) JsonPath.read(tryCreate(who, measures, day, end, ids).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private ResultActions tryCreate(Cookie who, String measures, LocalDate start, LocalDate end, long... ids) throws Exception {
		return mvc.perform(post("/api/challenges").cookie(who).contentType(MediaType.APPLICATION_JSON).content("{\"userIds\":"
			+ java.util.Arrays.toString(ids) + ",\"measures\":[\"" + measures + "\"],\"startDate\":\"" + start + "\",\"endDate\":\"" + end + "\"}"));
	}

	private ResultActions answer(Cookie who, long id, String body) throws Exception {
		return mvc.perform(put("/api/challenges/" + id).cookie(who).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions cancel(Cookie who, long id) throws Exception {
		return mvc.perform(delete("/api/challenges/" + id).cookie(who));
	}

	private long set(String email, Role role, String suName) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		u.setSalonUltimateName(suName);
		return users.save(u).getUserId();
	}

	private void clear() {
		entries.deleteAll();
		challenges.deleteAll();
		stats.deleteAll();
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
