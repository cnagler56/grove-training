package com.grove.Service;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Dtos.EmployeeDetails;
import com.grove.Domain.Dtos.NewEmployee;
import com.grove.Domain.Dtos.PasswordChange;
import com.grove.Domain.Dtos.TeamMember;
import com.grove.Domain.Dtos.TeamMemberUpdate;
import com.grove.Domain.LoginDTO;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Repository.CallInRepository;
import com.grove.Repository.ConversationRepository;
import com.grove.Repository.EmployeeMeetingRepository;
import com.grove.Repository.MeetingAssignmentRepository;
import com.grove.Repository.ChallengeEntryRepository;
import com.grove.Repository.ChallengeRepository;
import com.grove.Repository.ContestEntryRepository;
import com.grove.Repository.ManagerOnDutyRepository;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.PushSubscriptionRepository;
import com.grove.Repository.ScheduleNoteRepository;
import com.grove.Repository.TeamPostLikeRepository;
import com.grove.Repository.TimeOffRequestRepository;
import com.grove.Repository.TodoAssignmentRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Repository.PayrollNoteRepository;
import com.grove.Repository.VacationPayRequestRepository;
import com.grove.Repository.VideoAssignmentRepository;
import com.grove.Repository.VideoCompletionRepository;

/**
 * Account creation, credential checks, and the manager's team controls.
 *
 * Sign-up is gated by a shared team code (TEAM_SIGNUP_CODE) so only staff can
 * make accounts; emails listed in ADMIN_EMAILS become owners on sign-up. Owners can also add
 * and permanently delete accounts directly.
 */
@Service
public class UserService {

	static final int MIN_PASSWORD_LENGTH = 8;

	private final UserRepository userRepo;
	private final VideoCompletionRepository completionRepo;
	private final UserSessionRepository sessionRepo;
	private final ShiftRepository shiftRepo;
	private final VideoAssignmentRepository assignmentRepo;
	private final TimeOffRequestRepository timeOffRepo;
	private final com.grove.Repository.TimeOffNoteRepository timeOffNoteRepo;
	private final com.grove.Repository.TimeOffMessageRepository timeOffMessageRepo;
	private final VacationPayRequestRepository vacationPayRepo;
	private final PayrollNoteRepository payrollNoteRepo;
	private final ScheduleNoteRepository scheduleNoteRepo;
	private final com.grove.Repository.TemplateShiftRepository templateShiftRepo;
	private final com.grove.Repository.TemplateNoteRepository templateNoteRepo;
	private final com.grove.Repository.TemplateModRepository templateModRepo;
	private final TeamPostLikeRepository teamLikeRepo;
	private final PushSubscriptionRepository pushRepo;
	private final TodoAssignmentRepository todoRepo;
	private final ContestEntryRepository contestEntryRepo;
	private final ChallengeRepository challengeRepo;
	private final ChallengeEntryRepository challengeEntryRepo;
	private final UserNotificationRepository notificationRepo;
	private final ManagerOnDutyRepository modRepo;
	private final CallInRepository callInRepo;
	private final ConversationRepository conversationRepo;
	private final MeetingAssignmentRepository meetingAssignmentRepo;
	private final com.grove.Repository.MeetingTopicRepository meetingTopicRepo;
	private final com.grove.Repository.MeetingTopicDoneRepository meetingTopicDoneRepo;
	private final com.grove.Repository.TeamGuessRepository teamGuessRepo;
	private final EmployeeMeetingRepository meetingRepo;
	private final com.grove.Repository.OpenMeetingRepository openMeetingRepo;
	private final com.grove.Repository.MeetingGoalRepository meetingGoalRepo;
	private final com.grove.Repository.MeetingSkipRepository meetingSkipRepo;
	private final com.grove.Repository.EmployeeInfoRepository employeeInfoRepo;
	private final com.grove.Repository.NewHireChecklistRepository checklistRepo;
	private final com.grove.Repository.ChecklistMarkRepository checklistMarkRepo;
	private final com.grove.Repository.TerminationRepository terminationRepo;
	private final com.grove.Repository.DisciplineEntryRepository disciplineRepo;
	private final PasswordEncoder passwordEncoder;
	private final String signupCode;
	private final Set<String> adminEmails;

