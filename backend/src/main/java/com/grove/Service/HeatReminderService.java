package com.grove.Service;

import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.grove.Domain.AppSetting;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.UserRepository;

/**
 * Reminds owners to turn the heat down on days the salon is closed: holidays, days marked closed on
 * the calendar, and any weekday the home page's hours show as closed. Only in the heating months.
 */
@Service
public class HeatReminderService {

	/** The last day a reminder went out, so each closed day gets one. */
	public static final String SENT_KEY = "heatReminder.lastSent";

	private final ClosedDayService closedDays;
	private final PushService push;
	private final UserRepository users;
	private final AppSettingRepository settings;
	private final ZoneId zone;

	public HeatReminderService(ClosedDayService closedDays, PushService push, UserRepository users,
			AppSettingRepository settings, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.closedDays = closedDays;
		this.push = push;
		this.users = users;
		this.settings = settings;
		this.zone = ZoneId.of(zone);
	}

	/** From 8am. Keeps checking until evening, so a snow day marked mid-morning still gets one. */
	@Scheduled(cron = "0 */15 8-20 * * *", zone = "${app.time-zone:America/Chicago}")
	public void check() {
		remind(LocalDate.now(zone));
	}

	public synchronized void remind(LocalDate today) {
		if (today.getMonth().compareTo(Month.APRIL) > 0 && today.getMonth().compareTo(Month.OCTOBER) < 0) return;
		if (settings.findById(SENT_KEY).map(AppSetting::getValue).filter(today.toString()::equals).isPresent()) return;
		String closed = closedText(today);
		if (closed == null) return;
		Set<Long> owners = users.findAll().stream()
			.filter(u -> u.isActive() && u.getRoles() == Role.OWNER)
			.map(User::getUserId).collect(Collectors.toSet());
		if (owners.isEmpty()) return;
		settings.save(new AppSetting(SENT_KEY, today.toString()));
		push.notify(NotificationKind.HEAT_REMINDERS, owners, "Turn the heat down", closed, "/time-off");
	}

	/** What to say about today, or null when the salon is open. */
	private String closedText(LocalDate today) {
		Map<LocalDate, String> marked = closedDays.closedBetween(today, today);
		if (marked.containsKey(today)) {
			String why = marked.get(today);
			return "The salon is closed today" + ("Closed".equals(why) ? "." : " (" + why + ").");
		}
		if (SalonHours.opens(today.getDayOfWeek())) return null;
		// A holiday opened for this year is open, whatever the weekday.
		return closedDays.between(today, today).isEmpty() ? "The salon is closed today." : null;
	}
}
