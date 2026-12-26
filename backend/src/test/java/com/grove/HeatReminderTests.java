package com.grove;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.grove.Domain.AppSetting;
import com.grove.Domain.ClosedDay;
import com.grove.Domain.HomeContent;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Domain.UserNotification;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.ClosedDayRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.HeatReminderService;
import com.grove.Service.NotificationSettingsService;
import com.grove.Service.SiteContentService;

/** Owners are reminded to turn the heat down on days the salon is closed. */
@SpringBootTest
@ActiveProfiles("test")
class HeatReminderTests {

	private static final LocalDate MONDAY = LocalDate.of(2027, 1, 11);

	@Autowired HeatReminderService service;
	@Autowired NotificationSettingsService choices;
	@Autowired SiteContentService site;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired UserNotificationRepository inbox;
	@Autowired ClosedDayRepository closedDays;
	@Autowired AppSettingRepository settings;
	@Autowired ObjectMapper json;
	@MockBean JavaMailSender mailSender;

	private Long owner;
	private Long partner;

	@BeforeEach
	void setUp() {
		clear();
		owner = user("owner@grove.test", Role.OWNER);
		partner = user("partner@grove.test", Role.OWNER);
		user("gia@grove.test", Role.GENERAL_MANAGER);
		user("ava@grove.test", Role.STYLIST);
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void ownersHearOnceOnAClosedDayEvenWhenItIsMarkedLate() {
		service.remind(MONDAY);
		assertThat(inbox.findAll()).isEmpty();

		close(MONDAY, "Snow day");
		service.remind(MONDAY);
		service.remind(MONDAY);
		assertThat(inbox.findAll()).extracting(UserNotification::getUserId).containsExactlyInAnyOrder(owner, partner);
		assertThat(inbox.findAll()).allSatisfy(n -> {
			assertThat(n.getTitle()).isEqualTo("Turn the heat down");
			assertThat(n.getBody()).isEqualTo("The salon is closed today (Snow day).");
		});
		// The next closed day gets its own.
		close(MONDAY.plusDays(1), null);
		service.remind(MONDAY.plusDays(1));
		assertThat(bodies(owner)).containsExactly("The salon is closed today (Snow day).", "The salon is closed today.");
	}

	@Test
	void holidaysCountUnlessOpenedThatYear() {
		settings.save(new AppSetting("closed.holidays", "CHRISTMAS_DAY"));
		service.remind(LocalDate.of(2027, 12, 25));
		assertThat(bodies(owner)).containsExactly("The salon is closed today (Christmas Day).");
		closedDays.save(new ClosedDay(LocalDate.of(2028, 12, 25), false, null, owner, LocalDateTime.now()));
		service.remind(LocalDate.of(2028, 12, 25));
		assertThat(bodies(owner)).hasSize(1);
	}

	@Test
	void aWeekdayTheHoursShowAsClosedCounts() throws Exception {
		HomeContent before = site.home();
		User by = users.findById(owner).orElseThrow();
		try {
			ObjectNode edit = json.valueToTree(before);
			((ArrayNode) edit.get("hours")).setNull(1); // Sunday first, so this is Monday.
			site.saveHome(json.treeToValue(edit, HomeContent.class), by);
			service.remind(MONDAY.plusDays(1));
			assertThat(bodies(owner)).isEmpty();
			service.remind(MONDAY);
			assertThat(bodies(owner)).containsExactly("The salon is closed today.");
		} finally {
			site.saveHome(before, by);
		}
	}

	@Test
	void onlyOctoberThroughApril() {
		for (LocalDate d : List.of(LocalDate.of(2027, 5, 1), LocalDate.of(2027, 7, 4), LocalDate.of(2027, 9, 30))) {
			close(d, null);
			service.remind(d);
		}
		assertThat(bodies(owner)).isEmpty();
		for (LocalDate d : List.of(LocalDate.of(2027, 4, 30), LocalDate.of(2027, 10, 1))) {
			close(d, null);
			service.remind(d);
		}
		assertThat(bodies(owner)).hasSize(2);
	}

	@Test
	void anOwnerCanTurnItOff() {
		choices.set(owner, NotificationKind.HEAT_REMINDERS, false);
		close(MONDAY, null);
		service.remind(MONDAY);
		assertThat(bodies(owner)).isEmpty();
		assertThat(bodies(partner)).hasSize(1);
	}

	private void close(LocalDate day, String note) {
		closedDays.save(new ClosedDay(day, true, note, owner, LocalDateTime.now()));
	}

	private List<String> bodies(Long userId) {
		return inbox.findAll().stream().filter(n -> n.getUserId().equals(userId)).map(UserNotification::getBody).toList();
	}

	private Long user(String email, Role role) {
		User u = new User();
		u.setEmail(email);
		u.setPassword("x");
		u.setFirstName("Test");
		u.setLastName("Person");
		u.setRoles(role);
		return users.save(u).getUserId();
	}

	private void clear() {
		inbox.deleteAll();
		closedDays.deleteAll();
		settings.deleteAll();
		sessions.deleteAll();
		users.deleteAll();
	}
}
