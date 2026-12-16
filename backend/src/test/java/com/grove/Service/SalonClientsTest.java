package com.grove.Service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.grove.Service.SalonClients.Line;
import com.grove.Service.SalonClients.Match;
import com.grove.Service.SalonClients.Phone;
import com.grove.Service.SalonClients.StylistCount;

/** Made-up clients, employees and report rows only. */
class SalonClientsTest {

	private static final String SEARCH = """
		{"response":{"storeClients":{"response":[
		 {"id":11,"isDeleted":false,"name":"Pat Example  _","phoneNumbers":{"cellPhone":"555-555-0100","workPhone":null,"homePhone":"555-555-0199"}},
		 {"id":12,"isDeleted":false,"name":"Sam Example","phoneNumbers":{"cellPhone":"555-555-01001","workPhone":null,"homePhone":"(555) 555-0100"}},
		 {"id":13,"isDeleted":true,"name":"Gone Example","phoneNumbers":{"cellPhone":"555-555-0100"}},
		 {"id":14,"isDeleted":false,"name":"Lee Other","phoneNumbers":{"cellPhone":"555-555-0101"}}
		]}}}""";

	@Test
	void readsSearchMatchesAndPhones() throws Exception {
		List<Match> all = SalonClients.matches(SEARCH);
		assertEquals(3, all.size());
		assertEquals(new Match(11, "Pat Example", List.of(new Phone("Cell", "5555550100"), new Phone("Home", "5555550199"))), all.get(0));
		// An 11-digit number that isn't 1 + 10 digits isn't a phone.
		assertEquals(List.of(new Phone("Home", "5555550100")), all.get(1).phones());
	}

	@Test
	void keepsOnlyExactPhoneMatches() throws Exception {
		List<Match> m = SalonClients.withPhone(SEARCH, "5555550100");
		assertEquals(List.of(11L, 12L), m.stream().map(Match::id).toList());
	}

	@Test
	void tenDigits() {
		assertEquals("5555550100", SalonClients.tenDigits("1 (555) 555-0100"));
		assertNull(SalonClients.tenDigits("555-0100"));
	}

	@Test
	void readsEmployees() throws Exception {
		Map<Long, String> e = SalonClients.employees("""
			{"total":2,"response":[{"id":7,"code":"101","name":"Ava","fullName":"Ava  Stone"},{"id":8,"code":"102","name":"Bo","fullName":""}]}""");
		assertEquals(Map.of(7L, "Ava Stone", 8L, "Bo"), e);
	}

	@Test
	void readsServiceLinesAndCountsByStylist() {
		String html = """
			<table><tr><td>Client Name</td><td>Serv Code</td><td>Stylist Code</td></tr>
			<tr class="notodd"><td><a href="#" onclick="displayClient(11); return false">Pat Example</a></td>
			 <td><a onclick="displayService(3)">MHC</a></td><td><a onclick="displayEmployee(7); return false">101</a></td></tr>
			<tr><td><a onclick="displayClient(11)">Pat Example</a></td><td>SHAMPOO</td><td><a onclick="displayEmployee(7)">101</a></td></tr>
			<tr><td><a onclick="displayClient(21)">Kim Example</a></td><td>WHC</td><td><a onclick="displayEmployee(7)">101</a></td></tr>
			<tr><td><a onclick="displayClient(11)">Pat Example</a></td><td>COLOR</td><td><a onclick="displayEmployee(8)">102</a></td></tr>
			<tr><td><a onclick="displayClient(22)">Jo Example</a></td><td>WHC</td><td><a onclick="displayEmployee(9)">103</a></td></tr>
			<tr><td colspan="3">Total</td></tr></table>""";
		List<Line> lines = SalonClients.serviceLines(html);
		assertEquals(5, lines.size());
		List<StylistCount> counts = SalonClients.byStylist(lines, Map.of(7L, "Ava Stone", 8L, "Bo"), Set.of(11L));
		assertEquals(List.of(
			new StylistCount("Ava Stone", 2, 1),
			new StylistCount("Bo", 1, 1),
			new StylistCount("Employee 9", 1, 0)), counts);
	}
}