	public UserService(UserRepository userRepo, VideoCompletionRepository completionRepo,
			UserSessionRepository sessionRepo, ShiftRepository shiftRepo, VideoAssignmentRepository assignmentRepo,
			TimeOffRequestRepository timeOffRepo, com.grove.Repository.TimeOffNoteRepository timeOffNoteRepo,
			com.grove.Repository.TimeOffMessageRepository timeOffMessageRepo, VacationPayRequestRepository vacationPayRepo,
			PayrollNoteRepository payrollNoteRepo,
			ScheduleNoteRepository scheduleNoteRepo, TeamPostLikeRepository teamLikeRepo,
			com.grove.Repository.TemplateShiftRepository templateShiftRepo, com.grove.Repository.TemplateNoteRepository templateNoteRepo,
			com.grove.Repository.TemplateModRepository templateModRepo,
			PushSubscriptionRepository pushRepo, TodoAssignmentRepository todoRepo, ContestEntryRepository contestEntryRepo,
			ChallengeRepository challengeRepo, ChallengeEntryRepository challengeEntryRepo,
			UserNotificationRepository notificationRepo, ManagerOnDutyRepository modRepo, CallInRepository callInRepo, ConversationRepository conversationRepo,
			MeetingAssignmentRepository meetingAssignmentRepo, EmployeeMeetingRepository meetingRepo,
			com.grove.Repository.MeetingTopicRepository meetingTopicRepo, com.grove.Repository.MeetingTopicDoneRepository meetingTopicDoneRepo, com.grove.Repository.TeamGuessRepository teamGuessRepo,
			com.grove.Repository.OpenMeetingRepository openMeetingRepo, com.grove.Repository.MeetingGoalRepository meetingGoalRepo,
			com.grove.Repository.MeetingSkipRepository meetingSkipRepo,
			com.grove.Repository.EmployeeInfoRepository employeeInfoRepo,
			com.grove.Repository.NewHireChecklistRepository checklistRepo, com.grove.Repository.ChecklistMarkRepository checklistMarkRepo,
			com.grove.Repository.TerminationRepository terminationRepo, com.grove.Repository.DisciplineEntryRepository disciplineRepo,
			PasswordEncoder passwordEncoder,
			@Value("${app.signup-code:}") String signupCode,
			@Value("${app.admin-emails:}") String adminEmails) {
		this.userRepo = userRepo;
		this.completionRepo = completionRepo;
		this.sessionRepo = sessionRepo;
		this.shiftRepo = shiftRepo;
		this.assignmentRepo = assignmentRepo;
		this.timeOffRepo = timeOffRepo;
		this.timeOffNoteRepo = timeOffNoteRepo;
		this.timeOffMessageRepo = timeOffMessageRepo;
		this.vacationPayRepo = vacationPayRepo;
		this.payrollNoteRepo = payrollNoteRepo;
		this.scheduleNoteRepo = scheduleNoteRepo;
		this.teamLikeRepo = teamLikeRepo;
		this.templateShiftRepo = templateShiftRepo;
		this.templateNoteRepo = templateNoteRepo;
		this.templateModRepo = templateModRepo;
		this.pushRepo = pushRepo;
		this.todoRepo = todoRepo;
		this.contestEntryRepo = contestEntryRepo;
		this.challengeRepo = challengeRepo;
		this.challengeEntryRepo = challengeEntryRepo;
		this.notificationRepo = notificationRepo;
		this.modRepo = modRepo;
		this.callInRepo = callInRepo;
		this.conversationRepo = conversationRepo;
		this.meetingAssignmentRepo = meetingAssignmentRepo;
		this.meetingTopicRepo = meetingTopicRepo;
		this.meetingTopicDoneRepo = meetingTopicDoneRepo;
		this.teamGuessRepo = teamGuessRepo;
		this.meetingRepo = meetingRepo;
		this.openMeetingRepo = openMeetingRepo;
		this.meetingGoalRepo = meetingGoalRepo;
		this.meetingSkipRepo = meetingSkipRepo;
		this.employeeInfoRepo = employeeInfoRepo;
		this.checklistRepo = checklistRepo;
		this.checklistMarkRepo = checklistMarkRepo;
		this.terminationRepo = terminationRepo;
		this.disciplineRepo = disciplineRepo;
		this.passwordEncoder = passwordEncoder;
		this.signupCode = signupCode.trim();
		this.adminEmails = Arrays.stream(adminEmails.split(","))
			.map(s -> s.trim().toLowerCase()).filter(s -> !s.isEmpty())
			.collect(Collectors.toSet());
	}

