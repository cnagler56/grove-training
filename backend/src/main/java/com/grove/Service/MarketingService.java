package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.MarketingItem;
import com.grove.Domain.Permission;
import com.grove.Domain.User;
import com.grove.Repository.MarketingItemRepository;

/**
 * Ads on the calendar. Who sees them and who adds them is the owner's choice on
 * Settings (VIEW_MARKETING, MANAGE_MARKETING); owners always can.
 */
@Service
public class MarketingService {

	/** Strip colors the calendar knows how to draw. */
	public static final List<String> COLORS = List.of("amber", "emerald", "violet", "sky", "orange", "teal");
	/** Longest an ad can run, so a typo in the year can't paint the calendar for years. */
	static final int MAX_DAYS = 366;

	public record MarketingInput(String medium, LocalDate startDate, LocalDate endDate, String offers, String color) {}

	public record MarketingView(Long id, String medium, LocalDate startDate, LocalDate endDate, String offers, String color) {}

	private final MarketingItemRepository items;
	private final PermissionService perms;
	private final ZoneId zone;

	public MarketingService(MarketingItemRepository items, PermissionService perms,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.items = items;
		this.perms = perms;
		this.zone = ZoneId.of(zone);
	}

	/** Ads running at any point between two days. */
	public List<MarketingView> between(User viewer, LocalDate from, LocalDate to) {
		if (!perms.canSeeMarketing(viewer)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You don't have access to marketing");
		if (from == null || to == null || to.isBefore(from)) throw bad("Pick a range of days.");
		return items.findByStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateAscIdAsc(to, from)
			.stream().map(MarketingService::view).toList();
	}

	public MarketingView add(User viewer, MarketingInput input) {
		requireManage(viewer);
		MarketingItem item = new MarketingItem();
		apply(item, input);
		item.setCreatedBy(viewer.getUserId());
		item.setCreatedAt(LocalDateTime.now(zone));
		return view(items.save(item));
	}

	public MarketingView update(User viewer, Long id, MarketingInput input) {
		requireManage(viewer);
		MarketingItem item = find(id);
		apply(item, input);
		return view(items.save(item));
	}

	public void delete(User viewer, Long id) {
		requireManage(viewer);
		items.delete(find(id));
	}

	private void apply(MarketingItem item, MarketingInput in) {
		if (in == null) throw bad("Nothing was sent.");
		String medium = in.medium() == null ? "" : in.medium().strip();
		if (medium.isEmpty()) throw bad("Say where the ad ran, like \"Valpak mailer\".");
		if (medium.length() > 100) throw bad("The name is too long (100 characters at most).");
		if (in.startDate() == null) throw bad("Pick the day the ad goes out.");
		if (in.endDate() == null) throw bad("Pick the day the offers expire.");
		if (in.endDate().isBefore(in.startDate())) throw bad("The offers can't expire before the ad goes out.");
		if (ChronoUnit.DAYS.between(in.startDate(), in.endDate()) >= MAX_DAYS) throw bad("An ad can run for a year at most.");
		String offers = in.offers() == null ? "" : in.offers().strip();
		if (offers.length() > 2000) throw bad("The offers are too long (2000 characters at most).");
		String color = in.color() == null || in.color().isBlank() ? COLORS.get(0) : in.color();
		if (!COLORS.contains(color)) throw bad("Pick one of the colors.");
		item.setMedium(medium);
		item.setStartDate(in.startDate());
		item.setEndDate(in.endDate());
		item.setOffers(offers.isEmpty() ? null : offers);
		item.setColor(color);
	}

	private MarketingItem find(Long id) {
		return items.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That ad isn't on the calendar"));
	}

	private void requireManage(User viewer) {
		perms.require(viewer, Permission.MANAGE_MARKETING, "You can't add or change marketing");
	}

	private static MarketingView view(MarketingItem i) {
		return new MarketingView(i.getId(), i.getMedium(), i.getStartDate(), i.getEndDate(), i.getOffers(), i.getColor());
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
