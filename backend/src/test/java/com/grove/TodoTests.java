package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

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
import org.springframework.test.web.servlet.ResultMatcher;

import com.grove.Domain.AppSetting;
import com.grove.Domain.Role;
import com.grove.Domain.TodoAssignment;
import com.grove.Domain.TodoItem;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.CelebrationTodoRepository;
import com.grove.Repository.TodoAssignmentRepository;
import com.grove.Repository.TodoItemRepository;
import com.grove.Repository.TodoTransferRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.CelebrationTodoService;
import com.grove.Service.SessionService;
import com.grove.Service.TodoReminderService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TodoTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired TodoAssignmentRepository assignments;
	@Autowired TodoItemRepository items;
	@Autowired TodoTransferRepository transfers;
	@Autowired CelebrationTodoRepository celebrationRecords;
	@Autowired CelebrationTodoService celebrationTodos;
	@Autowired AppSettingRepository settings;
	@Autowired UserNotificationRepository inbox;
	@Autowired TodoReminderService reminders;
	@MockBean JavaMailSender mailSender;

	private Cookie owner, gm, manager, manager2, rae, rio, lead, stylist;

	@BeforeEach
	void setUp() throws Exception {
		inbox.deleteAll();
		assignments.deleteAll();
		items.deleteAll();
		transfers.deleteAll();
		celebrationRecords.deleteAll();
		settings.deleteAll();
		sessions.deleteAll();
		users.deleteAll();
		owner = signUp("owner@grove.test", "Owner", "Person", null);
		gm = signUp("gm@grove.test", "Gia", "Ray", Role.GENERAL_MANAGER);
		manager = signUp("manny@grove.test", "Manny", "Reed", Role.MANAGER);
		manager2 = signUp("mo@grove.test", "Mo", "Lane", Role.MANAGER);
		rae = signUp("rae@grove.test", "Rae", "Hill", Role.RECEPTIONIST);
		rio = signUp("rio@grove.test", "Rio", "Park", Role.RECEPTIONIST);
		lead = signUp("lee@grove.test", "Lee", "Moss", Role.LEAD);
		stylist = signUp("ava@grove.test", "Ava", "Stone", null);
	}

	@Test
	void ownersAssignToEveryoneOnStaff() throws Exception {
		assign(owner, "Review the books", status().isCreated(), "gm@grove.test");
		assign(owner, "Order towels", status().isCreated(), "manny@grove.test");
		assign(owner, "Fold towels", status().isCreated(), "rae@grove.test");
		// Leads are their own group, and owners can put things on their own list.
		assign(owner, "Try the new color line", status().isBadRequest(), "ava@grove.test", "lee@grove.test");
		assign(owner, "Try the new color line", status().isCreated(), "ava@grove.test");
		assign(owner, "Train the new stylist", status().isCreated(), "lee@grove.test");
		assign(owner, "Pay the rent", status().isCreated(), "owner@grove.test");
		mvc.perform(get("/api/todos/mine").cookie(owner)).andExpect(jsonPath("$[0].text").value("Pay the rent"));
		mvc.perform(get("/api/todos/mine").cookie(stylist)).andExpect(jsonPath("$[0].text").value("Try the new color line"));
		mvc.perform(get("/api/todos/mine").cookie(gm)).andExpect(jsonPath("$[0].text").value("Review the books"));
		mvc.perform(get("/api/todos/assign-options").cookie(owner))
			.andExpect(jsonPath("$.groups.length()").value(5))
			.andExpect(jsonPath("$.groups[1].role").value("MANAGER"))
			.andExpect(jsonPath("$.groups[1].people.length()").value(3))
			.andExpect(jsonPath("$.groups[1].people[0].name").value("Gia Ray"))
			.andExpect(jsonPath("$.groups[1].people[1].name").value("Manny Reed"))
			.andExpect(jsonPath("$.groups[0].role").value("OWNER"))
			.andExpect(jsonPath("$.groups[2].role").value("LEAD"))
			.andExpect(jsonPath("$.groups[2].people.length()").value(1))
			.andExpect(jsonPath("$.groups[2].items[0].text").value("Train the new stylist"))
			.andExpect(jsonPath("$.groups[3].role").value("STYLIST"))
			.andExpect(jsonPath("$.groups[3].people.length()").value(1))
			.andExpect(jsonPath("$.groups[4].role").value("RECEPTIONIST"));
		// General managers and managers can get the same assignment.
		assign(owner, "Staff meeting", status().isCreated(), "gm@grove.test", "manny@grove.test");
	}

	@Test
	void generalManagersAssignToOwnersAndEveryoneBelowThem() throws Exception {
		assign(gm, "Order towels", status().isCreated(), "manny@grove.test");
		assign(gm, "Fold towels", status().isCreated(), "rae@grove.test");
		assign(gm, "Sweep", status().isCreated(), "ava@grove.test");
		assign(gm, "Sweep", status().isCreated(), "lee@grove.test");
		assign(gm, "Approve the color order", status().isCreated(), "owner@grove.test");
		assign(gm, "No", status().isForbidden(), "gm@grove.test");
		mvc.perform(get("/api/todos/assign-options").cookie(gm))
			.andExpect(jsonPath("$.groups.length()").value(5))
			.andExpect(jsonPath("$.groups[0].role").value("OWNER"))
			.andExpect(jsonPath("$.groups[1].role").value("MANAGER"))
			.andExpect(jsonPath("$.groups[1].people.length()").value(2))
			.andExpect(jsonPath("$.groups[1].people[0].name").value("Manny Reed"))
			.andExpect(jsonPath("$.groups[4].role").value("RECEPTIONIST"));
	}

	@Test
	void managersAssignToOwnersGeneralManagersAndEveryoneBelowThem() throws Exception {
		assign(manager, "Wipe the counter", status().isCreated(), "rae@grove.test");
		assign(manager, "No", status().isForbidden(), "mo@grove.test");
		assign(manager, "No", status().isForbidden(), "manny@grove.test");
		assign(manager, "Approve the time off", status().isCreated(), "gm@grove.test");
		mvc.perform(get("/api/todos/mine").cookie(gm))
			.andExpect(jsonPath("$[0].text").value("Approve the time off"))
			.andExpect(jsonPath("$[0].assignedByName").value("Manny Reed"));
		assign(manager, "Approve the color order", status().isCreated(), "owner@grove.test");
		assign(manager, "Sweep", status().isCreated(), "ava@grove.test");
		mvc.perform(get("/api/todos/assign-options").cookie(manager))
			.andExpect(jsonPath("$.groups.length()").value(5))
			.andExpect(jsonPath("$.groups[0].role").value("OWNER"))
			// Only the general manager: not themself or another manager.
			.andExpect(jsonPath("$.groups[1].role").value("MANAGER"))
			.andExpect(jsonPath("$.groups[1].people[*].name").value(contains("Gia Ray")))
			.andExpect(jsonPath("$.groups[2].role").value("LEAD"))
			.andExpect(jsonPath("$.groups[4].role").value("RECEPTIONIST"))
			.andExpect(jsonPath("$.groups[4].people[0].name").value("Rae Hill"))
			.andExpect(jsonPath("$.groups[4].people[1].name").value("Rio Park"));
	}

	@Test
	void leadsAssignToOwnersOnly() throws Exception {
		for (String no : List.of("gm@grove.test", "manny@grove.test", "lee@grove.test", "ava@grove.test", "rae@grove.test")) {
			assign(lead, "No", status().isForbidden(), no);
		}
		assign(lead, "Order more foils", status().isCreated(), "owner@grove.test");
		mvc.perform(get("/api/todos/mine").cookie(owner))
			.andExpect(jsonPath("$[0].text").value("Order more foils"))
			.andExpect(jsonPath("$[0].assignedByName").value("Lee Moss"));
		mvc.perform(get("/api/todos/assign-options").cookie(lead))
			.andExpect(jsonPath("$.groups.length()").value(1))
			.andExpect(jsonPath("$.groups[0].role").value("OWNER"))
			.andExpect(jsonPath("$.groups[0].people.length()").value(1))
			.andExpect(jsonPath("$.everyone.length()").value(0));

		// They see when it's done and can take it back, but the managers' extras stay closed.
		long id = assignments.findAll().get(0).getId();
		mvc.perform(get("/api/todos/assigned").cookie(lead)).andExpect(jsonPath("$[0].assigneeName").value("Owner Person"));
		transfer(lead, id, "gm@grove.test", status().isForbidden());
		mvc.perform(get("/api/todos/transfers").cookie(lead)).andExpect(status().isForbidden());
		mvc.perform(delete("/api/todos/" + id).cookie(lead)).andExpect(status().isNoContent());
	}

	@Test
	void onlyOwnersSeeWhatOwnersSaved() throws Exception {
		assign(owner, "Something private", status().isCreated(), "owner@grove.test");
		for (Cookie who : List.of(gm, manager, lead)) {
			mvc.perform(get("/api/todos/assign-options").cookie(who))
				.andExpect(jsonPath("$.groups[0].role").value("OWNER"))
				.andExpect(jsonPath("$.groups[0].items.length()").value(0));
		}
		long saved = items.findAll().get(0).getId();
		mvc.perform(delete("/api/todos/items/" + saved).cookie(gm)).andExpect(status().isNotFound());
		// What others send an owner isn't added to the owners' saved items.
		assign(manager, "Call the plumber", status().isCreated(), "owner@grove.test");
		assertThat(items.findAll()).hasSize(1);
		mvc.perform(get("/api/todos/assign-options").cookie(owner)).andExpect(jsonPath("$.groups[0].items.length()").value(1));
	}

	@Test
	void oneAssignmentGoesToOneGroup() throws Exception {
		assign(owner, "Sweep", status().isBadRequest(), "manny@grove.test", "rae@grove.test");
		assertThat(assignments.findAll()).isEmpty();
		assertThat(items.findAll()).isEmpty();
	}

	@Test
	void aDueDateIsOptionalAndCannotBeInThePast() throws Exception {
		LocalDate today = LocalDate.now(ZoneId.of("America/Chicago"));
		long rae = userId("rae@grove.test");
		assignDue("Yesterday", rae, "\"" + today.minusDays(1) + "\"", status().isBadRequest());
		assertThat(assignments.findAll()).isEmpty();
		assignDue("No date", rae, "null", status().isCreated());
		assignDue("Next week", rae, "\"" + today.plusDays(7) + "\"", status().isCreated());
		assignDue("Today", rae, "\"" + today + "\"", status().isCreated());

		// Soonest due first, no date last, for both sides.
		mvc.perform(get("/api/todos/mine").cookie(this.rae))
			.andExpect(jsonPath("$[0].text").value("Today"))
			.andExpect(jsonPath("$[0].dueDate").value(today.toString()))
			.andExpect(jsonPath("$[1].text").value("Next week"))
			.andExpect(jsonPath("$[2].text").value("No date"))
			.andExpect(jsonPath("$[2].dueDate").value(nullValue()));
		mvc.perform(get("/api/todos/assigned").cookie(manager))
			.andExpect(jsonPath("$[0].text").value("Today"))
			.andExpect(jsonPath("$[0].assigneeRole").value("RECEPTIONIST"))
			.andExpect(jsonPath("$[2].text").value("No date"));
	}

	@Test
	void everyoneElseCannotAssign() throws Exception {
		for (Cookie who : List.of(rae, stylist)) {
			assign(who, "No", status().isForbidden(), "owner@grove.test");
			assign(who, "No", status().isForbidden(), "rio@grove.test");
			mvc.perform(get("/api/todos/assign-options").cookie(who)).andExpect(status().isForbidden());
		}
		mvc.perform(get("/api/todos/mine")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/todos").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
	}

	@Test
	void oneBadPersonMeansNoOneGetsIt() throws Exception {
		assign(manager, "Sweep", status().isForbidden(), "rae@grove.test", "mo@grove.test");
		assertThat(assignments.findAll()).isEmpty();
		assertThat(items.findAll()).isEmpty();
	}

	@Test
	void anAssignmentNeedsTextAndPeople() throws Exception {
		assign(manager, "   ", status().isBadRequest(), "rae@grove.test");
		assign(manager, "Sweep", status().isBadRequest());
		mvc.perform(post("/api/todos").cookie(manager).contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"Sweep\",\"userIds\":[999999]}"))
			.andExpect(status().isBadRequest());
		// Someone deactivated can't be assigned to.
		var u = users.findByEmail("rae@grove.test").orElseThrow();
		u.setActive(false);
		users.save(u);
		assign(manager, "Sweep", status().isBadRequest(), "rae@grove.test");
	}

	@Test
	void assigningToSeveralGivesEachTheirOwnAndShowsWhoFinished() throws Exception {
		assign(manager, "Restock retail", status().isCreated(), "rae@grove.test", "rio@grove.test");

		String mine = mvc.perform(get("/api/todos/mine").cookie(rae))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].text").value("Restock retail"))
			.andExpect(jsonPath("$[0].assignedByName").value("Manny Reed"))
			.andExpect(jsonPath("$[0].completedAt").value(nullValue()))
			.andReturn().getResponse().getContentAsString();
		long id = Long.parseLong(mine.replaceAll(".*?\"id\":(\\d+).*", "$1"));

		mvc.perform(put("/api/todos/" + id + "/done").cookie(rae))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.completedAt").isNotEmpty());

		// Rio's copy is still open; Manny sees that, and when Rae finished. Done ones sort last.
		mvc.perform(get("/api/todos/mine").cookie(rio)).andExpect(jsonPath("$[0].completedAt").value(nullValue()));
		mvc.perform(get("/api/todos/assigned").cookie(manager))
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].assigneeName").value("Rio Park"))
			.andExpect(jsonPath("$[0].completedAt").value(nullValue()))
			.andExpect(jsonPath("$[1].assigneeName").value("Rae Hill"))
			.andExpect(jsonPath("$[1].completedAt").isNotEmpty());
		// Other assigners don't see it.
		mvc.perform(get("/api/todos/assigned").cookie(manager2)).andExpect(jsonPath("$.length()").value(0));

		// It's in the history of whoever did it and whoever assigned it, and nobody else's, however old it gets.
		var done = assignments.findById(id).orElseThrow();
		done.setCompletedAt(java.time.LocalDateTime.now().minusDays(90));
		assignments.save(done);
		history(rae).andExpect(jsonPath("$.mine[*].text").value(contains("Restock retail"))).andExpect(jsonPath("$.assigned").isEmpty());
		history(manager).andExpect(jsonPath("$.mine").isEmpty()).andExpect(jsonPath("$.assigned[*].assigneeName").value(contains("Rae Hill")));
		for (Cookie other : new Cookie[] {rio, manager2}) {
			history(other).andExpect(jsonPath("$.mine").isEmpty()).andExpect(jsonPath("$.assigned").isEmpty());
		}

		// A mistaken check can be undone.
		mvc.perform(put("/api/todos/" + id + "/not-done").cookie(rae)).andExpect(jsonPath("$.completedAt").value(nullValue()));
		history(rae).andExpect(jsonPath("$.mine").isEmpty());
	}

	@Test
	void onlyTheAssigneeChecksItOffAndOnlyTheAssignerTakesItBack() throws Exception {
		assign(manager, "Sweep", status().isCreated(), "rae@grove.test");
		long id = assignments.findAll().get(0).getId();
		for (Cookie other : List.of(manager, owner, rio)) {
			mvc.perform(put("/api/todos/" + id + "/done").cookie(other)).andExpect(status().isNotFound());
		}
		for (Cookie other : List.of(rae, owner, manager2)) {
			mvc.perform(delete("/api/todos/" + id).cookie(other)).andExpect(status().isNotFound());
		}
		mvc.perform(delete("/api/todos/" + id).cookie(manager)).andExpect(status().isNoContent());
		mvc.perform(get("/api/todos/mine").cookie(rae)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void assignedItemsAreSavedForTheDropdownWithoutDuplicates() throws Exception {
		assign(manager, "  Restock retail ", status().isCreated(), "rae@grove.test");
		// The same words in a different case reuse the saved one, for any assigner.
		assign(gm, "RESTOCK RETAIL", status().isCreated(), "rio@grove.test");
		assign(owner, "Backup the register", status().isCreated(), "rio@grove.test");

		mvc.perform(get("/api/todos/assign-options").cookie(manager))
			.andExpect(jsonPath("$.groups[4].items.length()").value(2))
			.andExpect(jsonPath("$.groups[4].items[0].text").value("Backup the register"))
			.andExpect(jsonPath("$.groups[4].items[1].text").value("Restock retail"));
		mvc.perform(get("/api/todos/mine").cookie(rio)).andExpect(jsonPath("$[0].text").value("Restock retail"));

		// Removing from the dropdown leaves it on lists. Only assigners can.
		long saved = items.findAll().stream().filter(i -> i.getText().equals("Restock retail")).findFirst().orElseThrow().getId();
		mvc.perform(delete("/api/todos/items/" + saved).cookie(rae)).andExpect(status().isForbidden());
		mvc.perform(delete("/api/todos/items/" + saved).cookie(manager)).andExpect(status().isNoContent());
		mvc.perform(delete("/api/todos/items/" + saved).cookie(manager)).andExpect(status().isNotFound());
		mvc.perform(get("/api/todos/assign-options").cookie(manager)).andExpect(jsonPath("$.groups[4].items.length()").value(1));
		mvc.perform(get("/api/todos/mine").cookie(rae)).andExpect(jsonPath("$[0].text").value("Restock retail"));
	}

	@Test
	void eachGroupKeepsItsOwnSavedItems() throws Exception {
		assign(owner, "Review the books", status().isCreated(), "gm@grove.test");
		assign(owner, "Order towels", status().isCreated(), "manny@grove.test");
		assign(owner, "Fold towels", status().isCreated(), "rae@grove.test");
		// The same words can be saved for two groups, and removing one leaves the other.
		assign(owner, "Fold towels", status().isCreated(), "manny@grove.test");

		// What a general manager was given is in the Managers list.
		mvc.perform(get("/api/todos/assign-options").cookie(owner))
			.andExpect(jsonPath("$.groups[1].items.length()").value(3))
			.andExpect(jsonPath("$.groups[1].items[0].text").value("Fold towels"))
			.andExpect(jsonPath("$.groups[1].items[1].text").value("Order towels"))
			.andExpect(jsonPath("$.groups[1].items[2].text").value("Review the books"))
			.andExpect(jsonPath("$.groups[4].items.length()").value(1))
			.andExpect(jsonPath("$.groups[4].items[0].text").value("Fold towels"));

		long managersCopy = items.findAll().stream()
			.filter(i -> i.getRole() == Role.MANAGER && i.getText().equals("Fold towels")).findFirst().orElseThrow().getId();
		mvc.perform(delete("/api/todos/items/" + managersCopy).cookie(owner)).andExpect(status().isNoContent());
		mvc.perform(get("/api/todos/assign-options").cookie(owner))
			.andExpect(jsonPath("$.groups[1].items.length()").value(2))
			.andExpect(jsonPath("$.groups[4].items[0].text").value("Fold towels"));
	}

	@Test
	void itemsSavedForGeneralManagersBeforeTheGroupsMergedShowUnderManagers() throws Exception {
		TodoItem old = new TodoItem();
		old.setText("Older item");
		old.setRole(Role.GENERAL_MANAGER);
		items.save(old);
		mvc.perform(get("/api/todos/assign-options").cookie(owner))
			.andExpect(jsonPath("$.groups[1].items[0].text").value("Older item"))
			.andExpect(jsonPath("$.groups[4].items.length()").value(0));
		assign(owner, "older item", status().isCreated(), "manny@grove.test");
		assertThat(items.findAll()).hasSize(1);
	}

	@Test
	void itemsSavedBeforeGroupsShowForEveryGroupAndAreNotDuplicated() throws Exception {
		TodoItem old = new TodoItem();
		old.setText("Older item");
		items.save(old);
		mvc.perform(get("/api/todos/assign-options").cookie(owner))
			.andExpect(jsonPath("$.groups[0].items[0].text").value("Older item"))
			.andExpect(jsonPath("$.groups[1].items[0].text").value("Older item"));
		assign(owner, "older ITEM", status().isCreated(), "rae@grove.test");
		assertThat(items.findAll()).hasSize(1);
		mvc.perform(get("/api/todos/mine").cookie(rae)).andExpect(jsonPath("$[0].text").value("Older item"));
	}

	@Test
	void someoneWithItStillOpenIsNotGivenItAgain() throws Exception {
		assign(manager, "Sweep", status().isCreated(), "rae@grove.test");
		assign(manager, "Sweep", status().isConflict(), "rae@grove.test");
		// Rio still gets it, Rae doesn't get a second copy.
		assign(manager, "Sweep", status().isCreated(), "rae@grove.test", "rio@grove.test");
		assertThat(assignments.findAll()).hasSize(2);

		// Once it's done it can be assigned again, like a daily chore.
		long raes = assignments.findAll().stream()
			.filter(t -> t.getAssigneeId().equals(userId("rae@grove.test"))).findFirst().orElseThrow().getId();
		mvc.perform(put("/api/todos/" + raes + "/done").cookie(rae)).andExpect(status().isOk());
		assign(manager, "Sweep", status().isCreated(), "rae@grove.test");
	}

	@Test
	void deletingAnAccountClearsTheirListAndKeepsWhatTheyAssigned() throws Exception {
		assign(manager, "Sweep", status().isCreated(), "rae@grove.test");
		assign(gm, "Mop", status().isCreated(), "manny@grove.test");
		mvc.perform(delete("/api/admin/team/" + userId("manny@grove.test")).cookie(owner)).andExpect(status().is2xxSuccessful());
		assertThat(assignments.findAll()).hasSize(1);
		mvc.perform(get("/api/todos/mine").cookie(rae)).andExpect(jsonPath("$[0].assignedByName").value("Former employee"));
	}

	@Test
	void managersAndUpTransferAndItIsRecorded() throws Exception {
		assign(owner, "Order towels", status().isCreated(), "manny@grove.test");
		long id = assignments.findAll().get(0).getId();
		// Not someone else's, not by staff, and not to nobody or the same person.
		transfer(manager2, id, "mo@grove.test", status().isNotFound());
		transfer(rae, id, "rio@grove.test", status().isForbidden());
		transfer(manager, id, "manny@grove.test", status().isBadRequest());
		mvc.perform(put("/api/todos/" + id + "/transfer").cookie(manager).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest());

		transfer(manager, id, "ava@grove.test", status().isOk());
		mvc.perform(get("/api/todos/mine").cookie(manager)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/todos/mine").cookie(stylist))
			.andExpect(jsonPath("$[0].text").value("Order towels"))
			.andExpect(jsonPath("$[0].assignedByName").value("Owner Person"))
			.andExpect(jsonPath("$[0].transfers[0].fromName").value("Manny Reed"))
			.andExpect(jsonPath("$[0].transfers[0].toName").value("Ava Stone"))
			.andExpect(jsonPath("$[0].transfers[0].byName").value("Manny Reed"));
		// Whoever assigned it can move it again, and both moves are kept.
		transfer(owner, id, "gm@grove.test", status().isOk());
		mvc.perform(get("/api/todos/assigned").cookie(owner))
			.andExpect(jsonPath("$[0].assigneeName").value("Gia Ray"))
			.andExpect(jsonPath("$[0].transfers.length()").value(2));

		// The record outlives the to-do. Managers see the ones they were part of, staff none.
		mvc.perform(delete("/api/todos/" + id).cookie(owner)).andExpect(status().isNoContent());
		mvc.perform(get("/api/todos/transfers").cookie(owner))
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].toName").value("Gia Ray"))
			.andExpect(jsonPath("$[1].text").value("Order towels"));
		mvc.perform(get("/api/todos/transfers").cookie(manager)).andExpect(jsonPath("$.length()").value(1));
		mvc.perform(get("/api/todos/transfers").cookie(manager2)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/todos/transfers").cookie(stylist)).andExpect(status().isForbidden());
	}

	@Test
	void finishedOnesAndDuplicatesAreNotTransferred() throws Exception {
		assign(manager, "Sweep", status().isCreated(), "rae@grove.test", "rio@grove.test");
		long raes = assignments.findAll().stream()
			.filter(t -> t.getAssigneeId().equals(userId("rae@grove.test"))).findFirst().orElseThrow().getId();
		transfer(manager, raes, "rio@grove.test", status().isConflict());
		mvc.perform(put("/api/todos/" + raes + "/done").cookie(rae)).andExpect(status().isOk());
		transfer(manager, raes, "ava@grove.test", status().isBadRequest());
		assertThat(transfers.findAll()).isEmpty();
	}

	@Test
	void birthdaysAndAnniversariesMakeToDosOnce() throws Exception {
		LocalDate today = LocalDate.of(2026, 12, 10);
		celebrate("ava@grove.test", LocalDate.of(1990, 1, 5), LocalDate.of(2023, 12, 12));
		// Nobody's picked yet.
		celebrationTodos.update(today);
		assertThat(assignments.findAll()).isEmpty();

		pick(manager, "owner@grove.test", status().isForbidden());
		settings.save(new AppSetting(CelebrationTodoService.PERSON_KEY, userId("owner@grove.test").toString()));
		celebrationTodos.update(today);
		celebrationTodos.update(today);
		assertThat(texts()).containsExactlyInAnyOrder(
			"Gift ordered: Ava Stone's birthday, Jan 5", "Band post: Ava Stone's birthday, Jan 5", "Social media post: Ava Stone's birthday, Jan 5",
			"Gift ordered: Ava Stone's 3-year work anniversary, Dec 12", "Band post: Ava Stone's 3-year work anniversary, Dec 12",
			"Social media post: Ava Stone's 3-year work anniversary, Dec 12");
		assertThat(assignments.findAll()).allMatch(t -> t.getAssigneeId().equals(userId("owner@grove.test")));
		assertThat(todo("Gift ordered: Ava Stone's birthday").getDueDate()).isEqualTo(LocalDate.of(2026, 12, 29));
		assertThat(todo("Gift ordered: Ava Stone's 3").getDueDate()).isEqualTo(today);
		assertThat(todo("Band post: Ava Stone's birthday").getDueDate()).isEqualTo(LocalDate.of(2027, 1, 5));

		// They're only on the list of whoever has them, who can hand one off. Only owners take one off, and it isn't made again.
		long band = todo("Band post: Ava Stone's birthday").getId();
		mvc.perform(get("/api/todos/mine").cookie(owner)).andExpect(jsonPath("$.length()").value(6));
		mvc.perform(get("/api/todos/assigned").cookie(owner)).andExpect(jsonPath("$.length()").value(0));
		for (String list : new String[] {"mine", "assigned"}) {
			mvc.perform(get("/api/todos/" + list).cookie(manager)).andExpect(jsonPath("$.length()").value(0));
		}
		transfer(manager, band, "rae@grove.test", status().isNotFound());
		transfer(owner, band, "rae@grove.test", status().isOk());
		mvc.perform(get("/api/todos/assigned").cookie(owner)).andExpect(jsonPath("$[*].assigneeName").value(contains("Rae Hill")));
		mvc.perform(get("/api/todos/mine").cookie(rae))
			.andExpect(jsonPath("$[0].assignedByName").value("Birthdays and anniversaries"))
			.andExpect(jsonPath("$[0].transfers[0].byName").value("Owner Person"));
		long social = todo("Social media post: Ava Stone's birthday").getId();
		mvc.perform(delete("/api/todos/" + social).cookie(manager)).andExpect(status().isNotFound());
		mvc.perform(delete("/api/todos/" + social).cookie(owner)).andExpect(status().isNoContent());

		// A corrected birthday moves the ones left, on whoever's list they're on.
		celebrate("ava@grove.test", LocalDate.of(1990, 1, 20), LocalDate.of(2023, 12, 12));
		celebrationTodos.update(today);
		assertThat(assignments.findAll()).hasSize(5);
		var moved = assignments.findById(band).orElseThrow();
		assertThat(moved.getText()).isEqualTo("Band post: Ava Stone's birthday, Jan 20");
		assertThat(moved.getDueDate()).isEqualTo(LocalDate.of(2027, 1, 20));
		assertThat(moved.getAssigneeId()).isEqualTo(userId("rae@grove.test"));

		// Someone who left: finished ones stay, the rest go.
		mvc.perform(put("/api/todos/" + band + "/done").cookie(rae)).andExpect(status().isOk());
		history(rae).andExpect(jsonPath("$.mine.length()").value(1));
		history(owner).andExpect(jsonPath("$.assigned.length()").value(1));
		history(manager).andExpect(jsonPath("$.mine").isEmpty()).andExpect(jsonPath("$.assigned").isEmpty());
		var ava = users.findByEmail("ava@grove.test").orElseThrow();
		ava.setActive(false);
		users.save(ava);
		celebrationTodos.update(today);
		assertThat(assignments.findAll()).extracting(TodoAssignment::getId).containsExactly(band);
	}

	@Test
	void pickingSomeoneMakesTheComingOnesRightAway() throws Exception {
		LocalDate today = LocalDate.now(ZoneId.of("America/Chicago"));
		celebrate("ava@grove.test", LocalDate.of(1988, today.getMonth(), Math.min(today.getDayOfMonth(), 28)).plusMonths(1), null);
		mvc.perform(get("/api/todos/celebrations/person").cookie(manager)).andExpect(jsonPath("$.person").value(nullValue()));
		pick(owner, "gm@grove.test", status().isOk());
		mvc.perform(get("/api/todos/celebrations/person").cookie(manager)).andExpect(jsonPath("$.person.name").value("Gia Ray"));
		mvc.perform(get("/api/todos/mine").cookie(gm)).andExpect(jsonPath("$.length()").value(3));
	}

	@Test
	void aToDoNotDoneByItsDueDateIsToldAboutOnce() throws Exception {
		LocalDate due = LocalDate.now(ZoneId.of("America/Chicago")).plusDays(3);
		assignDue("Restock retail", userId("rae@grove.test"), "\"" + due + "\"", status().isCreated());
		assignDue("Sweep", userId("rae@grove.test"), "\"" + due + "\"", status().isCreated());
		assignDue("Done in time", userId("rio@grove.test"), "\"" + due + "\"", status().isCreated());
		assignDue("No date", userId("rio@grove.test"), "null", status().isCreated());
		mvc.perform(put("/api/todos/" + todo("Done in time").getId() + "/done").cookie(rio)).andExpect(status().isOk());

		// Not on the day it's due, which isn't over yet.
		reminders.remind(due);
		assertThat(inbox.findAll()).isEmpty();
		reminders.remind(due.plusDays(1));
		reminders.remind(due.plusDays(1));
		reminders.remind(due.plusDays(2));
		String was = " (was due " + due.format(java.time.format.DateTimeFormatter.ofPattern("MMM d")) + ")";
		assertThat(told("rae@grove.test")).containsExactly("2 to-dos past due: Restock retail" + was + ", Sweep" + was);
		assertThat(told("manny@grove.test")).containsExactly(
			"2 to-dos you assigned aren't done: Rae Hill: Restock retail" + was + ", Rae Hill: Sweep" + was);
		assertThat(inbox.findAll()).hasSize(2);

		// Handed to someone else while late: they hear about it too.
		transfer(manager, todo("Sweep").getId(), "rio@grove.test", status().isOk());
		reminders.remind(due.plusDays(3));
		assertThat(told("rio@grove.test")).containsExactly("To-do past due: Sweep" + was);
	}

	@Test
	void assignersCanTurnOffHearingAboutUndoneToDos() throws Exception {
		LocalDate due = LocalDate.now(ZoneId.of("America/Chicago"));
		for (Cookie who : List.of(owner, gm, manager, lead)) {
			mvc.perform(get("/api/notifications/choices").cookie(who))
				.andExpect(jsonPath("$[?(@.kind=='ASSIGNED_TODOS_NOT_DONE')].on").value(true));
		}
		for (Cookie who : List.of(rae, stylist)) {
			mvc.perform(get("/api/notifications/choices").cookie(who))
				.andExpect(jsonPath("$[?(@.kind=='ASSIGNED_TODOS_NOT_DONE')]").isEmpty())
				.andExpect(jsonPath("$[?(@.kind=='TODOS_PAST_DUE')].on").value(true));
		}
		mvc.perform(put("/api/notifications/choices").cookie(manager).contentType(MediaType.APPLICATION_JSON)
				.content("{\"kind\":\"ASSIGNED_TODOS_NOT_DONE\",\"on\":false}")).andExpect(status().isOk());
		assignDue("Restock retail", userId("rae@grove.test"), "\"" + due + "\"", status().isCreated());
		// Your own to-do is one message, not two.
		mvc.perform(post("/api/todos").cookie(owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"Pay the rent\",\"userIds\":[" + userId("owner@grove.test") + "],\"dueDate\":\"" + due + "\"}"))
			.andExpect(status().isCreated());
		reminders.remind(due.plusDays(1));
		assertThat(told("rae@grove.test")).hasSize(1);
		assertThat(told("manny@grove.test")).isEmpty();
		assertThat(told("owner@grove.test")).hasSize(1).first().asString().startsWith("To-do past due: Pay the rent");
	}

	private List<String> told(String email) {
		Long id = userId(email);
		return inbox.findAll().stream().filter(n -> n.getUserId().equals(id)).map(n -> n.getTitle() + ": " + n.getBody()).toList();
	}

	@Test
	void finishedOnesCanBeDeletedFromTheHistory() throws Exception {
		assign(manager, "Restock retail", status().isCreated(), "rae@grove.test", "rio@grove.test");
		assign(manager, "Wash towels", status().isCreated(), "rae@grove.test");
		var all = assignments.findAll();
		long rios = all.stream().filter(t -> t.getAssigneeId().equals(users.findByEmail("rio@grove.test").orElseThrow().getUserId()))
			.findFirst().orElseThrow().getId();
		var raes = all.stream().filter(t -> t.getId() != rios).map(t -> t.getId()).toList();
		// Not until it's done.
		mvc.perform(delete("/api/todos/history/" + raes.get(0)).cookie(rae)).andExpect(status().isBadRequest());
		for (Long id : raes) mvc.perform(put("/api/todos/" + id + "/done").cookie(rae)).andExpect(status().isOk());

		// Out of Rae's history, but Manny still sees it was done. Nobody else can delete it.
		mvc.perform(delete("/api/todos/history/" + raes.get(0)).cookie(rio)).andExpect(status().isNotFound());
		mvc.perform(delete("/api/todos/history/" + raes.get(0)).cookie(manager2)).andExpect(status().isNotFound());
		mvc.perform(delete("/api/todos/history/" + raes.get(0)).cookie(rae)).andExpect(status().isNoContent());
		history(rae).andExpect(jsonPath("$.mine.length()").value(1));
		mvc.perform(delete("/api/todos/history").param("part", "MINE").cookie(rae)).andExpect(status().isNoContent());
		history(rae).andExpect(jsonPath("$.mine").isEmpty());
		history(manager).andExpect(jsonPath("$.assigned.length()").value(2));

		// Whoever assigned it deletes it for good. Ones still open stay.
		mvc.perform(delete("/api/todos/history/" + raes.get(0)).cookie(manager)).andExpect(status().isNoContent());
		org.junit.jupiter.api.Assertions.assertFalse(assignments.existsById(raes.get(0)));
		mvc.perform(delete("/api/todos/history").param("part", "ASSIGNED").cookie(manager)).andExpect(status().isNoContent());
		org.junit.jupiter.api.Assertions.assertEquals(1, assignments.count());
		mvc.perform(get("/api/todos/mine").cookie(rio)).andExpect(jsonPath("$.length()").value(1));
	}

	private org.springframework.test.web.servlet.ResultActions history(Cookie who) throws Exception {
		return mvc.perform(get("/api/todos/history").cookie(who)).andExpect(status().isOk());
	}

	private void celebrate(String email, LocalDate birthday, LocalDate hired) {
		var u = users.findByEmail(email).orElseThrow();
		u.setBirthday(birthday);
		u.setHireDate(hired);
		users.save(u);
	}

	private List<String> texts() {
		return assignments.findAll().stream().map(TodoAssignment::getText).toList();
	}

	private TodoAssignment todo(String start) {
		return assignments.findAll().stream().filter(t -> t.getText().startsWith(start)).findFirst().orElseThrow();
	}

	private void pick(Cookie who, String email, ResultMatcher expected) throws Exception {
		mvc.perform(put("/api/todos/celebrations/person").cookie(who).contentType(MediaType.APPLICATION_JSON)
				.content("{\"userId\":" + userId(email) + "}"))
			.andExpect(expected);
	}

	private void transfer(Cookie who, long id, String email, ResultMatcher expected) throws Exception {
		mvc.perform(put("/api/todos/" + id + "/transfer").cookie(who).contentType(MediaType.APPLICATION_JSON)
				.content("{\"userId\":" + userId(email) + "}"))
			.andExpect(expected);
	}

	private void assign(Cookie who, String text, ResultMatcher expected, String... emails) throws Exception {
		String ids = List.of(emails).stream().map(e -> String.valueOf(userId(e))).collect(Collectors.joining(","));
		mvc.perform(post("/api/todos").cookie(who).contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"" + text + "\",\"userIds\":[" + ids + "]}"))
			.andExpect(expected);
	}

	private void assignDue(String text, long userId, String dueJson, ResultMatcher expected) throws Exception {
		mvc.perform(post("/api/todos").cookie(manager).contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"" + text + "\",\"userIds\":[" + userId + "],\"dueDate\":" + dueJson + "}"))
			.andExpect(expected);
	}

	private Long userId(String email) {
		return users.findByEmail(email).orElseThrow().getUserId();
	}

	private Cookie signUp(String email, String first, String last, Role role) throws Exception {
		Cookie cookie = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
					+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		if (role != null) {
			var u = users.findByEmail(email).orElseThrow();
			u.setRoles(role);
			users.save(u);
		}
		return cookie;
	}
}
