package com.grove.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grove.Domain.Dtos.NewEmployee;
import com.grove.Domain.Dtos.TeamMember;
import com.grove.Domain.EmployeeInfo;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.Permission;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Repository.EmployeeInfoRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.EmployeeInfoFields.Field;
import com.grove.Service.EmployeeInfoFields.Kind;

/**
 * New-hire onboarding and the information kept on each employee. Employees fill out their
 * own; owners can fill in or change anyone's. Who else can look at each part is set on
 * Settings, and apart from owners, only for people ranked below them.
 *
 * New hires give ADP their Social Security number, W-4, and direct deposit on ADP's own site.
 * When someone is added, owners are told to send the invite from ADP, which emails them a link. ADP can't tell us when they finish, so they say so themselves.
 */
@Service
public class EmployeeInfoService {

	static final int INVITE_DAYS = 14;
	private static final int MAX_TEXT = 200;
	private static final int MAX_LONG = 1000;
	private static final TypeReference<LinkedHashMap<String, String>> MAP = new TypeReference<>() {};

	public enum Section { PERSONAL, EMERGENCY, FAVORITES, HIRING }

	public enum Status { NOT_ASKED, NOT_STARTED, IN_PROGRESS, COMPLETE }

	public record Signature(String name, LocalDateTime signedAt, Map<String, String> terms) {}

	/** One person's information. Parts the viewer may not see are null. */
	public record Info(Long userId, String name, String email, Role role, boolean active, Status status,
		Map<String, String> personal, Map<String, String> emergency,
		Map<String, String> favorites, Map<String, String> hiring,
		boolean personalDone, boolean emergencyDone, boolean favoritesDone,
		/** Has ADP setup to do, when an owner sent the invite, and when they said they got it. */
		boolean adpStep, LocalDateTime adpSentAt, LocalDateTime adpGotAt, LocalDateTime adpDoneAt, boolean adpDoneBySelf,
		/** Only for the employee themselves and owners. */
		String adpLink,
		boolean termsWaiting, boolean termsChanged, String termsVersion, Map<String, String> terms, Signature signature,
		boolean invitePending, LocalDateTime inviteExpiresAt, boolean canEdit) {}

	public record PersonRow(Long userId, String name, Role role, Status status, boolean invitePending, boolean termsWaiting,
		/** Ready for an owner to send their ADP invite. */
		boolean adpInviteNeeded, boolean adpWaiting,
		/** Added by a manager, so an owner still has to fill in and send their hiring terms. */
		boolean termsNeeded) {}

	public record People(List<PersonRow> people, boolean canEdit) {}

	public record SaveInput(Map<String, String> values, boolean done) {}

	public record NewHire(NewEmployee employee, Map<String, String> hiring) {}

	/** {@code path} is only ever shown this once; the database keeps a hash. */
	public record Invite(String path, LocalDateTime expiresAt, boolean emailed, boolean canEmail) {}

	public record Hired(TeamMember member, Invite invite) {}

	public record Invited(String firstName, String email) {}

	private final EmployeeInfoRepository infos;
	private final UserRepository users;
	private final UserSessionRepository sessions;
	private final UserService userService;
	private final PermissionService perms;
	private final ChecklistService checklists;
	private final PushService push;
	private final Mailer mailer;
	private final PasswordEncoder passwords;
	private final ZoneId zone;
	private final ObjectMapper json = new ObjectMapper();
	private final SecureRandom random = new SecureRandom();

	public EmployeeInfoService(EmployeeInfoRepository infos, UserRepository users,
			UserSessionRepository sessions, UserService userService, PermissionService perms,
			ChecklistService checklists, PushService push, Mailer mailer,
			PasswordEncoder passwords, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.infos = infos;
		this.users = users;
		this.sessions = sessions;
		this.userService = userService;
		this.perms = perms;
		this.checklists = checklists;
		this.push = push;
		this.mailer = mailer;
		this.passwords = passwords;
		this.zone = ZoneId.of(zone);
	}

