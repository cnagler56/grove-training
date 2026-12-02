package com.grove.Service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.grove.Domain.HomeContent;
import com.grove.Domain.HomeContent.DayHours;
import com.grove.Domain.HomeContent.Price;
import com.grove.Domain.HomeContent.PriceItem;
import com.grove.Domain.HomeContent.PriceSection;
import com.grove.Domain.SiteContent;
import com.grove.Domain.User;
import com.grove.Repository.SiteContentRepository;

/**
 * The public home page's content: prices, hours, contact details and wording.
 * Anyone can read it; only owners can change it. It starts out as
 * home-content.json (the same details as the frontend's salon.ts) and is
 * stored the first time the server starts, so nothing changes until the owner
 * edits it.
 */
@Service
public class SiteContentService {

	private static final Logger log = LoggerFactory.getLogger(SiteContentService.class);

	static final String HOME = "home";
	static final String STARTING_FILE = "home-content.json";
	static final String[] DAY_NAMES = { "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday" };
	static final int MAX_SECTIONS = 20;
	static final int MAX_SERVICES = 50;
	static final int MAX_PRICES = 4;
	static final int MAX_ADDRESS_LINES = 4;
	static final BigDecimal MAX_PRICE = new BigDecimal("10000");

	private final SiteContentRepository repo;
	private final ObjectMapper json = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();
	/** home-content.json, checked like a save. Also fills anything missing from stored content. */
	private final HomeContent starting;

	public SiteContentService(SiteContentRepository repo) {
		this.repo = repo;
		this.starting = clean(readStarting());
	}

	/** Stores the starting content the first time, and loads the hours the rest of the site runs on. */
	@EventListener(ApplicationReadyEvent.class)
	public void start() {
		try {
			if (!repo.existsById(HOME)) repo.save(new SiteContent(HOME, write(starting)));
			SalonHours.set(home().hours());
		} catch (RuntimeException e) {
			log.warn("Couldn't load the home page content; using the starting hours", e);
		}
	}

	/** The home page as it stands. Public. */
	public HomeContent home() {
		return repo.findById(HOME).map(row -> read(row.getJson())).orElse(starting);
	}

	/** Owner's edit: checked, tidied (spaces trimmed, blank lines dropped), saved, and returned as stored. */
	@Transactional
	public HomeContent saveHome(HomeContent input, User by) {
		HomeContent clean = clean(input);
		SiteContent row = repo.findById(HOME).orElseGet(() -> new SiteContent(HOME, ""));
		row.setJson(write(clean));
		row.setUpdatedAt(LocalDateTime.now());
		row.setUpdatedBy(by.getUserId());
		repo.save(row);
		SalonHours.set(clean.hours());
		return clean;
	}

	// ---- Checking an edit ----

	/** Every rule the editor shows, so a bad save gets a plain-words reason. */
	static HomeContent clean(HomeContent c) {
		if (c == null) throw bad("Nothing was sent.");
		return new HomeContent(
			text(c.announcement(), 300, "The announcement"),
			text(c.tagline(), 150, "The tagline"),
			text(c.intro(), 1000, "The intro"),
			text(c.phone(), 30, "The phone number"),
			address(c.address()),
			link(c.bookingUrl(), "The booking link"),
			link(c.instagram(), "The Instagram link"),
			link(c.facebook(), "The Facebook link"),
			hours(c.hours()),
			text(c.pricesIntro(), 300, "The line under Services & prices"),
			priceList(c.priceList()),
			text(c.pricesAsOf(), 60, "Prices as of"),
			text(c.pricesFootnote(), 300, "The note under the prices"),
			text(c.visitText(), 300, "The line under Come see us"),
			text(c.careersTitle(), 120, "The hiring banner title"),
			text(c.careersText(), 300, "The hiring banner text"));
	}

	private static String text(String s, int max, String what) {
		String t = s == null ? "" : s.strip();
		if (t.length() > max) throw bad(what + " is too long (" + max + " characters at most).");
		return t;
	}

	private static String required(String s, int max, String what) {
		String t = text(s, max, what);
		if (t.isEmpty()) throw bad(what + " can't be blank.");
		return t;
	}

	/** Blank, or a web address. Anything else (like "javascript:") would be unsafe in a link. */
	private static String link(String s, String what) {
		String t = text(s, 500, what);
		if (!t.isEmpty() && !t.matches("(?i)https?://[^\\s\"'<>]+")) {
			throw bad(what + " must be a web address starting with https://");
		}
		return t;
	}

	private static List<String> address(List<String> lines) {
		List<String> out = new ArrayList<>();
		for (String line : lines == null ? List.<String>of() : lines) {
			String t = text(line, 100, "An address line");
			if (!t.isEmpty()) out.add(t);
		}
		if (out.size() > MAX_ADDRESS_LINES) throw bad("The address can have " + MAX_ADDRESS_LINES + " lines at most.");
		return out;
	}