	public boolean isSignupOpen() {
		return !signupCode.isEmpty();
	}

	/** Create an account. 403 on a wrong team code, 409 if the email is already taken. */
	public User register(LoginDTO request) {
		if (!isSignupOpen()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sign-up is closed. Ask your manager for an account.");
		}
		if (request.getTeamCode() == null || !constantTimeEquals(request.getTeamCode().trim(), signupCode)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "That team code isn't right. Ask your manager for it.");
		}
		if (request.getEmail() == null || request.getEmail().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email is required");
		}
		validatePassword(request.getPassword());
		String email = request.getEmail().trim().toLowerCase();
		if (userRepo.existsByEmail(email)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with that email already exists");
		}

		User user = new User();
		user.setEmail(email);
		user.setFirstName(trimOrNull(request.getFirstName()));
		user.setLastName(trimOrNull(request.getLastName()));
		user.setPassword(passwordEncoder.encode(request.getPassword()));
		user.setRoles(adminEmails.contains(email) ? Role.OWNER : Role.STYLIST);
		user.setCreatedAt(LocalDateTime.now());
		return userRepo.save(user);
	}

	/** Verify credentials and return the User, or 401 on any mismatch or a deactivated account. */
	public User authenticate(LoginDTO request) {
		String email = request.getEmail() == null ? "" : request.getEmail().trim().toLowerCase();
		User user = userRepo.findByEmail(email)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
		if (request.getPassword() == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
		}
		if (!user.isActive()) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "This account has been disabled. Talk to your manager.");
		}
		return user;
	}

	// ---- Manager controls ----------------------------------------------------

	/** Active first, then by role (Role is declared highest-first), then first name. */
	public List<TeamMember> team() {
		return userRepo.findAll().stream()
			.sorted(Comparator.comparing(User::isActive).reversed()
				.thenComparing(u -> u.getRoles().ordinal())
				.thenComparing(u -> (u.getFirstName() == null ? "" : u.getFirstName()).toLowerCase()))
			.map(this::toTeamMember)
			.toList();
	}

	public TeamMember member(Long userId) {
		return toTeamMember(find(userId));
	}

	/** {@code userId}'s account, if {@code actor} may change it (themselves, or someone ranked below them). */
	public User manageable(User actor, Long userId) {
		User user = find(userId);
		if (!user.getUserId().equals(actor.getUserId())) requireCanManage(actor, user);
		return user;
	}

	/**
	 * Disable/re-enable someone or change their role. You can only change people
	 * ranked below you and only give roles below your own; an owner can do
	 * anything except lock themselves out or remove the last owner.
	 */
	public TeamMember update(User actor, Long userId, TeamMemberUpdate change) {
		User user = find(userId);
		boolean self = user.getUserId().equals(actor.getUserId());
		if (!self) requireCanManage(actor, user);
		if (change.active() != null && change.active() != user.isActive()) {
			if (self) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can't disable your own account");
			}
			if (!change.active() && user.getRoles() == Role.OWNER) requireAnotherOwner(user);
			user.setActive(change.active());
			user.setDisabledAt(change.active() ? null : LocalDateTime.now());
		}
		if (change.inactive() != null && change.inactive() != (user.getInactiveSince() != null)) {
			user.setInactiveSince(change.inactive() ? LocalDate.now() : null);
		}
		if (change.role() != null && change.role() != user.getRoles()) {
			if (self) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can't change your own role");
			}
			requireCanAssign(actor, change.role());
			if (user.getRoles() == Role.OWNER) requireAnotherOwner(user);
			user.setRoles(change.role());
		}
		return toTeamMember(userRepo.save(user));
	}

	/** Update the details kept on file. Changing the email changes their sign-in. */
	public TeamMember updateDetails(User actor, Long userId, EmployeeDetails d) {
		User user = find(userId);
		if (!user.getUserId().equals(actor.getUserId())) requireCanManage(actor, user);
		String email = checkEmail(d.email(), user.getEmail());
		checkBirthday(d.birthday());
		user.setFirstName(trimOrNull(d.firstName()));
		user.setLastName(trimOrNull(d.lastName()));
		user.setEmail(email);
		user.setPhone(checkPhone(d.phone()));
		user.setHireDate(d.hireDate());
		user.setBirthday(d.birthday());
		return toTeamMember(userRepo.save(user));
	}

	/** Owner adds someone directly, with a temporary password to hand them. */
	public TeamMember create(NewEmployee n) {
		if (n.firstName() == null || n.firstName().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "First name is required");
		}
		if (n.role() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a role");
		String email = checkEmail(n.email(), null);
		checkBirthday(n.birthday());
		validatePassword(n.password());

		User user = new User();
		user.setFirstName(n.firstName().trim());
		user.setLastName(trimOrNull(n.lastName()));
		user.setEmail(email);
		user.setPhone(checkPhone(n.phone()));
		user.setHireDate(n.hireDate());
		user.setBirthday(n.birthday());
		user.setRoles(n.role());
		user.setPassword(passwordEncoder.encode(n.password()));
		user.setCreatedAt(LocalDateTime.now());
		return toTeamMember(userRepo.save(user));
	}

	/**
	 * Owner permanently deletes an account: the user, their sessions, and their
	 * watch history, and shifts. (Disabling is the gentler option and keeps history.)
	 */
	@Transactional
	public void delete(User actor, Long userId) {
		User user = find(userId);
		if (user.getUserId().equals(actor.getUserId())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can't delete your own account");
		}
		if (user.getRoles() == Role.OWNER && user.isActive()) requireAnotherOwner(user);
		sessionRepo.deleteByUserId(user.getUserId());
		completionRepo.deleteByUserId(user.getUserId());
		shiftRepo.deleteByUserId(user.getUserId());
		modRepo.deleteByUserId(user.getUserId());
		callInRepo.deleteByUserId(user.getUserId());
		// Conversations about them go. Ones they wrote stay, shown as by a former employee.
		conversationRepo.deleteByEmployeeId(user.getUserId());
		assignmentRepo.deleteByUserId(user.getUserId());
		timeOffNoteRepo.deleteOnRequestsOf(user.getUserId());
		timeOffMessageRepo.deleteOnRequestsOf(user.getUserId());
		timeOffRepo.deleteByUserId(user.getUserId());
		vacationPayRepo.deleteByUserId(user.getUserId());
		payrollNoteRepo.deleteByUserId(user.getUserId());
		scheduleNoteRepo.deleteByUserId(user.getUserId());
		templateShiftRepo.deleteByUserId(user.getUserId());
		templateNoteRepo.deleteByUserId(user.getUserId());
		templateModRepo.deleteByUserId(user.getUserId());
		// Their posts and comments stay on the board, shown as a former employee.
		teamLikeRepo.deleteByUserId(user.getUserId());
		pushRepo.deleteByUserId(user.getUserId());
		// To-dos they assigned stay on people's lists, shown as from a former employee.
		todoRepo.deleteByAssigneeId(user.getUserId());
		// Their contest entries go; contests they made stay.
		contestEntryRepo.deleteByUserId(user.getUserId());
		// Challenges they made go, and they drop out of other people's.
		challengeEntryRepo.deleteForCreator(user.getUserId());
		challengeRepo.deleteByCreatedBy(user.getUserId());
		challengeEntryRepo.deleteByUserId(user.getUserId());
		notificationRepo.deleteByUserId(user.getUserId());
		// Their own meetings go. Ones they held with other people stay, shown as held by a former employee.
		meetingRepo.deleteByEmployeeId(user.getUserId());
		meetingAssignmentRepo.deleteByEmployeeId(user.getUserId());
		meetingTopicRepo.deleteByEmployeeId(user.getUserId());
		meetingTopicDoneRepo.deleteByEmployeeId(user.getUserId());
		teamGuessRepo.deleteByPerson(user.getUserId());
		openMeetingRepo.deleteByEmployeeId(user.getUserId());
		meetingGoalRepo.deleteByEmployeeId(user.getUserId());
		meetingSkipRepo.deleteByEmployeeId(user.getUserId());
		employeeInfoRepo.deleteByUserId(user.getUserId());
		// Their own checklist goes. Boxes they checked for others stay, shown as by a former employee.
		checklistRepo.deleteByUserId(user.getUserId());
		checklistMarkRepo.deleteByUserId(user.getUserId());
		terminationRepo.deleteByUserId(user.getUserId());
		disciplineRepo.deleteByUserId(user.getUserId());
		userRepo.delete(user);
	}

	/** Set a temporary password for someone who forgot theirs. */
	public void resetPassword(User actor, Long userId, String newPassword) {
		validatePassword(newPassword);
		User user = find(userId);
		if (!user.getUserId().equals(actor.getUserId())) requireCanManage(actor, user);
		user.setPassword(passwordEncoder.encode(newPassword));
		userRepo.save(user);
	}

	/**
	 * Staff change their own password. Signs them out everywhere but this session,
	 * so an old password left signed in on a shared or lost phone stops working.
	 */
	@Transactional
	public void changeOwnPassword(User user, String sessionToken, PasswordChange change) {
		if (!user.getRoles().isStaff()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only staff can change a password here");
		}
		if (change.currentPassword() == null || !passwordEncoder.matches(change.currentPassword(), user.getPassword())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "That isn't your current password");
		}
		validatePassword(change.newPassword());
		if (passwordEncoder.matches(change.newPassword(), user.getPassword())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Your new password has to be different from your current one");
		}
		user.setPassword(passwordEncoder.encode(change.newPassword()));
		userRepo.save(user);
		sessionRepo.deleteOtherSessions(user.getUserId(), sessionToken);
	}

	/** Lower-cased, valid, and not used by another account (currentEmail = this account's own). */
	String checkEmail(String raw, String currentEmail) {
		String email = raw == null ? "" : raw.trim().toLowerCase();
		if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email address");
		}
		if (!email.equals(currentEmail) && userRepo.existsByEmail(email)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Another account already uses that email");
		}
		return email;
	}

	private static void checkBirthday(LocalDate birthday) {
		if (birthday != null && birthday.isAfter(LocalDate.now())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Birthday can't be in the future");
		}
	}

	private static String checkPhone(String raw) {
		String phone = trimOrNull(raw);
		if (phone != null && phone.length() > 30) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phone number is too long");
		}
		return phone;
	}

	private static void requireCanManage(User actor, User target) {
		if (actor.getRoles() == Role.OWNER || actor.getRoles().outranks(target.getRoles())) return;
		throw new ResponseStatusException(HttpStatus.FORBIDDEN,
			"Only someone ranked above a " + target.getRoles().label().toLowerCase() + " can change their account");
	}

	private static void requireCanAssign(User actor, Role role) {
		if (actor.getRoles() == Role.OWNER || actor.getRoles().outranks(role)) return;
		throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only give roles below your own");
	}

	/** Never leave the salon without an active owner. */
	private void requireAnotherOwner(User leaving) {
		boolean another = userRepo.findAll().stream().anyMatch(u -> u.getRoles() == Role.OWNER && u.isActive()
			&& !u.getUserId().equals(leaving.getUserId()));
		if (!another) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "There has to be at least one owner");
		}
	}

	private User find(Long userId) {
		return userRepo.findById(userId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such employee"));
	}

	private TeamMember toTeamMember(User u) {
		return new TeamMember(u.getUserId(), u.getFirstName(), u.getLastName(), u.getEmail(),
			u.getPhone(), u.getHireDate(), u.getBirthday(), u.getRoles(), u.isActive(), u.getDisabledAt(),
			u.getInactiveSince(), u.getSalonUltimateName(), completionRepo.countByUserId(u.getUserId()), u.getCreatedAt());
	}

	private static void validatePassword(String password) {
		if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
				"Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
		}
	}

	private static String trimOrNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	private static boolean constantTimeEquals(String a, String b) {
		return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
	}
}