	// ---- New hires -------------------------------------------------------------

	/**
	 * Adds a new hire: their account and a private link to set a password. Owners fill in the hiring
	 * terms too. Managers don't set pay, so when they add someone, owners are asked for the terms.
	 */
	@Transactional
	public Hired hire(User actor, NewHire input) {
		if (input == null || input.employee() == null) throw bad("Enter their details");
		NewEmployee n = input.employee();
		boolean owner = actor.getRoles() == Role.OWNER;
		if (!owner) {
			if (n.role() != null && (!n.role().isStaff() || !actor.getRoles().outranks(n.role()))) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only add people in roles below your own");
			}
			if (n.hireDate() == null) throw bad("Enter their start date");
		}
		Map<String, String> hiring = new LinkedHashMap<>(!owner || input.hiring() == null ? Map.of() : input.hiring());
		if (n.hireDate() != null) hiring.put("startDate", n.hireDate().toString());
		// Nobody knows this password; the link is the only way in until they pick their own.
		TeamMember m = userService.create(new NewEmployee(n.firstName(), n.lastName(), n.email(), n.phone(), n.hireDate(),
			n.birthday(), n.role(), token()));
		User user = users.findById(m.userId()).orElseThrow();
		EmployeeInfo info = new EmployeeInfo(user.getUserId());
		info.setInvitedAt(now());
		if (owner) {
			saveValues(user, info, Section.HIRING, hiring);
			requireAll(user, info, Section.HIRING);
			info.setTermsSentAt(now());
		}
		Invite invite = newInvite(info);
		infos.save(info);
		if (user.getRoles() == Role.STYLIST) checklists.start(user.getUserId());
		tellOwners(user, "Send an ADP invite", owner ? name(user) + " was added. Invite them from ADP so it emails them a link."
			: name(actor) + " added " + name(user) + ". Invite them from ADP so it emails them a link, and fill in their pay and hiring terms.");
		return new Hired(userService.member(user.getUserId()), invite);
	}

	/** A fresh link, for when the first was lost or ran out. The old one stops working. */
	@Transactional
	public Invite reinvite(User actor, Long userId, boolean email) {
		User user = person(userId);
		if (!canSee(actor, user)) throw forbidden();
		EmployeeInfo info = info(userId);
		if (info.getInvitedAt() == null || info.getInviteAcceptedAt() != null) {
			throw bad("They already have a password. Use Reset password on their Employee info profile instead.");
		}
		if (!user.isActive()) throw bad("Their account is disabled");
		if (email && !mailer.isOn()) throw bad("Email isn't set up on the server");
		Invite invite = newInvite(info);
		infos.save(info);
		if (!email) return invite;
		mailer.send(List.of(user.getEmail()), "Welcome to Grove Salons", String.join("\n",
			"Hi " + first(user) + ",", "",
			"Welcome to the team! Use this private link to set your password and fill out your new hire information:",
			mailer.link(invite.path()), "",
			"The link works once, for " + INVITE_DAYS + " days. Please don't share it."));
		return new Invite(invite.path(), invite.expiresAt(), true, true);
	}

	public Invited checkInvite(String token) {
		User user = person(byToken(token).getUserId());
		return new Invited(user.getFirstName(), user.getEmail());
	}

	/** They picked a password: the link stops working. Returns the user to sign in. */
	@Transactional
	public User acceptInvite(String token, String password) {
		EmployeeInfo info = byToken(token);
		User user = person(info.getUserId());
		if (password == null || password.length() < UserService.MIN_PASSWORD_LENGTH) {
			throw bad("Password must be at least " + UserService.MIN_PASSWORD_LENGTH + " characters");
		}
		user.setPassword(passwords.encode(password));
		users.save(user);
		sessions.deleteOtherSessions(user.getUserId(), "");
		info.setInviteHash(null);
		info.setInviteAcceptedAt(now());
		infos.save(info);
		return user;
	}

	private Invite newInvite(EmployeeInfo info) {
		String token = token();
		info.setInviteHash(sha256(token));
		info.setInviteExpiresAt(now().plusDays(INVITE_DAYS));
		// After the #, so the browser never sends it in a web address that could be logged.
		return new Invite("/welcome#" + token, info.getInviteExpiresAt(), false, mailer.isOn());
	}

	private EmployeeInfo byToken(String token) {
		EmployeeInfo info = token == null || token.isBlank() ? null : infos.findByInviteHash(sha256(token.trim())).orElse(null);
		if (info == null || info.getInviteExpiresAt() == null || info.getInviteExpiresAt().isBefore(now())
				|| !users.findById(info.getUserId()).map(User::isActive).orElse(false)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND,
				"This link has already been used or has run out. If you've set a password, sign in. Otherwise ask for a new link.");
		}
		return info;
	}

	// ---- Your own information ----------------------------------------------------

	@Transactional(readOnly = true)
	public Info mine(User me) {
		requireStaff(me);
		return view(me, info(me.getUserId()), true, true, true, true, false);
	}

	@Transactional
	public Info saveMine(User me, Section section, SaveInput input) {
		requireStaff(me);
		if (section == Section.HIRING) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only an owner can change hiring terms");
		User user = person(me.getUserId());
		EmployeeInfo info = info(user.getUserId());
		boolean wasComplete = status(user, info) == Status.COMPLETE;
		String emailBefore = user.getEmail();
		String before = section == Section.PERSONAL ? personalSnapshot(user, info) : null;
		saveValues(user, info, section, input == null ? null : input.values());
		boolean finished = done(info, section) != null;
		if (input != null && input.done() || finished) {
			// Something already finished can't be saved half empty.
			requireAll(user, info, section);
			if (!finished) setDone(info, section, now());
		}
		users.save(user);
		infos.save(info);
		if (info.getAdpSentAt() != null && adpWaiting(info) && !emailBefore.equals(user.getEmail())) {
			tellOwners(user, "New email address", name(user) + " changed their email after you sent their ADP invite. ADP may need the new one.");
		}
		if (!wasComplete) tellOwnersIfComplete(user, info);
		else if (before != null && !before.equals(personalSnapshot(user, info))) {
			tellOwners(user, "Personal information changed", name(user) + " changed their personal information. ADP may need the change too.");
		}
		return mine(user);
	}

	/** Sign the hiring terms exactly as shown: {@code version} must match what's there now. */
	@Transactional
	public Info sign(User me, String signature, String version) {
		requireStaff(me);
		User user = person(me.getUserId());
		EmployeeInfo info = info(user.getUserId());
		if (!termsWaiting(info)) throw bad("There's nothing waiting for you to sign");
		String name = signature == null ? "" : signature.trim();
		if (name.length() < 3 || name.length() > MAX_TEXT) throw bad("Type your full name to sign");
		Map<String, String> terms = terms(user, info);
		if (!version(terms).equals(version)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "The terms changed since you opened this page. Reload and read them again.");
		}
		info.setSignedName(name);
		info.setSignedAt(now());
		info.setSignedTerms(write(terms));
		infos.save(info);
		tellOwnersIfComplete(user, info);
		return mine(user);
	}

	/** They found ADP's email, or opened their link here. Owners are told once. */
	@Transactional
	public Info adpGot(User me) {
		requireStaff(me);
		User user = person(me.getUserId());
		EmployeeInfo info = info(user.getUserId());
		if (info.getAdpSentAt() == null) throw bad("Your ADP invite hasn't been sent yet");
		if (info.getAdpGotAt() == null) {
			info.setAdpGotAt(now());
			infos.save(info);
			if (info.getAdpLink() != null) tellOwners(user, "ADP link opened", name(user) + " opened their ADP link.");
			else tellOwners(user, "ADP email received", name(user) + " got the email from ADP.");
		}
		return mine(user);
	}

	/** ADP can't tell us, so the new hire does. */
	@Transactional
	public Info adpDone(User me, boolean done) {
		requireStaff(me);
		User user = person(me.getUserId());
		EmployeeInfo info = info(user.getUserId());
		boolean wasComplete = status(user, info) == Status.COMPLETE;
		markAdp(info, user, done);
		if (!wasComplete) tellOwnersIfComplete(user, info);
		return mine(user);
	}

	// ---- Other people's ------------------------------------------------------------

	/** The Employee info page: everyone this person may see something about. */
	@Transactional(readOnly = true)
	public People people(User viewer) {
		if (!canOpen(viewer)) throw forbidden();
		Map<Long, EmployeeInfo> byId = infos.findAll().stream().collect(Collectors.toMap(EmployeeInfo::getUserId, Function.identity()));
		boolean owner = viewer.getRoles() == Role.OWNER;
		List<PersonRow> rows = users.findAll().stream()
			.filter(u -> u.isActive() && u.getRoles().isStaff() && canSee(viewer, u))
			.sorted(Comparator.comparing(u -> name(u).toLowerCase()))
			.map(u -> {
				EmployeeInfo i = byId.getOrDefault(u.getUserId(), new EmployeeInfo(u.getUserId()));
				return new PersonRow(u.getUserId(), name(u), u.getRoles(), status(u, i), invitePending(i), termsWaiting(i),
					adpInviteNeeded(i), adpWaiting(i), termsNeeded(i));
			}).toList();
		return new People(rows, owner);
	}

	@Transactional(readOnly = true)
	public Info get(User viewer, Long userId) {
		User user = person(userId);
		if (!canOpen(viewer) || !canSee(viewer, user)) throw forbidden();
		return view(user, info(userId), perms.has(viewer, Permission.VIEW_PERSONAL_INFO),
			perms.has(viewer, Permission.VIEW_FAVORITES), perms.has(viewer, Permission.VIEW_HIRING_TERMS), false,
			viewer.getRoles() == Role.OWNER);
	}

	/**
	 * Owner fills in or changes a section. Nothing is required, so a half-filled paper form can be
	 * typed in; the section counts as finished once everything needed is there.
	 */
	@Transactional
	public Info save(User owner, Long userId, Section section, SaveInput input) {
		User user = person(userId);
		EmployeeInfo info = info(userId);
		saveValues(user, info, section, input == null ? null : input.values());
		if (section != Section.HIRING) {
			boolean full = missing(user, info, section).isEmpty();
			if (!full) setDone(info, section, null);
			else if (done(info, section) == null) setDone(info, section, now());
		}
		users.save(user);
		infos.save(info);
		return get(owner, userId);
	}

	/** Ask an existing employee to fill theirs out. */
	@Transactional
	public Info ask(User owner, Long userId) {
		User user = person(userId);
		if (!user.isActive() || !user.getRoles().isStaff()) throw bad("Only current employees can be asked");
		EmployeeInfo info = info(userId);
		if (status(user, info) == Status.COMPLETE) throw bad(name(user) + " has already filled everything out");
		request(user, info);
		return get(owner, userId);
	}

	/** Ask everyone who hasn't been asked and isn't finished. Returns how many. */
	@Transactional
	public int askEveryone() {
		int asked = 0;
		for (User u : users.findAll()) {
			if (!u.isActive() || !u.getRoles().isScheduled()) continue;
			EmployeeInfo info = info(u.getUserId());
			if (asked(info) || status(u, info) == Status.COMPLETE) continue;
			request(u, info);
			asked++;
		}
		return asked;
	}

	private void request(User user, EmployeeInfo info) {
		info.setRequestedAt(now());
		infos.save(info);
		push.notify(NotificationKind.EMPLOYEE_INFO, List.of(user.getUserId()), "Please fill out your information",
			"Your contact information, emergency contact, and favorite things.", "/onboarding");
	}

	/** Send the hiring terms to be signed: the first time, or again after they change. */
	@Transactional
	public Info sendTerms(User owner, Long userId) {
		User user = person(userId);
		if (!user.isActive()) throw bad("Their account is disabled");
		EmployeeInfo info = info(userId);
		requireAll(user, info, Section.HIRING);
		if (info.getSignedAt() != null && !termsWaiting(info) && !termsChanged(user, info)) throw bad("They already signed these terms");
		info.setTermsSentAt(now());
		infos.save(info);
		push.notify(NotificationKind.EMPLOYEE_INFO, List.of(userId), "Hiring terms to sign",
			"Please read and sign your hiring terms.", "/onboarding");
		return get(owner, userId);
	}

	// ---- ADP -----------------------------------------------------------------------

	/** An owner checked ADP themselves, or needs the new hire to go back and finish. */
	@Transactional
	public Info adpDone(User owner, Long userId, boolean done) {
		person(userId);
		markAdp(info(userId), owner, done);
		return get(owner, userId);
	}

	/** The invite went out from ADP: tell them to watch for its email. */
	@Transactional
	public Info adpSent(User owner, Long userId, boolean sent) {
		User user = person(userId);
		EmployeeInfo info = info(userId);
		if (!adpStep(info)) throw bad("They don't have payroll setup to do");
		boolean before = info.getAdpSentAt() != null;
		if (sent != before) {
			info.setAdpSentAt(sent ? now() : null);
			info.setAdpGotAt(null);
			if (!sent) info.setAdpLink(null);
			infos.save(info);
		}
		if (sent && !before && adpWaiting(info)) {
			push.notify(NotificationKind.EMPLOYEE_INFO, List.of(user.getUserId()), "Look for an email from ADP",
				"Follow the link in it to set up your payroll, then mark it finished here.", "/onboarding");
		}
		return get(owner, userId);
	}

	/** Their link from ADP, which gives them a button here. Blank takes it away and starts the ADP step over. */
	@Transactional
	public Info adpLink(User owner, Long userId, String link) {
		User user = person(userId);
		EmployeeInfo info = info(userId);
		if (!adpStep(info)) throw bad("They don't have payroll setup to do");
		String next = link == null || link.isBlank() ? null : checkedLink(link.trim());
		if (Objects.equals(next, info.getAdpLink())) return get(owner, userId);
		info.setAdpLink(next);
		info.setAdpGotAt(null);
		if (next == null) info.setAdpSentAt(null);
		else if (info.getAdpSentAt() == null) info.setAdpSentAt(now());
		infos.save(info);
		if (next != null && adpWaiting(info)) {
			push.notify(NotificationKind.EMPLOYEE_INFO, List.of(user.getUserId()), "Set up your payroll with ADP",
				"Your ADP link is ready. Open it from Payroll setup, then mark it finished here.", "/onboarding");
		}
		return get(owner, userId);
	}

	/** Employees press this link, so only a plain https web address will do. */
	private static String checkedLink(String link) {
		try {
			URI uri = new URI(link);
			if (link.length() <= 2000 && "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) return link;
		} catch (URISyntaxException e) { /* Same message below. */ }
		throw bad("That doesn't look like a full link. Copy the whole thing from ADP, starting with https://");
	}

	private void markAdp(EmployeeInfo info, User by, boolean done) {
		if (!adpStep(info)) throw bad("They don't have payroll setup to do");
		info.setAdpDoneAt(done ? now() : null);
		info.setAdpDoneBy(done ? by.getUserId() : null);
		infos.save(info);
	}

	/** New hires only. People already on payroll have nothing to do there. */
	private static boolean adpStep(EmployeeInfo i) { return i.getInvitedAt() != null; }

	private static boolean adpInviteNeeded(EmployeeInfo i) {
		return adpWaiting(i) && i.getAdpSentAt() == null;
	}

	private static boolean adpWaiting(EmployeeInfo i) { return i.getAdpDoneAt() == null && adpStep(i); }

	// ---- Reading -----------------------------------------------------------------

	private Info view(User u, EmployeeInfo i, boolean seesPersonal, boolean seesFavorites, boolean seesHiring,
			boolean self, boolean canEdit) {
		boolean showTerms = seesHiring && (!self || i.getTermsSentAt() != null);
		Map<String, String> terms = showTerms ? terms(u, i) : null;
		Map<String, String> hiring = seesHiring && !self ? values(u, i, Section.HIRING) : null;
		return new Info(u.getUserId(), name(u), u.getEmail(), u.getRoles(), u.isActive(), status(u, i),
			seesPersonal ? values(u, i, Section.PERSONAL) : null,
			seesPersonal ? values(u, i, Section.EMERGENCY) : null, seesFavorites ? values(u, i, Section.FAVORITES) : null, hiring,
			i.getPersonalDoneAt() != null, i.getEmergencyDoneAt() != null, i.getFavoritesDoneAt() != null,
			adpStep(i), i.getAdpSentAt(), i.getAdpGotAt(), i.getAdpDoneAt(),
			u.getUserId().equals(i.getAdpDoneBy()), self || canEdit ? i.getAdpLink() : null,
			termsWaiting(i), showTerms && termsChanged(u, i), terms == null ? null : version(terms), terms,
			seesHiring && i.getSignedAt() != null ? new Signature(i.getSignedName(), i.getSignedAt(), read(i.getSignedTerms())) : null,
			invitePending(i), invitePending(i) ? i.getInviteExpiresAt() : null, canEdit);
	}

	private Status status(User u, EmployeeInfo i) {
		boolean all = i.getPersonalDoneAt() != null && i.getEmergencyDoneAt() != null && i.getFavoritesDoneAt() != null;
		if (all && !termsWaiting(i) && !adpWaiting(i)) return Status.COMPLETE;
		boolean any = i.getPersonal() != null || i.getEmergency() != null || i.getFavorites() != null || i.getAdpDoneAt() != null;
		if (any) return Status.IN_PROGRESS;
		return asked(i) ? Status.NOT_STARTED : Status.NOT_ASKED;
	}

	private static boolean asked(EmployeeInfo i) { return i.getInvitedAt() != null || i.getRequestedAt() != null; }

	private static boolean invitePending(EmployeeInfo i) { return i.getInvitedAt() != null && i.getInviteAcceptedAt() == null; }

	static boolean termsNeeded(EmployeeInfo i) { return i.getInvitedAt() != null && i.getTermsSentAt() == null; }

	static boolean termsWaiting(EmployeeInfo i) {
		return i.getTermsSentAt() != null && (i.getSignedAt() == null || i.getSignedAt().isBefore(i.getTermsSentAt()));
	}

	private boolean termsChanged(User u, EmployeeInfo i) {
		return i.getSignedAt() != null && !version(terms(u, i)).equals(version(read(i.getSignedTerms())));
	}

	/** What the employee reads and signs: their hiring fields minus the private ones, plus what's the same for everyone. */
	private Map<String, String> terms(User u, EmployeeInfo i) {
		Map<String, String> t = values(u, i, Section.HIRING);
		EmployeeInfoFields.HIRING_PRIVATE.forEach(t::remove);
		t.put("payday", "Every other Friday, for a 14-day pay period");
		t.put("overtime", "Paid after 40 hours in a week");
		return t;
	}

	private Map<String, String> values(User u, EmployeeInfo i, Section s) {
		Map<String, String> stored = read(stored(i, s));
		Map<String, String> out = new LinkedHashMap<>();
		for (Field f : fields(s)) {
			String v = f.onUser() ? fromUser(u, f.name()) : stored.get(f.name());
			if (v != null) out.put(f.name(), v);
		}
		return out;
	}

	private String personalSnapshot(User u, EmployeeInfo i) {
		return write(values(u, i, Section.PERSONAL));
	}

	// ---- Saving ------------------------------------------------------------------

	/** Checks and stores the values sent. Fields left out of {@code input} keep what they had. */
	private void saveValues(User u, EmployeeInfo i, Section s, Map<String, String> input) {
		Map<String, String> in = input == null ? Map.of() : input;
		Map<String, String> stored = read(stored(i, s));
		for (Field f : fields(s)) {
			if (!in.containsKey(f.name())) continue;
			String v = clean(f, in.get(f.name()));
			if (f.name().equals("email")) u.setEmail(userService.checkEmail(v, u.getEmail())); // what they sign in with
			else if (f.onUser()) toUser(u, f, v);
			else if (v == null) stored.remove(f.name());
			else stored.put(f.name(), v);
		}
		if (s == Section.FAVORITES && !"Yes".equals(stored.get("allergies"))) stored.remove("allergyList");
		String text = write(stored);
		switch (s) {
			case PERSONAL -> i.setPersonal(text);
			case EMERGENCY -> i.setEmergency(text);
			case FAVORITES -> i.setFavorites(text);
			case HIRING -> i.setHiring(text);
		}
	}

	private String clean(Field f, String raw) {
		if (raw == null || raw.isBlank()) return null;
		String v = raw.trim();
		int max = f.kind() == Kind.LONG ? MAX_LONG : MAX_TEXT;
		if (v.length() > max) throw bad(f.label() + " is limited to " + max + " characters");
		switch (f.kind()) {
			case YES_NO -> { if (!v.equals("Yes") && !v.equals("No")) throw bad("Pick yes or no"); }
			case DATE -> {
				LocalDate d;
				try { d = LocalDate.parse(v); } catch (DateTimeParseException e) { throw bad("Check the date for " + f.label().toLowerCase()); }
				if (f.name().equals("birthday") && d.isAfter(LocalDate.now(zone))) throw bad("Birthday can't be in the future");
			}
			case PHONE -> { if (v.length() > 30 || v.replaceAll("\\D", "").length() < 7) throw bad("Check the phone number for " + f.label().toLowerCase()); }
			case MONEY -> {
				if (!v.matches("\\$?\\d{1,3}(\\.\\d{1,2})?")) throw bad("Enter the pay rate as dollars an hour, like 16.50");
				BigDecimal amount = new BigDecimal(v.replace("$", ""));
				if (amount.signum() <= 0) throw bad("Enter the pay rate as dollars an hour, like 16.50");
				v = amount.setScale(2).toPlainString();
			}
			default -> { }
		}
		return v;
	}

	private List<String> missing(User u, EmployeeInfo i, Section s) {
		Map<String, String> have = values(u, i, s);
		return fields(s).stream().filter(f -> f.required() && !have.containsKey(f.name())).map(Field::label).toList();
	}

	private void requireAll(User u, EmployeeInfo i, Section s) {
		List<String> missing = missing(u, i, s);
		if (!missing.isEmpty()) throw bad("Still needed: " + String.join(", ", missing));
	}

	private void tellOwnersIfComplete(User user, EmployeeInfo info) {
		if (status(user, info) == Status.COMPLETE) {
			tellOwners(user, "Employee information finished", name(user) + " filled out everything.");
		}
	}

	private void tellOwners(User about, String title, String body) {
		push.notify(NotificationKind.EMPLOYEE_INFO, users.findAll().stream()
			.filter(u -> u.getRoles() == Role.OWNER && !u.getUserId().equals(about.getUserId())).map(User::getUserId).toList(),
			title, body, "/employee-info/" + about.getUserId());
	}

	// ---- Small helpers ---------------------------------------------------------------

	private static List<Field> fields(Section s) {
		return switch (s) {
			case PERSONAL -> EmployeeInfoFields.PERSONAL;
			case EMERGENCY -> EmployeeInfoFields.EMERGENCY;
			case FAVORITES -> EmployeeInfoFields.FAVORITES;
			case HIRING -> EmployeeInfoFields.HIRING;
		};
	}

	private static String stored(EmployeeInfo i, Section s) {
		return switch (s) {
			case PERSONAL -> i.getPersonal();
			case EMERGENCY -> i.getEmergency();
			case FAVORITES -> i.getFavorites();
			case HIRING -> i.getHiring();
		};
	}

	private static LocalDateTime done(EmployeeInfo i, Section s) {
		return switch (s) {
			case PERSONAL -> i.getPersonalDoneAt();
			case EMERGENCY -> i.getEmergencyDoneAt();
			case FAVORITES -> i.getFavoritesDoneAt();
			case HIRING -> null;
		};
	}

	private static void setDone(EmployeeInfo i, Section s, LocalDateTime at) {
		switch (s) {
			case PERSONAL -> i.setPersonalDoneAt(at);
			case EMERGENCY -> i.setEmergencyDoneAt(at);
			case FAVORITES -> i.setFavoritesDoneAt(at);
			case HIRING -> { }
		}
	}

	private static String fromUser(User u, String field) {
		return switch (field) {
			case "firstName" -> u.getFirstName();
			case "lastName" -> u.getLastName();
			case "email" -> u.getEmail();
			case "phone" -> u.getPhone();
			case "birthday" -> Objects.toString(u.getBirthday(), null);
			case "startDate" -> Objects.toString(u.getHireDate(), null);
			default -> throw new IllegalArgumentException(field);
		};
	}

	private static void toUser(User u, Field f, String v) {
		switch (f.name()) {
			case "firstName" -> u.setFirstName(v);
			case "lastName" -> u.setLastName(v);
			case "phone" -> u.setPhone(v);
			case "birthday" -> u.setBirthday(v == null ? null : LocalDate.parse(v));
			case "startDate" -> u.setHireDate(v == null ? null : LocalDate.parse(v));
			default -> throw new IllegalArgumentException(f.name());
		}
	}

	private boolean canOpen(User viewer) {
		return perms.has(viewer, Permission.VIEW_FAVORITES) || perms.has(viewer, Permission.VIEW_PERSONAL_INFO)
			|| perms.has(viewer, Permission.VIEW_HIRING_TERMS);
	}

	/** Owners see everyone; anyone else only people ranked below them. */
	private static boolean canSee(User viewer, User target) {
		return viewer.getRoles() == Role.OWNER || viewer.getRoles().outranks(target.getRoles());
	}

	private EmployeeInfo info(Long userId) {
		return infos.findById(userId).orElseGet(() -> new EmployeeInfo(userId));
	}

	private User person(Long userId) {
		return users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such employee"));
	}

	private static void requireStaff(User u) {
		if (!u.getRoles().isStaff()) throw forbidden();
	}

	private Map<String, String> read(String text) {
		if (text == null || text.isBlank()) return new LinkedHashMap<>();
		try {
			return json.readValue(text, MAP);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("Couldn't read saved employee information"); // never the contents
		}
	}

	private String write(Map<String, String> values) {
		try {
			return json.writeValueAsString(values);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("Couldn't save employee information");
		}
	}

	/** Changes whenever anything in the terms does, whatever order they're in. */
	private String version(Map<String, String> terms) {
		return sha256(write(new java.util.TreeMap<>(terms)));
	}

	private String token() {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static String sha256(String s) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private LocalDateTime now() { return LocalDateTime.now(zone); }

	private static String first(User u) { return u.getFirstName() == null ? "there" : u.getFirstName(); }

	private static String name(User u) {
		String n = (Objects.toString(u.getFirstName(), "") + " " + Objects.toString(u.getLastName(), "")).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException forbidden() {
		return new ResponseStatusException(HttpStatus.FORBIDDEN, "You don't have access to employee information");
	}

	private static ResponseStatusException bad(String msg) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
	}
}
