package com.grove.Controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.grove.Domain.User;
import com.grove.Service.HaircutTimesService.HaircutTimes;
import com.grove.Service.MeetingGoalService;
import com.grove.Service.MeetingGoalService.GoalInput;
import com.grove.Service.MeetingGoalService.GoalList;
import com.grove.Service.MeetingService;
import com.grove.Service.MeetingService.AssignInput;
import com.grove.Service.MeetingService.AssignmentView;
import com.grove.Service.MeetingService.ChangeInput;
import com.grove.Service.MeetingService.MeetingInput;
import com.grove.Service.MeetingService.MeetingNumbers;
import com.grove.Service.MeetingService.MeetingRecord;
import com.grove.Service.MeetingService.MeetingView;
import com.grove.Service.MeetingService.MyMeetings;
import com.grove.Service.MeetingService.PendingTopic;
import com.grove.Service.MeetingService.TopicInput;
import com.grove.Service.MeetingService.TopicList;
import com.grove.Service.MeetingService.TopicView;
import com.grove.Service.ReviewNumbersService.ReviewNumbers;
import com.grove.Service.SessionService;

/** Employee meetings: your own, the people you meet with, and who is assigned to whom. */
@RestController
@RequestMapping("/api/meetings")
public class MeetingController {

	private final MeetingService meetings;
	private final MeetingGoalService goals;
	private final SessionService sessions;

	public MeetingController(MeetingService meetings, MeetingGoalService goals, SessionService sessions) {
		this.meetings = meetings;
		this.goals = goals;
		this.sessions = sessions;
	}

	@GetMapping("/mine")
	public MyMeetings mine(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.mine(sessions.requireUser(token));
	}

	@GetMapping("/to-do")
	public List<AssignmentView> todo(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.todo(sessions.requireUser(token));
	}

	@GetMapping("/employees/{employeeId}")
	public List<MeetingView> forEmployee(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.forEmployee(sessions.requireUser(token), employeeId);
	}

	/** Start a meeting with someone you meet with, so they see their numbers too. */
	@PostMapping("/employees/{employeeId}/open")
	public AssignmentView start(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.start(sessions.requireUser(token), employeeId);
	}

	/** The meetings skipped with someone, and why. */
	@GetMapping("/employees/{employeeId}/skips")
	public List<MeetingService.SkipView> skips(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.skipsFor(sessions.requireUser(token), employeeId);
	}

	/** Skip the next meeting with someone you meet with, giving a reason. */
	@PostMapping("/employees/{employeeId}/skips")
	public AssignmentView skip(@PathVariable Long employeeId, @RequestBody MeetingService.SkipInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.skip(sessions.requireUser(token), employeeId, body);
	}

	/** Close a started meeting without saving it. */
	@DeleteMapping("/employees/{employeeId}/open")
	public ResponseEntity<Void> close(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		meetings.close(sessions.requireUser(token), employeeId);
		return ResponseEntity.noContent().build();
	}

	/** The numbers from a meeting already held. */
	@GetMapping("/{id}/numbers")
	public MeetingNumbers savedNumbers(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.savedNumbers(sessions.requireUser(token), id);
	}

	/** Someone's goals and where they are against them: your own, or someone you meet with. */
	@GetMapping("/employees/{employeeId}/goals")
	public GoalList goals(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return goals.list(sessions.requireUser(token), employeeId);
	}

	@PostMapping("/employees/{employeeId}/goals")
	public ResponseEntity<GoalList> addGoal(@PathVariable Long employeeId, @RequestBody GoalInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return ResponseEntity.status(HttpStatus.CREATED).body(goals.add(sessions.requireUser(token), employeeId, body));
	}

	@PutMapping("/goals/{id}")
	public GoalList changeGoal(@PathVariable Long id, @RequestBody GoalInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return goals.change(sessions.requireUser(token), id, body);
	}

	@DeleteMapping("/goals/{id}")
	public GoalList stopGoal(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return goals.stop(sessions.requireUser(token), id);
	}

	/** How someone you meet with has done since their last meeting; your own once your meeting starts. */
	@GetMapping("/employees/{employeeId}/numbers")
	public ReviewNumbers numbers(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.numbers(sessions.requireUser(token), employeeId);
	}

	/** How long their men's and women's cuts take, next to the time Salon Ultimate books for them. */
	@GetMapping("/employees/{employeeId}/haircut-times")
	public HaircutTimes haircutTimes(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.haircutTimes(sessions.requireUser(token), employeeId);
	}

	/** What the owner wants brought up with this employee, for the manager who meets with them. */
	@GetMapping("/employees/{employeeId}/topics")
	public List<PendingTopic> topicsFor(@PathVariable Long employeeId,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.topicsFor(sessions.requireUser(token), employeeId);
	}

	/** Owners: the topics they want brought up in meetings. */
	@GetMapping("/topics")
	public TopicList topics(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.topics(sessions.requireUser(token));
	}

	@PostMapping("/topics")
	public ResponseEntity<TopicView> addTopic(@RequestBody TopicInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return ResponseEntity.status(HttpStatus.CREATED).body(meetings.addTopic(sessions.requireUser(token), body));
	}

	@DeleteMapping("/topics/{id}")
	public ResponseEntity<Void> deleteTopic(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		meetings.deleteTopic(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}

	@PostMapping
	public ResponseEntity<MeetingView> add(@RequestBody MeetingInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return ResponseEntity.status(HttpStatus.CREATED).body(meetings.add(sessions.requireUser(token), body));
	}

	@PutMapping("/{id}")
	public MeetingView edit(@PathVariable Long id, @RequestBody MeetingInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.edit(sessions.requireUser(token), id, body);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		meetings.delete(sessions.requireUser(token), id);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/record")
	public MeetingRecord record(@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		return meetings.record(sessions.requireUser(token));
	}

	@PostMapping("/assignments")
	public ResponseEntity<MeetingRecord> assign(@RequestBody AssignInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		User viewer = sessions.requireUser(token);
		meetings.assign(viewer, body);
		return ResponseEntity.status(HttpStatus.CREATED).body(meetings.record(viewer));
	}

	@PutMapping("/assignments/{id}")
	public MeetingRecord change(@PathVariable Long id, @RequestBody ChangeInput body,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		User viewer = sessions.requireUser(token);
		meetings.change(viewer, id, body);
		return meetings.record(viewer);
	}

	@DeleteMapping("/assignments/{id}")
	public MeetingRecord end(@PathVariable Long id,
			@CookieValue(name = SessionService.COOKIE_NAME, required = false) String token) {
		User viewer = sessions.requireUser(token);
		meetings.end(viewer, id);
		return meetings.record(viewer);
	}
}