	private static List<DayHours> hours(List<DayHours> days) {
		if (days == null || days.size() != 7) throw bad("Hours need all seven days.");
		List<DayHours> out = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			DayHours d = days.get(i);
			if (d == null) {
				out.add(null);
				continue;
			}
			LocalTime open = time(d.open(), DAY_NAMES[i]);
			LocalTime close = time(d.close(), DAY_NAMES[i]);
			if (!open.isBefore(close)) throw bad(DAY_NAMES[i] + " has to close after it opens.");
			out.add(new DayHours(open.toString(), close.toString()));
		}
		return out;
	}

	/** On the hour or half hour, like the schedule's shift times. */
	private static LocalTime time(String s, String day) {
		try {
			LocalTime t = LocalTime.parse(s == null ? "" : s.strip());
			if (t.getMinute() % 30 != 0 || t.getSecond() != 0) throw bad(day + "'s hours have to be on the hour or half hour.");
			return t;
		} catch (DateTimeParseException e) {
			throw bad(day + " needs an opening and closing time.");
		}
	}

	private static List<PriceSection> priceList(List<PriceSection> sections) {
		List<PriceSection> in = sections == null ? List.of() : sections;
		if (in.size() > MAX_SECTIONS) throw bad("The price list can have " + MAX_SECTIONS + " sections at most.");
		return map(in, s -> {
			if (s == null) throw bad("A price section is empty.");
			String name = required(s.section(), 60, "A section name");
			List<PriceItem> items = s.items() == null ? List.of() : s.items();
			if (items.size() > MAX_SERVICES) throw bad(name + " can have " + MAX_SERVICES + " services at most.");
			return new PriceSection(name, text(s.note(), 200, name + "'s note"), map(items, item -> service(item, name)));
		});
	}

	private static PriceItem service(PriceItem item, String section) {
		if (item == null) throw bad(section + " has an empty service.");
		String name = required(item.name(), 120, "A service name in " + section);
		String where = section + ", " + name;
		List<Price> prices = item.prices() == null ? List.of() : item.prices();
		if (prices.isEmpty()) throw bad(where + " needs a price.");
		if (prices.size() > MAX_PRICES) throw bad(where + " can have " + MAX_PRICES + " prices at most.");
		return new PriceItem(name, text(item.detail(), 200, where + "'s detail"), map(prices, p -> {
			if (p == null || p.amount() == null) throw bad(where + " has a price with no amount.");
			BigDecimal amount = p.amount().stripTrailingZeros();
			if (amount.scale() < 0) amount = amount.setScale(0);
			if (amount.signum() < 0 || amount.compareTo(MAX_PRICE) >= 0 || amount.scale() > 2) {
				throw bad(where + ": " + p.amount().toPlainString() + " isn't a price we can show.");
			}
			return new Price(text(p.label(), 40, where + "'s price label"), amount);
		}));
	}

	private static <A, B> List<B> map(List<A> in, Function<A, B> f) {
		List<B> out = new ArrayList<>(in.size());
		for (A a : in) out.add(f.apply(a));
		return out;
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}

	// ---- Stored JSON ----

	private HomeContent read(String stored) {
		try {
			HomeContent c = json.readValue(stored, HomeContent.class);
			return withStarting(c);
		} catch (JsonProcessingException | RuntimeException e) {
			log.warn("Stored home page content couldn't be read; showing the starting content", e);
			return starting;
		}
	}

	/** Anything missing from stored content (a field added after it was saved) comes from the starting content. */
	private HomeContent withStarting(HomeContent c) {
		HomeContent s = starting;
		return new HomeContent(
			or(c.announcement(), s.announcement()), or(c.tagline(), s.tagline()), or(c.intro(), s.intro()),
			or(c.phone(), s.phone()), or(c.address(), s.address()), or(c.bookingUrl(), s.bookingUrl()),
			or(c.instagram(), s.instagram()), or(c.facebook(), s.facebook()),
			c.hours() != null && c.hours().size() == 7 ? c.hours() : s.hours(),
			or(c.pricesIntro(), s.pricesIntro()), or(c.priceList(), s.priceList()), or(c.pricesAsOf(), s.pricesAsOf()),
			or(c.pricesFootnote(), s.pricesFootnote()), or(c.visitText(), s.visitText()),
			or(c.careersTitle(), s.careersTitle()), or(c.careersText(), s.careersText()));
	}

	private static <T> T or(T value, T fallback) {
		return value != null ? value : fallback;
	}

	private String write(HomeContent c) {
		try {
			return json.writeValueAsString(c);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("Couldn't save the home page content", e);
		}
	}

	private HomeContent readStarting() {
		try (InputStream in = new ClassPathResource(STARTING_FILE).getInputStream()) {
			return json.readValue(in, HomeContent.class);
		} catch (IOException e) {
			throw new IllegalStateException("Missing " + STARTING_FILE, e);
		}
	}
}
