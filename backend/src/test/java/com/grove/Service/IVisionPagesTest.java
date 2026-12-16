package com.grove.Service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.grove.Domain.DailySales;
import com.grove.Domain.KioskDay;

/** Reading iVision's pages. Every page here is made up: no real numbers or phone numbers. */
class IVisionPagesTest {

	private static final ZoneId PACIFIC = ZoneId.of("America/Los_Angeles");
	private static final ZoneId CENTRAL = ZoneId.of("America/Chicago");
	private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

	@Test
	void signInPageAndIds() {
		assertThat(IVisionPages.isSignInPage("<form><input type=\"password\" name=\"password\"></form>")).isTrue();
		assertThat(IVisionPages.isSignInPage("<h1>Dashboard</h1>")).isFalse();
		assertThat(IVisionPages.userGuid("GET https://x/gateway/kiosk_data.asp?user_guid={11111111-2222-3333-4444-555555555555}&kiosk_guid="))
			.isEqualTo("{11111111-2222-3333-4444-555555555555}");
		String picker = "<select name=\"kiosk\" class=\"x\"><option value=\"\"></option><optgroup label=\"Kiosks\">"
			+ "<option value=\"{AAAAAAAA-0000-0000-0000-000000000001}\">ShopEvent</option>"
			+ "<option value=\"{AAAAAAAA-0000-0000-0000-000000000002}\">ShopFront</option></optgroup></select>";
		assertThat(IVisionPages.kioskGuid(picker, "ShopFront")).isEqualTo("{AAAAAAAA-0000-0000-0000-000000000002}");
		// No name match: the first kiosk that isn't an event kiosk.
		assertThat(IVisionPages.kioskGuid(picker, "Other")).isEqualTo("{AAAAAAAA-0000-0000-0000-000000000002}");
	}

