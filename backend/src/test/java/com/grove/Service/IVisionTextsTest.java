package com.grove.Service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.grove.Service.IVisionPages.Entry;
import com.grove.Service.IVisionTexts.Campaign;
import com.grove.Service.IVisionTexts.SentText;

/** Made-up texts and phone numbers only. */
class IVisionTextsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

	private static String row(String mobile, String status, String when, String message) {
		return "<tr class=\"nmsg_tr\"><td>11111</td><td><a href=\"x\">KEYWORD</a></td><td><a href=\"y\"><u>" + mobile + "</u></a></td>"
			+ "<td>CARRIER</td><td>" + status + "</td><td></td><td nowrap>" + when + "</td></tr>"
			+ "<tr class=\"msg_tr\"><td colspan=\"9\"><i class=\"fa\" title=\"SMS\"></i> " + message + "</td></tr>";
	}

	@Test
	void readsTheSentLog() {
		String html = "<table><tr><td>Messaging Code</td><td>Keyword</td></tr>"
			+ row("5555550100", "DELIVERED", "Today 6:03p (CT)", "Holiday sale! Tap https://short.example/abc &amp; save")
			+ row("5555550101", "REJECTED", "12/9 10:15a (CT)", "Holiday sale! Tap https://short.example/xyz &amp; save")
			+ row("bad", "DELIVERED", "12/9 10:15a (CT)", "skipped")
			+ "</table><div>1 - 1,000 of 5,152</div>";
		List<SentText> t = IVisionTexts.sentTexts(html, TODAY, TODAY);
		assertEquals(2, t.size());
		assertEquals(new SentText("5555550100", LocalDateTime.of(2026, 12, 15, 18, 3), "DELIVERED",
			"Holiday sale! Tap https://short.example/abc & save"), t.get(0));
		assertEquals(LocalDateTime.of(2026, 12, 9, 10, 15), t.get(1).at());
		assertArrayEquals(new int[] { 1, 1000, 5152 }, IVisionTexts.pager(html));
		// A December day read in a January range is last year's.
		assertEquals(LocalDateTime.of(2025, 12, 30, 9, 0), IVisionTexts.when("12/30 9:00a (CT)", LocalDate.of(2026, 1, 5), TODAY));
		assertEquals(LocalDateTime.of(2026, 12, 14, 0, 30), IVisionTexts.when("Yesterday 12:30a (CT)", TODAY, TODAY));
	}

	@Test
	void groupsCopiesOfAMessage() {
		assertEquals(IVisionTexts.key("Tap 2 redeem $5 off! EXP 02/13/27 https://urlme.example/a5"),
			IVisionTexts.key("Tap 2 redeem $5 off! EXP 03/01/27 urlme.us/zz9"));
		assertEquals("notice:redeemed", IVisionTexts.key("Coupon Redeemed: $10 off - Redeemed at: 12/4/2026 4:58:17 PM"));
		assertEquals("Tap 2 redeem $5 off!", IVisionTexts.label("k", "Tap 2 redeem $5 off! https://urlme.example/a5"));
	}

	@Test
	void followsEachCampaignToTheKiosk() {
		LocalDateTime sent = LocalDateTime.of(2026, 12, 1, 10, 0);
		List<SentText> texts = List.of(
			new SentText("5555550100", sent, "DELIVERED", "Sale this week https://x.example/1"),
			new SentText("5555550101", sent, "DELIVERED TO CARRIER", "Sale this week https://x.example/2"),
			new SentText("5555550102", sent, "FAILED", "Sale this week https://x.example/3"),
			new SentText("5555550100", sent.plusDays(2), "DELIVERED", "Sale this week https://x.example/4"),
			new SentText("5555550101", sent.plusHours(1), "DELIVERED", "You are opted out of Example Salon"),
			new SentText("5555550100", sent.plusDays(3), "DELIVERED", "Coupon Redeemed: $5 off - Redeemed at: 12/4/2026"),
			new SentText("5555550109", sent, "DELIVERED", "Hi, your appointment moved to 3pm"));
		List<Entry> visits = List.of(
			new Entry("5555550100", sent.plusDays(5)),          // came back
			new Entry("5555550102", sent.plusDays(20)),         // too late
			new Entry("5555550101", sent.minusDays(1)));        // before the text
		List<Entry> redemptions = List.of(new Entry("5555550100", sent.plusDays(3)));
		List<Campaign> c = IVisionTexts.campaigns(texts, visits, redemptions);
		assertEquals(4, c.size());
		assertEquals("one-off texts", c.get(3).name());
		assertEquals(1, c.get(3).texts());
		Campaign sale = c.get(0);
		assertEquals("Sale this week", sale.name());
		assertEquals(4, sale.texts());
		assertEquals(3, sale.people());
		assertEquals(3, sale.delivered());
		assertEquals(1, sale.notDelivered());
		assertEquals(1, sale.cameBack());
		assertEquals(1, sale.redeemed());
		assertEquals(1, sale.optedOut());
		assertEquals(sent, sale.firstSent());
		assertEquals(sent.plusDays(2), sale.lastSent());
		// Notices come last and aren't followed to the kiosk.
		assertEquals("notice", c.get(1).kind());
		assertNull(c.get(1).cameBack());
	}
}
