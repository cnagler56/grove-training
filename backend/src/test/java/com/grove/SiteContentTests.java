package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.function.Consumer;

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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.grove.Domain.Role;
import com.grove.Repository.SiteContentRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.DailySalesService;
import com.grove.Service.SessionService;
import com.grove.Service.SiteContentService;

/** The public home page's content: anyone reads it, only owners edit it, and its hours reach the sales pull. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SiteContentTests {

	private static final String READ = "/api/site-content/home";
	private static final String SAVE = "/api/owner/site-content/home";
	private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 20);
	private static final LocalDate SUNDAY = LocalDate.of(2026, 11, 22);

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired SiteContentRepository stored;
	@Autowired SiteContentService content;
	@MockBean JavaMailSender mailSender;

	private final ObjectMapper json = new ObjectMapper();
	private Cookie owner;
	private Cookie gm;
	private Cookie manager;
	private Cookie stylist;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person");
		gm = signUp("gia@grove.test", "Gia", "Ray");
		manager = signUp("max@grove.test", "Max", "Hart");
		stylist = signUp("ava@grove.test", "Ava", "Stone");
		setRole("gia@grove.test", Role.GENERAL_MANAGER);
		setRole("max@grove.test", Role.MANAGER);
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void anyoneCanReadTheStartingContentWithoutSigningIn() throws Exception {
		mvc.perform(get(READ))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.priceList[0].section").value("Haircuts"))
			.andExpect(jsonPath("$.priceList[0].items[0].name").value("Adult"))
			.andExpect(jsonPath("$.priceList[0].items[0].prices[0].amount").value(29))
			.andExpect(jsonPath("$.pricesAsOf").value("June 2025"))
			.andExpect(jsonPath("$.hours.length()").value(7))
			.andExpect(jsonPath("$.hours[5].close").value("18:00"))
			.andExpect(jsonPath("$.announcement").value(""));
		assertThat(stored.existsById("home")).as("seeded at startup").isTrue();
	}

	@Test
	void onlyOwnersCanSave() throws Exception {
		String edited = edit(c -> c.put("announcement", "Closed Thanksgiving Day"));

		mvc.perform(put(SAVE).contentType(MediaType.APPLICATION_JSON).content(edited)).andExpect(status().isUnauthorized());
		for (Cookie notOwner : new Cookie[] { gm, manager, stylist }) {
			mvc.perform(put(SAVE).cookie(notOwner).contentType(MediaType.APPLICATION_JSON).content(edited))
				.andExpect(status().isForbidden());
		}
		mvc.perform(get(READ)).andExpect(jsonPath("$.announcement").value(""));

		mvc.perform(put(SAVE).cookie(owner).contentType(MediaType.APPLICATION_JSON).content(edited))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.announcement").value("Closed Thanksgiving Day"));
		mvc.perform(get(READ)).andExpect(jsonPath("$.announcement").value("Closed Thanksgiving Day"));
	}

	@Test
	void ownerChangesPricesAndHoursAndTheSalesPullFollowsTheHours() throws Exception {
		assertThat(DailySalesService.pullTime(FRIDAY)).isEqualTo(LocalDateTime.of(2026, 11, 20, 18, 30));

		String edited = edit(c -> {
			var haircuts = (ObjectNode) c.withArray("priceList").get(0);
			var adult = (ObjectNode) haircuts.withArray("items").get(0);
			adult.put("name", "  Adult Cut  ");
			((ObjectNode) adult.withArray("prices").get(0)).put("amount", 31.50);
			haircuts.withArray("items").remove(5); // Neck Trim
			var kids = c.withArray("priceList").addObject();
			kids.put("section", "Kids Corner");
			var item = kids.putArray("items").addObject();
			item.put("name", "First Haircut");
			item.putArray("prices").addObject().put("label", "").put("amount", 20);
			((ObjectNode) c.withArray("hours").get(5)).put("close", "19:00"); // Friday
			c.withArray("hours").setNull(0); // Closed Sundays
		});

		mvc.perform(put(SAVE).cookie(owner).contentType(MediaType.APPLICATION_JSON).content(edited))
			.andExpect(status().isOk());

		mvc.perform(get(READ))
			.andExpect(jsonPath("$.priceList[0].items[0].name").value("Adult Cut"))
			.andExpect(jsonPath("$.priceList[0].items[0].prices[0].amount").value(31.5))
			.andExpect(jsonPath("$.priceList[0].items.length()").value(5))
			.andExpect(jsonPath("$.priceList[6].section").value("Kids Corner"))
			.andExpect(jsonPath("$.priceList[6].note").value(""))
			.andExpect(jsonPath("$.hours[0]").doesNotExist())
			.andExpect(jsonPath("$.hours[5].close").value("19:00"));

		assertThat(DailySalesService.pullTime(FRIDAY)).isEqualTo(LocalDateTime.of(2026, 11, 20, 19, 30));
		assertThat(DailySalesService.pullTime(SUNDAY)).as("closed: checked late afternoon").isEqualTo(LocalDateTime.of(2026, 11, 22, 17, 30));
	}

	@Test
	void badEditsAreRefusedWithAReasonAndNothingChanges() throws Exception {
		refused(c -> c.put("bookingUrl", "javascript:alert(1)"), "booking link");
		refused(c -> ((ObjectNode) c.withArray("hours").get(1)).put("close", "09:00"), "Monday has to close after it opens");
		refused(c -> ((ObjectNode) c.withArray("hours").get(2)).put("open", "10:15"), "half hour");
		refused(c -> c.withArray("hours").remove(6), "seven days");
		refused(c -> ((ObjectNode) c.withArray("priceList").get(0).withArray("items").get(0)).put("name", " "), "service name");
		refused(c -> ((ObjectNode) c.withArray("priceList").get(0).withArray("items").get(0).withArray("prices").get(0))
			.put("amount", -5), "isn't a price");
		refused(c -> ((ObjectNode) c.withArray("priceList").get(0).withArray("items").get(0)).putArray("prices"), "needs a price");

		mvc.perform(get(READ))
			.andExpect(jsonPath("$.bookingUrl").value(containsString("bookedby.com")))
			.andExpect(jsonPath("$.priceList[0].items[0].name").value("Adult"));
	}

	private void refused(Consumer<ObjectNode> change, String reason) throws Exception {
		mvc.perform(put(SAVE).cookie(owner).contentType(MediaType.APPLICATION_JSON).content(edit(change)))
			.andExpect(status().isBadRequest())
			.andExpect(status().reason(containsString(reason)));
	}

	/** The current content as JSON, changed. */
	private String edit(Consumer<ObjectNode> change) throws Exception {
		String now = mvc.perform(get(READ)).andReturn().getResponse().getContentAsString();
		ObjectNode c = (ObjectNode) json.readTree(now);
		change.accept(c);
		return json.writeValueAsString(c);
	}

	/** Back to the starting content and hours, so other tests see the salon's usual hours. */
	private void clear() {
		stored.deleteAll();
		content.start();
		sessions.deleteAll();
		users.deleteAll();
	}

	private void setRole(String email, Role role) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		users.save(u);
	}

	private Cookie signUp(String email, String first, String last) throws Exception {
		ResultActions r = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
				+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated());
		Cookie c = r.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		assertThat(c).isNotNull();
		return c;
	}
}