	@Test
	void kioskTimesMoveFromPacificToTheSalonsClock() throws Exception {
		String json = " {\"checkins\":[{\"mobile\":\"5555550101\",\"datatype\":\"checkin\",\"date_in\":\"12/14/2026 9:51:04 AM\"},"
			+ "{\"mobile\":\"15555550102\",\"date_in\":\"12/14/2026 10:30:00 PM\"},{\"mobile\":\"\",\"date_in\":\"12/14/2026 1:00:00 PM\"}]}";
		var entries = IVisionPages.entries(json, PACIFIC, CENTRAL);
		assertThat(entries).hasSize(2);
		assertThat(entries.get(0).at()).isEqualTo(LocalDateTime.of(2026, 12, 14, 11, 51, 4));
		// 10:30 PM Pacific is the next day in Central; a leading 1 is dropped.
		assertThat(entries.get(1).at().toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 15));
		assertThat(entries.get(1).mobile()).isEqualTo("5555550102");
		assertThat(IVisionPages.entries("{\"checkins\":[]}", PACIFIC, CENTRAL)).isEmpty();
	}

	@Test
	void dashboardNumbersAndBreakdowns() {
		String html = "<div class=\"panel-title\">Message Delivery Status</div><div class=\"panel-body\"><h4>1,200&nbsp;Sent This Month</h4></div>"
			+ "<div class=\"panel-title\">Failed Messages</div><div class=\"panel-body\"><h4>60&nbsp;Failed Messages</h4></div>"
			+ "<div class=\"panel-title\">Total Supported Contacts</div><div><h2>4,321</h2><small>Joined Last 30 Days</small><h3>12</h3></div>"
			+ "<div class=\"panel-title\">Coupons Issued Last 30 Days</div><div><h2>80</h2><small>Redeemed Last 30 Days</small><h3>20</h3></div>"
			+ "<script>var piedata_0 = [{label:\"<div> 95% - Delivered (1140)</div>\", data:[[1,1140]]}, "
			+ "{label:\"<div> 5% - Rejected (60)</div>\", data:[[1,60]]}]; var piedata_1 = [{label:\"<div> 100% - Expired (60)</div>\", data:[[1,60]]}];</script>";
		var d = IVisionPages.dashboard(html);
		assertThat(d.sentThisMonth()).isEqualTo(1200);
		assertThat(d.failedThisMonth()).isEqualTo(60);
		assertThat(d.supportedContacts()).isEqualTo(4321);
		assertThat(d.joinedLast30Days()).isEqualTo(12);
		assertThat(d.couponsIssuedLast30Days()).isEqualTo(80);
		assertThat(d.couponsRedeemedLast30Days()).isEqualTo(20);
		assertThat(d.delivery()).containsExactly(new IVisionPages.Slice("Delivered", 1140), new IVisionPages.Slice("Rejected", 60));
		assertThat(d.failures()).containsExactly(new IVisionPages.Slice("Expired", 60));
		// A page without them reads as blanks, not an error.
		assertThat(IVisionPages.dashboard("<p>nothing</p>").sentThisMonth()).isNull();
	}

	@Test
	void couponsWithNames() throws Exception {
		String names = "<tr id=\"{BBBBBBBB-0000-0000-0000-000000000001}\">\n <td class=\"text-primary\"><a href=\"c.asp\" title=\"x\">$5 off any service</a></td>";
		String json = "{\"nums\":{\"{bbbbbbbb-0000-0000-0000-000000000001}\":{\"issued\":30,\"issued_viewed\":12,\"issued_redeemed\":6,"
			+ "\"redeemed\":8,\"viewed\":14,\"expired\":3},\"{BBBBBBBB-0000-0000-0000-000000000009}\":{\"issued\":1}},\"type_msg\":\"show_nums\"}";
		var list = IVisionPages.couponNumbers(json, IVisionPages.couponNames(names));
		assertThat(list).hasSize(2);
		assertThat(list.get(0).name()).isEqualTo("$5 off any service");
		assertThat(list.get(0).issuedRedeemed()).isEqualTo(6);
		assertThat(list.get(0).redeemed()).isEqualTo(8);
		assertThat(list.get(1).name()).isEqualTo("A coupon no longer listed");
		assertThat(list.get(1).redeemed()).isZero();
	}

	@Test
	void monthlyListChange() {
		String html = "<td>New Contacts Added:</td><td><table><tr><td>43</td><td>TOTAL</td></tr></table></td>"
			+ "<td>Contacts Removed:</td><td><table><tr><td>18</td><td>TOTAL</td></tr></table></td>"
			+ "<td>Total Messages Sent:</td><td>5,600 (SMS: 1,002)</td>";
		var c = IVisionPages.mobileSummary(html);
		assertThat(c.added()).isEqualTo(43);
		assertThat(c.removed()).isEqualTo(18);
		assertThat(c.sent()).isEqualTo(5600);
	}

	@Test
	void oneClientsTotalsLinedUpFromTheRight() {
		// The header row carries the pager's text in front, as iVision's does.
		String html = "<table><form><tr><td><select><option>Date Joined</option></select></td></tr></form></table>"
			+ "<table><tr><td>Displaying 1 - 1 of</td><th>VIEW</th><th>MOBILE</th><th>DATE<br>JOINED</th><th>LAST<br>ACTIVITY</th>"
			+ "<th>LAST<br>CHECK-IN</th><th>TOTAL<br>CHECK-INS</th><th>LOYALTY<br>CYCLE</th><th>LAST<br>REWARD</th>"
			+ "<th>TOTAL<br>REWARDS</th><th>LAST<br>REDEMPTION</th><th>TOTAL REDEMPTIONS</th></tr>"
			+ "<tbody><tr><td></td><td>(555) 555-0101</td><td>1/29/2024 5:03p (CT)</td><td>12/14 12:55p (CT)</td>"
			+ "<td>12/14 12:55p (CT)</td><td>N/A</td><td>N/A</td><td>10/13 1:48p (CT)</td><td>6</td><td>--</td><td></td></tr></tbody></table>";
		var t = IVisionPages.clientTotals(html, "5555550101", TODAY);
		assertThat(t).isNotNull();
		assertThat(t.joined()).isEqualTo(LocalDateTime.of(2024, 1, 29, 17, 3));
		assertThat(t.lastCheckIn()).isEqualTo(LocalDateTime.of(2026, 12, 14, 12, 55));
		assertThat(t.lastReward()).isEqualTo(LocalDateTime.of(2026, 10, 13, 13, 48));
		assertThat(t.rewards()).isEqualTo(6);
		assertThat(t.lastRedemption()).isNull();
		assertThat(IVisionPages.clientTotals(html, "5555550199", TODAY)).isNull();
	}

	@Test
	void oneClientsEntriesGetTheirYears() {
		String html = "<table><tr><th>Kiosk</th><th>Option</th><th>Mobile</th><th>Actions</th><th>Data 1</th><th>Data 2</th><th>Data 3</th><th>Date</th></tr>"
			+ row("- Kiosk entry processed - Loyalty check in, goal not reached", "12/14 12:55p (CT)")
			+ row("- Facebook Like Sent", "12/14 12:55p (CT)")
			+ row("- Kiosk entry processed - Loyalty goal reached, sent offer message", "2/3 1:48p (CT)")
			+ row("- Kiosk entry processed - Loyalty check in, goal not reached", "11/20 9:05a (CT)")
			+ row("- Kiosk entry processed - User joins loyalty program", "1/29/2024 5:03p (CT)")
			+ "</table>";
		var e = IVisionPages.clientEntries(html, TODAY);
		assertThat(e).extracting(IVisionPages.ClientEntry::what).containsExactly(
			"Checked in", "Checked in and earned a reward", "Checked in", "Joined the loyalty program");
		assertThat(e.get(0).at()).isEqualTo(LocalDateTime.of(2026, 12, 14, 12, 55));
		assertThat(e.get(1).at()).isEqualTo(LocalDateTime.of(2026, 2, 3, 13, 48));
		// Going back past January: the year before.
		assertThat(e.get(2).at()).isEqualTo(LocalDateTime.of(2025, 11, 20, 9, 5));
		assertThat(e.get(3).at()).isEqualTo(LocalDateTime.of(2024, 1, 29, 17, 3));
	}

	private static String row(String action, String date) {
		return "<tr><td>Shop</td><td>Loyalty Check-in</td><td>(555) 555-0101</td><td>" + action + "</td><td></td><td></td><td></td><td>" + date + "</td></tr>";
	}

	@Test
	void kioskDaysWaitUntilTheDayIsOver() {
		LocalDate day = LocalDate.of(2026, 12, 14); // a Monday: closes 8pm, pulled 8:30pm
		LocalDateTime ready = DailySalesService.pullTime(day);
		assertThat(LoyaltyService.due(null, day, ready.minusMinutes(1))).isFalse();
		assertThat(LoyaltyService.due(null, day, ready)).isTrue();
		KioskDay early = new KioskDay(day);
		early.setPulledAt(ready.minusHours(3));
		assertThat(LoyaltyService.due(early, day, ready.plusHours(1))).isTrue();
		KioskDay done = new KioskDay(day);
		done.setPulledAt(ready.plusMinutes(5));
		assertThat(LoyaltyService.due(done, day, ready.plusDays(2))).isFalse();
	}

	@Test
	void checkInRateCountsOnlyOpenDaysWithBoth() {
		DailySales open = sales(LocalDate.of(2026, 12, 1), 40);
		DailySales noKiosk = sales(LocalDate.of(2026, 12, 2), 30);
		DailySales closed = new DailySales(LocalDate.of(2026, 12, 3));
		closed.setStatus(DailySales.Status.OK);
		closed.setStaffWorked(0);
		DailySales lastMonth = sales(LocalDate.of(2026, 11, 30), 50);
		KioskDay k1 = kiosk(LocalDate.of(2026, 12, 1), 30);
		KioskDay k3 = kiosk(LocalDate.of(2026, 12, 3), 2);
		KioskDay k0 = kiosk(LocalDate.of(2026, 11, 30), 25);
		var days = LoyaltyService.rateDays(List.of(open, noKiosk, closed, lastMonth),
			Map.of(k1.getDate(), k1, k3.getDate(), k3, k0.getDate(), k0));
		assertThat(days).extracting(LoyaltyService.RateDay::date)
			.containsExactly(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2));
		assertThat(LoyaltyService.totals(days, YearMonth.of(2026, 12))).containsExactly(30, 40);
		assertThat(LoyaltyService.totals(days, YearMonth.of(2026, 11))).containsExactly(25, 50);
	}

	private static DailySales sales(LocalDate date, int clients) {
		DailySales d = new DailySales(date);
		d.setStatus(DailySales.Status.OK);
		d.setStaffWorked(3);
		d.setClients(clients);
		d.setNetServiceSales(BigDecimal.TEN);
		return d;
	}

	private static KioskDay kiosk(LocalDate date, int visitors) {
		KioskDay k = new KioskDay(date);
		k.setVisitors(visitors);
		return k;
	}
}
