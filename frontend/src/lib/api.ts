import type { UserRole } from './roles';
import { withDefaults, type HomeContent } from './homeContent';
import type { Checklist, Checklists } from './checklists';
import type { EmployeeInfo, EmployeeInfoPeople, InfoSection, InfoValues, Invite } from './employeeInfo';

export type { UserRole };

// API calls go to this site's own address; next.config.ts forwards them to the
// backend (BACKEND_URL). Same address = first-party cookie, so sign-in works on iPhones.
const BASE = '';

export interface User {
  userId: number;
  firstName: string | null;
  lastName: string | null;
  email: string;
  roles: UserRole;
  active: boolean;
}

export interface Credentials {
  email: string;
  password: string;
  firstName?: string;
  lastName?: string;
  teamCode?: string;
}

export type VideoStatus = 'UPLOADING' | 'PROCESSING' | 'READY' | 'FAILED';

export interface VideoSummary {
  id: number;
  title: string;
  description: string | null;
  category: string | null;
  /** BUNNY = uploaded file; the others are linked videos that play in that site's player. */
  source: 'BUNNY' | 'YOUTUBE' | 'INSTAGRAM' | 'TIKTOK';
  status: VideoStatus;
  durationSeconds: number | null;
  thumbnailUrl: string | null;
  completed: boolean;
  createdAt: string;
  /** Shown only to the people it's assigned to (managers always see it). */
  assignedOnly: boolean;
  /** The viewer is one of the people it's assigned to. */
  assignedToMe: boolean;
}

/** Who can see a video: everyone on staff, or only these people. */
export interface VideoAudience {
  everyone: boolean;
  userIds: number[];
}

export interface VideoDetail {
  video: VideoSummary;
  /** Signed Bunny player URL; null until the video is READY. */
  embedUrl: string | null;
}

export interface VideoRequest {
  title: string;
  description?: string;
  category?: string;
}

/** Pre-signed credentials for uploading one file straight to Bunny over TUS. */
export interface UploadTicket {
  videoId: number;
  endpoint: string;
  libraryId: string;
  bunnyVideoId: string;
  expires: number;
  signature: string;
}

export interface CompletionRow {
  userId: number;
  name: string;
  email: string;
  completedAt: string | null;
}

export interface CompletionReport {
  videoId: number;
  employees: CompletionRow[];
}

export interface TeamMember {
  userId: number;
  firstName: string | null;
  lastName: string | null;
  email: string;
  phone: string | null;
  /** ISO date "YYYY-MM-DD". */
  hireDate: string | null;
  /** ISO date "YYYY-MM-DD". */
  birthday: string | null;
  role: UserRole;
  active: boolean;
  /** When the account was disabled; null while active. */
  disabledAt: string | null;
  /** Off the schedule (time off) since this date, "YYYY-MM-DD"; null = on the schedule. */
  inactiveSince: string | null;
  /** Their name as Salon Ultimate shows it; links their weekly numbers. Null = not linked. */
  salonUltimateName: string | null;
  videosCompleted: number;
  createdAt: string | null;
}

/** What a manager can edit on an employee. Dates are "YYYY-MM-DD" or null. */
export interface EmployeeDetails {
  firstName: string | null;
  lastName: string | null;
  email: string;
  phone: string | null;
  hireDate: string | null;
  birthday: string | null;
}

/** An owner adding someone directly. They pick their own password from a private link. */
export interface NewEmployee extends EmployeeDetails {
  role: UserRole;
}

/** One shift. Dates are "YYYY-MM-DD"; times are "HH:MM" or "HH:MM:SS". */
export interface ShiftView {
  id: number;
  userId: number;
  name: string;
  role: UserRole | null;
  date: string;
  /** WORK, or REQUESTED_OFF ("RO": the person asked for the day off; no times). */
  type: ShiftType;
  start: string | null;
  end: string | null;
  note: string | null;
}

export type ShiftType = 'WORK' | 'REQUESTED_OFF';

/** One row of the schedule's Name column. */
export interface RosterEntry {
  userId: number;
  name: string;
  role: UserRole;
  /** false only for a former employee who still has shifts that week. */
  active: boolean;
}

/**
 * A Saturday-to-Friday week. Staff get no shifts until it's posted. `roster` is
 * the Name column: stylists, leads, managers, and GMs (A–Z), then receptionists.
 */
export interface WeekSchedule {
  weekStart: string;
  weekEnd: string;
  published: boolean;
  publishedAt: string | null;
  /** DRAFT, PENDING (submitted, not posted yet), or POSTED. */
  state: 'DRAFT' | 'PENDING' | 'POSTED';
  /** Viewer can change this week (posted weeks: only people who can post). */
  canEdit: boolean;
  /** Viewer can post once it's reviewed, take down, and change posted weeks. */
  canApprove: boolean;
  submittedByName: string | null;
  submittedAt: string | null;
  /** Why a reviewer sent it back. */
  returnNote: string | null;
  returnedByName: string | null;
  /** The other roles that have to say it looks good before it can be posted. */
  reviews: WeekReview[];
  /** It's the viewer's turn to say it looks good. */
  canSignOff: boolean;
  /** Someone else submitted it, so the viewer can send it back with comments. */
  canSendBack: boolean;
  /** Everything needed is in, and the viewer can post it now. */
  canPost: boolean;
  /** When it posts on its own, "YYYY-MM-DDTHH:MM:SS" in the salon's time; null unless someone picked a time. */
  postAt: string | null;
  postByName: string | null;
  roster: RosterEntry[];
  shifts: ShiftView[];
  /** Every day this week someone is approved off (already in shifts as RO unless the day has a shift). */
  timeOff: { userId: number; name: string; date: string }[];
  /** Private notes by employee id. Only sent to people who can build or approve the schedule. */
  builderNotes: Record<number, string>;
  /** The MOD row: the manager on duty for each day that has one. */
  managersOnDuty: ModDay[];
  /** Who can be picked as manager on duty (only for people who can edit this week). */
  modChoices: Person[];
  /** People on the roster who were taken off this week's list. Only sent to builders. */
  removed: number[];
}

/** The manager on duty (MOD) for one day. */
export interface ModDay {
  date: string;
  userId: number;
  name: string;
}

export interface Person {
  userId: number;
  name: string;
  role: UserRole;
}

/** One role's review of a week. `signedByName` is null until someone in it says it looks good. */
export interface WeekReview {
  role: UserRole;
  roleLabel: string;
  signedByName: string | null;
  signedAt: string | null;
}

/** A submitted week waiting for the viewer: to review, or (`ready`) to post. */
export interface PendingWeek {
  weekStart: string;
  submittedByName: string | null;
  submittedAt: string | null;
  /** Everyone said it looks good; it just needs posting. */
  ready: boolean;
}

/** What the signed-in person can do with the schedule. */
export interface MyPermissions {
  viewSchedule: boolean;
  editSchedule: boolean;
  approveSchedule: boolean;
  /** Black out days, mark the salon closed, and write notes on the calendar (not answering requests). */
  approveTimeOff: boolean;
  postUpdates: boolean;
  /** The Payroll notes tab: add deductions, additions, and comments. */
  payrollNotes: boolean;
  /** The Sales credits card on the Payroll notes page. */
  salesCredits: boolean;
  /** The Payroll tab: everything for a pay period. */
  viewPayroll: boolean;
  /** The monthly goals card on Home. */
  viewGoals: boolean;
  /** The Call ins tab, and call ins on Employee info profiles. */
  callIns: boolean;
  /** The Conversations page. */
  conversations: boolean;
  /** Ads on the calendar (adding them includes seeing them). */
  viewMarketing: boolean;
  /** Add, change, and remove ads on the calendar. */
  manageMarketing: boolean;
  /** The Home check-in rate card and the Loyalty tab (iVision). */
  viewLoyalty: boolean;
  /** Look up a client on the Loyalty tab. */
  lookUpClients: boolean;
  /** The Missed appointments page (no-shows and late cancellations). */
  viewMissed: boolean;
  /** The Top 10 days page. */
  viewBestDays: boolean;
  /** The Employee info pages, and which parts of them. */
  viewFavorites: boolean;
  viewPersonalInfo: boolean;
  viewHiringTerms: boolean;
  /** Termination details and the warning log on Employee info profiles. */
  employmentRecords: boolean;
}

/** Why and when someone left. Null answers haven't been filled in. */
export interface Termination {
  id: number;
  date: string;
  reason: string;
  rehire: boolean | null;
  keyReturned: boolean | null;
  byName: string;
}

export interface TerminationInput {
  date: string | null;
  reason: string;
  rehire: boolean | null;
  keyReturned: boolean | null;
}

export type DisciplineType = 'VERBAL' | 'WRITTEN' | 'FINAL' | 'SUSPENSION' | 'OTHER';

export interface EmploymentRecords {
  /** Null while they work here, or when nothing was filled in. */
  current: Termination | null;
  /** From before they were rehired. */
  earlier: Termination[];
  discipline: { id: number; date: string; type: DisciplineType; label: string; note: string; byName: string; canDelete: boolean }[];
}

/** Strip colors for ads on the calendar (MarketingService.COLORS). */
export type MarketingColor = 'amber' | 'emerald' | 'violet' | 'sky' | 'orange' | 'teal';

/** An ad on the calendar: where it ran, the day it goes out, the day its offers expire. */
export interface MarketingItem {
  id: number;
  medium: string;
  startDate: string;
  endDate: string;
  offers: string | null;
  color: MarketingColor;
}

export type MarketingInput = Omit<MarketingItem, 'id'>;

/** An employee called in on a day. */
export interface CallInView {
  id: number;
  userId: number;
  name: string;
  date: string;
  note: string | null;
  loggedByName: string | null;
  loggedAt: string | null;
}

/** The Call ins tab: who can be picked, and the call ins (newest first). */
export interface CallIns {
  people: Person[];
  callIns: CallInView[];
}

/** What was said in a conversation with an employee. The server only sends those about people ranked below the person asking. */
export interface Conversation {
  id: number;
  employeeId: number;
  employeeName: string;
  date: string;
  notes: string;
  writtenByName: string;
  writtenAt: string;
  changedAt: string | null;
  canChange: boolean;
  canDelete: boolean;
}

/** The Conversations page: who can be written about, and every one they can read, newest first. */
export interface Conversations {
  people: Person[];
  conversations: Conversation[];
}

export interface TeamComment {
  id: number;
  authorName: string;
  body: string;
  createdAt: string;
  canDelete: boolean;
}

/** A post on the Team board (staff Home page). */
export interface TeamPost {
  id: number;
  authorName: string;
  body: string | null;
  pinned: boolean;
  createdAt: string;
  imageIds: number[];
  likes: number;
  likedByMe: boolean;
  comments: TeamComment[];
  canDelete: boolean;
}

export interface TeamFeed {
  posts: TeamPost[];
  hasMore: boolean;
}

/** A request for days off. Dates are "YYYY-MM-DD"; endDate is the last day off. */
export interface TimeOffRequest {
  id: number;
  userId: number;
  name: string;
  startDate: string;
  endDate: string;
  note: string | null;
  status: 'PENDING' | 'APPROVED' | 'SENT_BACK';
  /** The approver's message back. */
  responseNote: string | null;
  decidedByName: string | null;
  decidedAt: string | null;
  createdAt: string | null;
  /** The employee cleared the answer from their Home page (it stays in their history). */
  dismissed: boolean;
  /** Each role whose yes it needs, owner first; name is null until they give it. Empty for older answers. */
  approvals: { role: UserRole; roleLabel: string; name: string | null; at: string | null }[];
  /** Your yes is still needed. */
  canApprove: boolean;
  /** You can send it back, or undo it once approved. */
  canSendBack: boolean;
  /** You can read and add internal notes (owners and general managers, never on your own request). */
  canNote: boolean;
  /** Internal notes, oldest first. Empty for anyone who can't read them. */
  internalNotes: { id: number; author: string; text: string; at: string; mine: boolean }[];
  /** Everything said between the employee and the people answering, oldest first. `at` is null on old ones. */
  messages?: { author: string; mine: boolean; fromEmployee: boolean; text: string | null; datesChange: string | null; at: string | null }[];
}

/** One day's business. total is null until the day is saved. */
export interface DailySalesDay {
  date: string;
  status: 'OK' | 'BLOCKED' | 'FAILED';
  message: string | null;
  /** Saved, and someone worked. */
  open: boolean;
  /** Services after discounts plus retail. */
  total: number | null;
  netServiceSales: number | null;
  retailSales: number | null;
  tips: number | null;
  clients: number | null;
  services: number | null;
  staffWorked: number | null;
}

/** An owner on Settings, and whether they get the daily sales summary notification. */
export interface SummaryRecipient {
  userId: number;
  name: string;
  on: boolean;
}

/** One person on the owner's "Who can be manager on duty" card. */
export interface ModCandidate {
  userId: number;
  name: string;
  role: UserRole;
  on: boolean;
}

/** The owner's Business card on Home. */
export interface DailySalesView {
  configured: boolean;
  todayPullsAt: string;
  days: DailySalesDay[];
  latest: DailySalesDay | null;
  today: DailySalesDay | null;
  monthToDate: number;
  openDaysSoFar: number;
  averagePerOpenDay: number;
  openDaysInMonth: number;
  projectedMonth: number;
  /** The same weekday 52 weeks before each chart day (364 days back). */
  yearAgo: DailySalesDay[];
  /** The latest finished week's pull (payroll and leaderboards); null before it's tried. */
  week: StatsImport | null;
}

/** A day no one can ask for off. date is "YYYY-MM-DD". */
export interface BlackoutDay {
  date: string;
  note: string | null;
}

/** The calendar's time off, blackouts, and notes for a range of days. */
export interface TimeOffCalendar {
  from: string;
  to: string;
  blackouts: BlackoutDay[];
  /** Waiting or approved time off touching the range. */
  timeOff: TimeOffRequest[];
  /** Notes written on days. */
  notes: { date: string; text: string }[];
}

/** What an approver sees. */
export interface TimeOffQueue {
  waiting: TimeOffRequest[];
  /** Approved time off that's still to come. */
  approved: TimeOffRequest[];
  /** Sent back in the last 30 days. */
  sentBack: TimeOffRequest[];
}

/** A request for paid time off hours. checkDate is "YYYY-MM-DD". */
export interface VacationPayRequest {
  id: number;
  userId: number;
  name: string;
  hours: number;
  checkDate: string;
  status: 'PENDING' | 'APPROVED' | 'SENT_BACK';
  responseNote: string | null;
  decidedByName: string | null;
  decidedAt: string | null;
  createdAt: string | null;
  /** Set once the hours are entered into payroll. */
  finishedByName: string | null;
  finishedAt: string | null;
}

/** What an owner sees. */
export interface VacationPayQueue {
  waiting: VacationPayRequest[];
  /** Approved requests whose check hasn't gone out yet. */
  approved: VacationPayRequest[];
}

export type PermissionKey = 'VIEW_SCHEDULE' | 'EDIT_SCHEDULE' | 'APPROVE_SCHEDULE' | 'APPROVE_TIME_OFF' | 'CALL_INS' | 'CONVERSATIONS' | 'POST_UPDATES'
  | 'PAYROLL_NOTES' | 'SALES_CREDITS' | 'VIEW_PAYROLL' | 'TIMECARD_ALERTS' | 'VIEW_GOALS' | 'VIEW_MARKETING' | 'MANAGE_MARKETING'
  | 'VIEW_LOYALTY' | 'LOOK_UP_CLIENTS' | 'VIEW_MISSED' | 'VIEW_BEST_DAYS' | 'VIEW_FAVORITES' | 'VIEW_PERSONAL_INFO' | 'VIEW_HIRING_TERMS'
  | 'EMPLOYMENT_RECORDS';

/** A month's goals; null = no goal for that one. */
export interface MonthlyGoals {
  sales: number | null;
  waxes: number | null;
  treatments: number | null;
  /** Product per guest: retail ÷ guests. */
  ppg: number | null;
}

export interface GoalLine {
  key: 'SALES' | 'WAXES' | 'TREATMENTS' | 'PPG';
  label: string;
  money: boolean;
  goal: number;
  /** For PPG, the month so far (null before any guests). */
  done: number | null;
  /** Null for PPG. */
  left: number | null;
  /** Left ÷ open days left; for PPG, the PPG the rest of the month needs. */
  perDay: number | null;
  met: boolean;
}

export interface GoalDayNeed {
  date: string;
  /** Stylist hours the day is weighted by. */
  hours: number;
  /** True when the hours come from the schedule, false when from that weekday's usual hours. */
  scheduled: boolean;
  sales: number | null;
  waxes: number | null;
  treatments: number | null;
  /** Why the salon is closed that day ("Christmas Day"), or null when it's open. */
  closedFor: string | null;
}

/**
 * A day on the calendar that's closed, or a checked holiday opened for this year.
 * `reason` is what to show ("Christmas Day", "Snow day"); `holiday` is the holiday on this date, if any.
 */
export interface ClosedDayMark {
  date: string;
  closed: boolean;
  reason: string | null;
  holiday: string | null;
}

export type HolidayKey = 'NEW_YEARS_DAY' | 'EASTER' | 'MEMORIAL_DAY' | 'INDEPENDENCE_DAY' | 'LABOR_DAY' | 'THANKSGIVING'
  | 'CHRISTMAS_EVE' | 'CHRISTMAS_DAY' | 'NEW_YEARS_EVE';

/** A holiday on Settings: its next date and whether the salon always closes for it. */
export interface HolidayChoice {
  holiday: HolidayKey;
  label: string;
  next: string;
  on: boolean;
}

/** A Salon Ultimate client that could be the owner. */
export interface VisitClient {
  clientId: number;
  name: string;
  email: string | null;
  phone: string | null;
}

/** One day the owner came in as a client: what was done, by whom, and that day's formula notes. */
export interface Visit {
  date: string;
  services: { service: string; stylist: string }[];
  notes: string[];
}

export interface VisitServiceSummary {
  service: string;
  lastDate: string;
  lastStylist: string;
  /** Days it was done in the last year. */
  times: number;
  /** Average days between them; null if done only once. */
  usualDays: number | null;
  nextAbout: string | null;
}

/**
 * The owner's own visits from Salon Ultimate. OK: the rest is filled in. CHOOSE: `matches`
 * could be her. NOT_FOUND / NOT_SET_UP / FAILED: `problem` says why.
 */
export interface MyVisits {
  status: 'OK' | 'NOT_SET_UP' | 'NOT_FOUND' | 'CHOOSE' | 'FAILED';
  problem: string | null;
  searchedName: string | null;
  clientId: number | null;
  clientName: string | null;
  matches: VisitClient[];
  from: string | null;
  to: string | null;
  /** The latest visit ever, even if over a year ago. */
  lastVisit: Visit | null;
  usualDays: number | null;
  nextAbout: string | null;
  services: VisitServiceSummary[];
  /** The last year, newest first. */
  visits: Visit[];
  pulledAt: string | null;
}

/** What's booked in Salon Ultimate's appointment book for a day. */
export interface BookedDay {
  date: string;
  /** Why it couldn't be read; the numbers are 0 then. */
  problem: string | null;
  /** The prices on the book. */
  projected: number;
  /** Separate visits. */
  guests: number;
  services: number;
  haircuts: number;
  colors: number;
  treatments: number;
  waxes: number;
}

/** The goal's day a year earlier (same weekday, 52 weeks back). Nulls aren't in yet. */
export interface GoalsLastYear {
  date: string;
  sales: number | null;
  waxes: number | null;
  treatments: number | null;
  ppg: number | null;
}

export interface GoalsView {
  month: string;
  monthLabel: string;
  hasGoals: boolean;
  lines: GoalLine[];
  days: GoalDayNeed[];
  daysLeft: number;
  /** Past days this month whose numbers aren't in (open timecard, or not pulled yet). */
  daysNotIn: number;
  /** The last day the waxes and treatments include; null while they load. */
  countsThrough: string | null;
  ppgNeeded: number | null;
  lastYear: GoalsLastYear | null;
}

/** A pay period, keyed by its check date. Dates are "YYYY-MM-DD". */
export interface PayPeriod {
  checkDate: string;
  workStart: string;
  workEnd: string;
}

export interface PayPeriods {
  /** Newest first. */
  periods: PayPeriod[];
  defaultCheckDate: string;
}

export type PayrollNoteStatus = 'NEW' | 'ACKNOWLEDGED' | 'FINISHED';

export type PayrollNoteKind = 'ADDITION' | 'DEDUCTION' | 'BONUS' | 'COMMENT';

export interface PayrollNoteInput {
  userId: number;
  checkDate: string;
  kind: PayrollNoteKind;
  amount: number | null;
  note: string | null;
}

export interface PayrollNote extends PayrollNoteInput {
  id: number;
  name: string;
  createdByName: string | null;
  createdAt: string | null;
  updatedByName: string | null;
  updatedAt: string | null;
  /** NEW until acknowledged; FINISHED once entered into payroll. */
  status: PayrollNoteStatus;
  acknowledgedByName: string | null;
  acknowledgedAt: string | null;
  finishedByName: string | null;
  finishedAt: string | null;
}

export interface PayrollEmployee {
  userId: number;
  name: string;
  /** Approved paid time off hours on this check. */
  ptoHours: number;
  /** Requested but not answered yet. */
  pendingPtoHours: number;
  /** Each paid time off request on this check. */
  pto: PayrollPto[];
  additions: number;
  deductions: number;
  /** Bonus payroll notes. */
  bonuses: number;
  notes: PayrollNote[];
}

export interface PayrollSummary {
  period: PayPeriod;
  employees: PayrollEmployee[];
  ptoHours: number;
  additions: number;
  deductions: number;
  /** Bonus payroll notes. */
  bonuses: number;
  pendingPtoRequests: number;
  /** Notes not yet marked Finished. */
  openNotes: number;
  /** Approved paid time off not yet marked Finished. */
  openPto: number;
}

export interface PayrollPto {
  id: number;
  hours: number;
  status: 'PENDING' | 'APPROVED';
  finishedByName: string | null;
  finishedAt: string | null;
}

/** One permission on the owner's Settings page. */
export interface PermissionRule {
  permission: PermissionKey;
  label: string;
  description: string;
  roles: UserRole[];
}

/** One person's usual day in the schedule template. `day` counts from the week's Saturday: 0 is Saturday, 6 is Friday. */
export interface TemplateShift {
  userId: number;
  day: number;
  type: ShiftType;
  start: string | null;
  end: string | null;
  note: string | null;
}

/** The salon's usual week, which the schedule editor fills weeks in from. */
export interface ScheduleTemplate {
  roster: RosterEntry[];
  shifts: TemplateShift[];
  /** Private notes by employee id. */
  notes: Record<number, string>;
  managersOnDuty: { day: number; userId: number }[];
  modChoices: Person[];
  /** People on the roster who were taken off the template. */
  removed: number[];
}

export interface ShiftInput {
  userId: number;
  date: string;
  type: ShiftType;
  /** Omitted for REQUESTED_OFF. */
  start?: string;
  end?: string;
  note?: string | null;
}

/** A birthday or work anniversary. `years` is for anniversaries only (ages are never shared). */
export interface Celebration {
  userId: number;
  name: string;
  kind: 'BIRTHDAY' | 'ANNIVERSARY';
  date: string;
  years: number | null;
}

/** Today's (everyone on staff) and the next week's (managers and up). */
export interface Celebrations {
  today: string;
  todays: Celebration[];
  upcoming: Celebration[];
  /** The last day upcoming covers: the end of next month. */
  upcomingUntil: string;
}

export type ApplicationStatus = 'NEW' | 'CONTACTED' | 'INTERVIEW' | 'HIRED' | 'NOT_A_FIT';

/** What the public /apply form sends. `website` is a hidden spam trap; leave it empty. */
export interface ApplicationRequest {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  position: string;
  licensed: boolean | null;
  licenseNumber?: string;
  yearsExperience: number | null;
  availability?: string;
  portfolio?: string;
  message?: string;
  website?: string;
}

/** A job application as the owner sees it. */
export interface JobApplication {
  id: number;
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  position: string;
  licensed: boolean | null;
  licenseNumber: string | null;
  yearsExperience: number | null;
  availability: string | null;
  portfolio: string | null;
  message: string | null;
  status: ApplicationStatus;
  ownerNotes: string | null;
  createdAt: string;
}

/** One week of someone's numbers from Salon Ultimate. Money in dollars. */
export interface StatLine {
  weekStart: string;
  /** Service sales before discounts. */
  serviceSales: number;
  netServiceSales: number;
  retailSales: number;
  productPerGuest: number;
  floorHours: number;
  offFloorHours: number;
  /** Service sales per floor hour, figured like payroll: (after-discount sales + 20% of discounts) ÷ floor hours. Null with no floor hours. */
  serviceSalesPerHour: number | null;
  /** Production per hour as payroll figures it: (after-discount sales + 20% of discounts) ÷ floor hours. */
  pph: number;
  /** That week's hourly rate. Only on the employee's own My week; null elsewhere or before pay rules are loaded. */
  payRate: number | null;
  /** Also only on the employee's own My week (null elsewhere, or for weeks pulled before tips were saved). */
  tips: number | null;
  /** Tips ÷ floor hours. */
  tipsPerHour: number | null;
  /** Pay rate + tips per hour. */
  totalPerHour: number | null;
  /** Services done and clients seen (null for weeks pulled before these were saved). */
  services: number | null;
  clients: number | null;
  /** Color, treatment, and waxing services (null for weeks pulled before these were saved). */
  colors: number | null;
  treatments: number | null;
  waxes: number | null;
}

/** The whole team's services by type for one week. */
export interface TeamServiceWeek {
  weekStart: string;
  colors: number | null;
  treatments: number | null;
  waxes: number | null;
}

/** The pay matrix and codes, as loaded from the payroll skill's files (owners only). */
export interface PayRules {
  matrix: { pph: number; rate: number }[];
  /** Every stylist's default base rate: the least they're paid when their matrix rate is lower. */
  minimumRate: number;
  /** Every receptionist's default rate. */
  receptionistRate: number;
  /** Added to every lead's matrix rate. */
  leadBump: number;
  /** The lead/prod bump, for people it's picked for. */
  leadProdBump: number;
  /** Added to every manager's matrix rate. */
  managerBump: number;
  /** Everyone with a base rate of their own or seen in Salon Ultimate, by last name. */
  people: PayPerson[];
}

/** Someone on the owner's pay table. role is their site role when linked. */
export interface PayPerson {
  name: string;
  role: UserRole | null;
  /** A base rate set just for them; null means they use defaultRate. */
  ownRate: number | null;
  /** Their role's default: the receptionist rate or the stylist minimum. */
  defaultRate: number;
  /** Base plus their bump: the least they're paid an hour. */
  paidRate: number;
  /** The bump picked for them; null means their role decides. */
  bumpKind: Exclude<BumpKind, 'ROLE'> | null;
  /** What their bump comes to per hour. */
  bump: number;
}

/** A bump choice on the pay table. ROLE follows their role (leads and managers); CUSTOM is their own amount. */
export type BumpKind = 'ROLE' | 'NONE' | 'LEAD' | 'LEAD_PROD' | 'MANAGER' | 'CUSTOM';

/** Someone's own base rate; null puts them back on their role's default. */
export interface PayPersonInput {
  name: string;
  baseRate: number | null;
}

/** Someone's numbers for one week, like the payroll skill's ADP report. rate is null until the matrix is loaded. */
export interface PayrollPayWeek {
  rate: number | null;
  pph: number;
  floorHours: number;
  offFloorHours: number;
  tips: number;
  retail: number;
  productPerGuest: number;
  commission: number;
  /** Services the owner credited that week (already in pph and rate); null for none. */
  credit: number | null;
}

/** A service credited to a stylist that Salon Ultimate didn't record. counted: false until that week is pulled. */
export interface SalesCredit {
  id: number;
  suName: string;
  /** "Last, First". */
  name: string;
  date: string;
  weekStart: string;
  amount: number;
  note: string | null;
  createdByName: string | null;
  createdAt: string | null;
  counted: boolean;
}

/** A pay period's credits, and who can be credited (as Salon Ultimate names them). */
export interface SalesCredits {
  credits: SalesCredit[];
  people: string[];
}

export interface PayrollPayRow {
  suName: string;
  /** "Last, First". */
  name: string;
  /** Site role when linked; leads and managers get a bump. */
  role: UserRole | null;
  /** Something to fix before trusting the rate; null when fine. */
  problem: string | null;
  week1: PayrollPayWeek | null;
  week2: PayrollPayWeek | null;
}

/** One person on the ADP entry window. A week is null when they weren't in that week's report. */
export interface PayrollEntryPerson {
  /** "Last, First". */
  name: string;
  role: UserRole | null;
  problem: string | null;
  week1: PayrollPayWeek | null;
  week2: PayrollPayWeek | null;
  ptoHours: number;
  pendingPtoHours: number;
  additions: number;
  deductions: number;
  /** Bonus payroll notes. */
  bonuses: number;
  notes: PayrollNote[];
}

export interface PayrollEntry {
  period: PayPeriod;
  ratesLoaded: boolean;
  people: PayrollEntryPerson[];
}

export interface PayrollReport {
  ratesLoaded: boolean;
  salonUltimateConfigured: boolean;
  /** over: the week has ended (30 minutes after Friday's closing). */
  weeks: { weekStart: string; over: boolean; pull: StatsImport | null }[];
  rows: PayrollPayRow[];
  floorHours: number;
  offFloorHours: number;
  tips: number;
  commission: number;
}

/** The owner's ADP settings: ADP's company code (IID) and each person's ADP details. */
export interface AdpSettings {
  companyCode: string | null;
  people: AdpPerson[];
}

export interface AdpPerson {
  /** As Salon Ultimate shows it ("First Last"). */
  name: string;
  role: UserRole | null;
  /** Their employee ID in ADP (the Employee Codes report). */
  employeeId: string | null;
  /** ADP pays them a fixed amount; the file sends their hours only. */
  salaried: boolean;
  /** Paid on the last check of every month; null for none. */
  monthlyBonus: number | null;
  /** What their vacation and off-floor hours pay; their rate in ADP should match. */
  standardRate: number;
}

export interface AdpPersonInput {
  name: string;
  employeeId: string | null;
  salaried: boolean;
  monthlyBonus: number | null;
}

/** One row of the ADP file: hours (REG, VAC) or dollars (CASHTIP, COMM, BON). */
export interface AdpLine {
  earningsCode: 'REG' | 'VAC' | 'CASHTIP' | 'COMM' | 'BON';
  /** 1 or 2 for a REG row (one per week); null otherwise. ADP adds a person's REG rows together. */
  week: number | null;
  hours: number | null;
  dollars: number | null;
}

/** Something to type into ADP by hand: hours at a rate, or a payroll note's dollars. */
export interface AdpHandLine {
  kind: 'REGULAR' | 'VACATION' | 'ADDITION' | 'DEDUCTION';
  hours: number | null;
  rate: number | null;
  dollars: number | null;
  note: string | null;
}

export interface AdpFilePerson {
  /** "Last, First". */
  name: string;
  employeeId: string | null;
  salaried: boolean;
  /** The hourly rate ADP's review screen should show for them when the file has hours for them. */
  adpRate: number | null;
  lines: AdpLine[];
  byHand: AdpHandLine[];
}

/** The ADP import file for one check. It can't be downloaded while there are problems. */
export interface AdpFile {
  period: PayPeriod;
  companyCode: string | null;
  lastCheckOfMonth: boolean;
  fileName: string;
  problems: string[];
  notices: string[];
  people: AdpFilePerson[];
  regularHours: number;
  vacationHours: number;
  tips: number;
  commission: number;
  bonus: number;
}

/** The skill's matrix.json, as-is. */
export interface PayRulesUpload {
  matrix: { pph: number; rate: number }[];
}

export interface StatsImport {
  weekStart: string;
  status: 'OK' | 'BLOCKED' | 'FAILED' | 'NOT_CONFIGURED';
  message: string | null;
  rowCount: number | null;
  attemptedAt: string;
}

/** The signed-in person's weeks, newest first. */
export interface MyStats {
  linked: boolean;
  salonUltimateName: string | null;
  weeks: StatLine[];
  teamWeeks: TeamServiceWeek[];
}

export interface TeamStatRow {
  suName: string;
  /** The linked site account, if any. */
  userId: number | null;
  name: string;
  stats: StatLine;
}

/** Everyone's numbers for one week (managers and up). */
export interface TeamStats {
  weekStart: string;
  latestCompleteWeek: string;
  weeks: string[];
  configured: boolean;
  lastImport: StatsImport | null;
  rows: TeamStatRow[];
  teamWeeks: TeamServiceWeek[];
}

/** How the last pull of one month went; `through` is the last day it covered. */
export interface MonthImport {
  monthStart: string;
  status: 'OK' | 'BLOCKED' | 'FAILED' | 'NOT_CONFIGURED';
  message: string | null;
  rowCount: number | null;
  through: string | null;
  attemptedAt: string;
}

/** Everyone's numbers for one calendar month (managers and up). */
export interface MonthStats {
  monthStart: string;
  /** The 1st of the month in progress. */
  currentMonth: string;
  configured: boolean;
  lastImport: MonthImport | null;
  /** The last day this month can cover now: yesterday while it's in progress. */
  through: string;
  rows: TeamStatRow[];
}

export interface SalonUltimateName {
  name: string;
  linkedUserId: number | null;
  linkedTo: string | null;
}

/** Someone who'll sit for a haircut (the Models page, managers and up). Dates are "YYYY-MM-DD". */
export interface HaircutModel {
  id: number;
  name: string;
  source: string | null;
  phone: string | null;
  notes: string | null;
  lastVisit: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface ModelInput {
  name: string;
  source: string | null;
  phone: string | null;
  notes: string | null;
  lastVisit: string | null;
}

/** A number the business calls (the Contacts page, managers and up). */
export interface BusinessContact {
  id: number;
  name: string;
  phone: string;
  /** Who they are: vendor, landlord... */
  type: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface ContactInput {
  name: string;
  phone: string;
  type: string | null;
}

/** One to-do on one person's list. Times are the salon's local time. */
export interface Todo {
  id: number;
  text: string;
  assigneeId: number;
  assigneeName: string;
  assigneeRole: UserRole | null;
  assignedByName: string;
  assignedAt: string;
  /** Optional, "YYYY-MM-DD". */
  dueDate: string | null;
  /** Null until they mark it done. */
  completedAt: string | null;
  /** Made for a birthday or anniversary. */
  celebration: boolean;
  /** Each time it moved to someone else's list, oldest first. */
  transfers: TodoTransfer[];
}

/** Finished to-dos, latest first: your own, and ones you assigned to others. */
export interface TodoHistory {
  mine: Todo[];
  assigned: Todo[];
}

/** The record of a to-do moving from one person's list to another's. */
export interface TodoTransfer {
  id: number;
  text: string;
  fromName: string;
  toName: string;
  byName: string;
  at: string;
}

export interface TodoPerson {
  userId: number;
  name: string;
}

/** A group you can assign to: its people, and its own items assigned before. */
export interface TodoAssignGroup {
  role: UserRole;
  people: { userId: number; name: string }[];
  items: { id: number; text: string }[];
}

export interface TodoAssignOptions {
  groups: TodoAssignGroup[];
  /** Everyone a to-do can be transferred to. */
  everyone: TodoPerson[];
}

export type MeetingFrequency = 'WEEKLY' | 'MONTHLY';

/** ON_LEAVE: nothing is expected until they're back. NEEDS_MANAGER: whoever was assigned left or changed roles. */
export type MeetingDueStatus = 'UPCOMING' | 'DUE_TODAY' | 'OVERDUE' | 'ON_LEAVE' | 'NEEDS_MANAGER';

/** A manager is assigned to meet with an employee every week or month. Dates are "YYYY-MM-DD". */
export interface MeetingAssignment {
  id: number;
  employeeId: number;
  employeeName: string;
  managerId: number;
  managerName: string;
  frequency: MeetingFrequency;
  lastMeeting: string | null;
  nextDue: string;
  status: MeetingDueStatus;
  /** At least one meeting has been held or skipped under it, so its first due date no longer matters. */
  started: boolean;
  canChange: boolean;
  /** When the manager started a meeting they haven't saved yet. The employee sees the numbers meanwhile. */
  openSince: string | null;
  /** How many of their goals are still running. Their meetings can't end until those are stopped. */
  goals: number;
  /** There's something in their past meetings: a meeting, a skipped one, or a goal. */
  history: boolean;
}

/** A meeting that was skipped, and why. */
export interface MeetingSkip {
  id: number;
  dueDate: string;
  managerName: string;
  reason: string;
  skippedOn: string;
}

/** Someone whose meetings ended and haven't been assigned again. */
export interface EndedMeetings {
  employeeId: number;
  employeeName: string;
  managerName: string;
  frequency: MeetingFrequency;
  endedOn: string;
  goals: number;
}

/** A meeting that was held, and what was discussed. */
export interface Meeting {
  id: number;
  employeeId: number;
  employeeName: string;
  managerName: string;
  date: string;
  notes: string;
  editedAt: string | null;
  canEdit: boolean;
  canDelete: boolean;
}

/** CENTS: dollars shown with cents. COUNT: a total for the period, not a weekly average. */
export interface ReviewLine {
  label: string;
  unit: 'MONEY' | 'CENTS' | 'NUMBER' | 'COUNT';
  since: number | null;
  before: number | null;
  /** This number in each of `weeks`, null for a week they didn't work. Null altogether for a COUNT. */
  weekly: (number | null)[] | null;
}

/** How an employee has done since their last meeting, next to the period before it. */
export interface ReviewNumbers {
  /** Matched to a Salon Ultimate name; without that there are no sales numbers. */
  linked: boolean;
  lastMeeting: string | null;
  since: { from: string; to: string; weeks: number };
  before: { from: string; to: string; weeks: number };
  /** The earlier period runs between two meetings; otherwise it's the same number of days. */
  beforeIsReview: boolean;
  /** The Saturdays the last eight finished weeks started on, oldest first. */
  weeks: string[];
  lines: ReviewLine[];
}

/** One cut: the real average and the booked time, in minutes; null where Salon Ultimate has none. */
export interface HaircutCut {
  label: string;
  actual: number | null;
  set: number | null;
}

/** A stylist's men's and women's cut times next to the time Salon Ultimate books for them. */
export interface HaircutTimes {
  /** Matched to a Salon Ultimate name. */
  linked: boolean;
  /** The days the averages cover. */
  from: string;
  to: string;
  /** Why there's nothing to show, null when all went well. */
  problem: string | null;
  cuts: HaircutCut[];
  /** Why the set times are missing when the averages came through. */
  setProblem: string | null;
}

/** The numbers from one meeting. No haircut times when there weren't any on screen. */
export interface MeetingNumbers {
  numbers: ReviewNumbers;
  haircuts: HaircutTimes | null;
}

export type GoalMeasure = 'SERVICE_SALES' | 'PPH' | 'CLIENTS' | 'RETAIL' | 'RETAIL_PER_GUEST' | 'COLORS' | 'TREATMENTS' | 'WAXES';

/** One Saturday to Friday week's number. */
export interface WeekValue {
  weekStart: string;
  value: number;
}

/** STARTED: no full week yet. MET and MISSED are for goals that ended. */
export type GoalStanding = 'STARTED' | 'ON_TRACK' | 'CLOSE' | 'BEHIND' | 'MET' | 'MISSED';

/** A number to average each week until a date, set in a meeting. */
export interface MeetingGoal {
  id: number;
  measure: GoalMeasure;
  label: string;
  unit: 'MONEY' | 'CENTS' | 'NUMBER';
  /** An average like PPH, so nothing is "to go". */
  rate: boolean;
  target: number;
  setOn: string;
  reachBy: string;
  stoppedOn: string | null;
  setByName: string;
  /** The last full week when it was set. */
  startedAt: WeekValue | null;
  /** The last full week they worked. */
  latest: WeekValue | null;
  /** This week, through the list's `through` day. Null when it isn't known yet. */
  soFar: number | null;
  weeksReached: number;
  weeksCounted: number;
  reached: boolean;
  /** False once its date has passed or it was stopped. */
  current: boolean;
  /** By the average of the weeks counted. Null when it ended without a full week. */
  standing: GoalStanding | null;
  average: number | null;
  /** Including this week. */
  weeksLeft: number;
  /** What each week left has to be for the average to make it, when it's under now. Null for a rate. */
  needed: number | null;
  /** Null for a rate, or when it isn't known. */
  leftThisWeek: number | null;
  /** Today's target; null when they're off, it isn't known, or less than one a shift is left. */
  today: number | null;
}

export interface GoalList {
  linked: boolean;
  canSet: boolean;
  /** Also true for owners, and for whoever met with them last once their meetings ended. */
  canStop: boolean;
  /** The last day in this week's numbers; null when none are in. */
  through: string | null;
  /** Earlier days this week that aren't in them. */
  missing: string[];
  /** Current ones first, then past ones, newest first. */
  goals: MeetingGoal[];
  /** What a goal can be set on; empty for anyone who can't set them. */
  measures: { measure: GoalMeasure; label: string; unit: MeetingGoal['unit']; latest: WeekValue | null }[];
  /** Their shifts this week. `waitingFor`: days they worked whose numbers aren't in, so there's no telling what's left. */
  plan: { posted: boolean; worksToday: boolean; shiftsLeft: number; waitingFor: string[] };
}

/** The Meetings page: the people you meet with, who meets with you, and your own meetings. */
export interface MyMeetings {
  people: MeetingAssignment[];
  withMe: MeetingAssignment | null;
  meetings: Meeting[];
  skips: MeetingSkip[];
}

/** Who meets with whom, for managers and up. `employees` have no one assigned yet; `history` is for owners only. */
export interface MeetingRecord {
  assignments: MeetingAssignment[];
  managers: Person[];
  employees: Person[];
  ended: EndedMeetings[];
  history: Person[];
}

/** A topic an owner wants brought up in meetings. employeeId and employeeName are null for everyone. */
export interface MeetingTopic {
  id: number;
  text: string;
  employeeId: number | null;
  employeeName: string | null;
  addedBy: string | null;
  createdAt: string;
  /** Who it still has to be brought up with. */
  waitingWith: string[];
}

/** A topic on the manager's meeting form. */
export interface PendingTopic {
  id: number;
  text: string;
  forEveryone: boolean;
}

export type ContestMetric = 'TREATMENTS' | 'COLORS' | 'WAXES';

/** HOURS: fewer hours worked, more points per service. RATE: a lower usual rate per guest, more points. BOTH: the two together. */
export type ContestHandicap = 'NONE' | 'HOURS' | 'RATE' | 'BOTH';

/** A contest as everyone on staff sees it. Places are null until the first check; tied people share one. */
export interface Contest {
  id: number;
  name: string;
  metric: ContestMetric;
  /** "treatments", "colors", "waxes". */
  metricLabel: string;
  handicap: ContestHandicap;
  startDate: string;
  endDate: string;
  prize: string | null;
  /** ENDED: the last day is over and the final check hasn't run yet. */
  status: 'UPCOMING' | 'LIVE' | 'ENDED' | 'FINISHED';
  lastCheckedAt: string | null;
  /** Why the last Salon Ultimate check failed. Managers only. */
  checkProblem: string | null;
  createdByName: string;
  /** `total` is points (the count, without a handicap). */
  teams: { position: number; name: string; total: number; rank: number | null; members: number }[];
  /** `worth` is points per service with a handicap, set at the first check; null otherwise. */
  standings: {
    userId: number; name: string; count: number | null; points: number | null; worth: number | null;
    rank: number | null; team: number | null;
  }[];
}

export interface ContestInput {
  name: string;
  metric: ContestMetric;
  handicap: ContestHandicap;
  startDate: string | null;
  endDate: string | null;
  prize: string | null;
  /** Empty for everyone for themselves. */
  teams: string[];
  /** `team` is a position in `teams`. */
  people: { userId: number; team: number | null }[];
}

/** Something the app told this person. `url` is the page it opens. */
export interface AppNotification {
  id: number;
  title: string;
  body: string | null;
  url: string;
  createdAt: string;
  read: boolean;
}

export interface ChallengeMeasure {
  measure: GoalMeasure;
  label: string;
  unit: MeetingGoal['unit'];
}

/** One person in a challenge. Their numbers are null before there are any, and when the person asking isn't in it. */
export interface ChallengeEntry {
  userId: number;
  name: string;
  /** Null until they answer. */
  accepted: boolean | null;
  rank: number | null;
  points: number | null;
  /** One for each measure; null where it isn't in for everyone yet. */
  values: (number | null)[] | null;
}

export interface Challenge {
  id: number;
  measures: ChallengeMeasure[];
  startDate: string;
  endDate: string;
  /** ENDED is over, but waiting for the last day's numbers. */
  status: 'UPCOMING' | 'LIVE' | 'ENDED' | 'FINISHED';
  createdByName: string;
  /** The last day that's counted so far. */
  through: string | null;
  entries: ChallengeEntry[];
  mine: { madeIt: boolean; accepted: boolean | null; tellChanges: boolean } | null;
  canCancel: boolean;
}

export interface Challenges {
  canChallenge: boolean;
  people: { userId: number; name: string }[];
  measures: ChallengeMeasure[];
  challenges: Challenge[];
}

export type NotificationKind =
  | 'TIME_OFF_REQUESTS'
  | 'PTO_REQUESTS'
  | 'MY_REQUESTS'
  | 'SCHEDULE'
  | 'TODOS_PAST_DUE'
  | 'ASSIGNED_TODOS_NOT_DONE'
  | 'PAYROLL_NOTES'
  | 'VIDEOS'
  | 'CONTESTS'
  | 'CHALLENGES'
  | 'TEAM_BOARD'
  | 'MEETINGS'
  | 'GOAL_REMINDERS'
  | 'EMPLOYEE_INFO'
  | 'OPEN_TIMECARDS'
  | 'DAILY_SALES'
  | 'HEAT_REMINDERS'
  | 'JOB_APPLICATIONS';

/** One kind of notification on My account, and whether this person gets it. */
export interface NotificationChoice {
  kind: NotificationKind;
  label: string;
  description: string;
  on: boolean;
}

export interface AdminStatus {
  bunnyConfigured: boolean;
  signupOpen: boolean;
}

/**
 * Every call goes to this site's own address (forwarded to the backend by
 * next.config.ts) and sends the session cookie. Errors surface the server's
 * message, e.g. "That team code isn't right".
 */
/** One open day: different phone numbers at the iVision kiosk, and Salon Ultimate's clients. */
export interface RateDay {
  date: string;
  visitors: number | null;
  clients: number | null;
}

/** The Home check-in rate card. Month totals count only days that have both numbers. */
export interface LoyaltyHome {
  configured: boolean;
  todayPullsAt: string;
  latest: RateDay | null;
  monthVisitors: number;
  monthClients: number;
  lastMonthVisitors: number;
  lastMonthClients: number;
  days: RateDay[];
  /** iVision's last 30 days; null if it couldn't be read. */
  couponsIssued: number | null;
  couponsRedeemed: number | null;
  problem: string | null;
}

/** One payroll's totals; total is ADP's "Cash required". */
export interface PayrollCostInput {
  checkDate: string;
  total: number;
}

export interface PayrollCostRow extends Omit<PayrollCostInput, 'checkDate'> {
  period: PayPeriod;
  /** Null until Salon Ultimate's sales for both weeks are in. */
  sales: number | null;
  percent: number | null;
}

export interface PayrollCosts {
  /** Newest first, up to a year. */
  rows: PayrollCostRow[];
  averagePercent: number | null;
  averagedOver: number;
  /** Pay periods to pick from, newest first. */
  periods: PayPeriod[];
}

/** A visit booked today or tomorrow by a client with a no-show, or two or more late cancels. */
export interface BookedSoon {
  date: string;
  time: string | null;
  clientName: string;
  stylist: string;
  services: string;
  noShows: number;
  lateCancels: number;
}

/** One missed visit: a no-show, or a cancellation less than 4 hours before. */
export interface MissedVisit {
  kind: 'NO_SHOW' | 'LATE_CANCEL';
  date: string;
  time: string | null;
  stylist: string | null;
  services: string | null;
  /** What a no-show was booked for. */
  value: number | null;
  cancelledAt: string | null;
  /** Minutes of notice; negative = cancelled after it should have started. */
  noticeMinutes: number | null;
  online: boolean;
}

export interface MissedClient {
  clientId: number;
  name: string;
  noShows: number;
  lateCancels: number;
  lastMissed: string;
  visits: MissedVisit[];
}

export interface MissedView {
  days: number;
  from: string;
  to: string;
  configured: boolean;
  /** How far back the pulls go so far. */
  coveredFrom: string | null;
  refreshedAt: string | null;
  problem: string | null;
  noShows: number;
  lateCancels: number;
  noShowValue: number;
  clients: MissedClient[];
  stylists: { name: string; noShows: number; lateCancels: number; noShowValue: number }[];
  /** Booked today or tomorrow by a client who has missed before. */
  bookedSoon: BookedSoon[];
  bookedSoonProblem: string | null;
}

/** The ten highest sales days on record, best first. */
export interface BestDays {
  configured: boolean;
  days: { date: string; services: number; retail: number; total: number }[];
  /** The ten best Sundays (shorter hours, so they're ranked on their own). */
  sundays: { date: string; services: number; retail: number; total: number }[];
  /** The first day with sales read so far. */
  since: string | null;
  /** False while older months are still filling in. */
  complete: boolean;
}

/** A Salon Ultimate client from the name/phone search; phones are 10 digits. */
export interface SalonClientMatch {
  id: number;
  name: string;
  phones: { kind: string; digits: string }[];
}

export interface StylistCount {
  stylist: string;
  clients: number;
  checkedIn: number;
}

/** Check-ins by stylist over a range of days. */
export interface StylistCheckIns {
  from: string;
  to: string;
  stylists: StylistCount[];
  daysCounted: number;
  daysWaiting: number;
  problem: string | null;
}

/** One campaign: the same text sent to many people. Notices (receipts, opt-out confirmations) aren't followed up. */
export interface Campaign {
  name: string;
  kind: 'message' | 'notice';
  firstSent: string;
  lastSent: string;
  texts: number;
  people: number;
  delivered: number;
  notDelivered: number;
  cameBack: number | null;
  redeemed: number | null;
  optedOut: number | null;
}

export interface CampaignReport {
  from: string;
  to: string;
  texts: number;
  campaigns: Campaign[];
}

export interface KioskClient {
  phone: string;
  /** Salon Ultimate's clients with this number. */
  names: string[];
  found: boolean;
  totals: {
    joined: string | null;
    lastCheckIn: string | null;
    rewards: number | null;
    lastReward: string | null;
    lastRedemption: string | null;
    redemptions: number | null;
  } | null;
  visitsLastYear: number;
  entries: { at: string; what: string }[];
}

/**
 * One coupon over a date range. issued / issuedViewed / issuedRedeemed: coupons sent in the range.
 * viewed / redeemed: views and redemptions in the range, whenever the coupon was sent.
 */
export interface CouponNumbers {
  id: string;
  name: string;
  issued: number;
  issuedViewed: number;
  issuedRedeemed: number;
  viewed: number;
  redeemed: number;
  expired: number;
}

export interface CouponReport {
  from: string;
  to: string;
  coupons: CouponNumbers[];
}

export interface Slice {
  label: string;
  count: number;
}

export interface TextList {
  now: {
    supportedContacts: number | null;
    joinedLast30Days: number | null;
    couponsIssuedLast30Days: number | null;
    couponsRedeemedLast30Days: number | null;
    sentThisMonth: number | null;
    failedThisMonth: number | null;
    delivery: Slice[];
    failures: Slice[];
  };
  /** Newest first, e.g. month "2026-12". */
  months: { month: string; added: number | null; removed: number | null; sent: number | null }[];
}

async function send<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method,
    credentials: 'include',
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!res.ok) {
    let msg = `${res.status} ${res.statusText}`;
    try { const j = await res.json(); msg = j.message || j.error || msg; } catch { /* ignore */ }
    throw new Error(msg);
  }
  // Some responses have no body: 204 No Content (logout), 201 Created (apply).
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** Sent when a to-do changes, so the Home card and the count in the header follow. */
export const TODOS_CHANGED = 'todos-changed';
function todosChanged<T>(result: T): T {
  window.dispatchEvent(new Event(TODOS_CHANGED));
  return result;
}

export type GuessForm = { ask: boolean; year: number; questions: { key: string; label: string }[]; people: Person[] };

export type GuessQuestionResult = {
  key: string;
  label: string;
  /** From Salon Ultimate; otherwise an owner picks the answer. */
  counted: boolean;
  answerId: number | null;
  top: { userId: number; name: string; rank: number; value: number | null }[];
  picks: { name: string; picked: string; points: number }[];
};

export type GuessResults = {
  year: number;
  /** The last day the numbers cover. */
  through: string | null;
  /** Months (the 1st) whose numbers aren't in yet. */
  missing: string[];
  /** Questions with a real answer so far. */
  answered: number;
  scores: { name: string; right: number; points: number }[];
  questions: GuessQuestionResult[];
  notAnswered: string[];
  people: Person[];
};

export const api = {
  getMe: () => send<User>('/me'),
  login: (c: Credentials) => send<User>('/login', 'POST', c),
  register: (c: Credentials) => send<User>('/register', 'POST', c),
  logout: () => send<void>('/logout', 'POST'),
  changePassword: (currentPassword: string, newPassword: string) =>
    send<void>('/api/account/password', 'POST', { currentPassword, newPassword }),

  listVideos: () => send<VideoSummary[]>('/api/videos'),
  getVideo: (id: number) => send<VideoDetail>(`/api/videos/${id}`),
  setCompleted: (id: number, done: boolean) =>
    send<void>(`/api/videos/${id}/completed`, done ? 'PUT' : 'DELETE'),

  adminStatus: () => send<AdminStatus>('/api/admin/status'),
  categories: () => send<string[]>('/api/admin/categories'),
  createVideo: (r: VideoRequest) => send<UploadTicket>('/api/admin/videos', 'POST', r),
  addVideoLink: (r: VideoRequest & { url: string }) => send<VideoSummary>('/api/admin/videos/link', 'POST', r),
  uploadTicket: (id: number) => send<UploadTicket>(`/api/admin/videos/${id}/upload-ticket`, 'POST'),
  updateVideo: (id: number, r: VideoRequest) => send<VideoSummary>(`/api/admin/videos/${id}`, 'PUT', r),
  deleteVideo: (id: number) => send<void>(`/api/admin/videos/${id}`, 'DELETE'),
  videoAudience: (id: number) => send<VideoAudience>(`/api/admin/videos/${id}/audience`),
  setVideoAudience: (id: number, a: VideoAudience) => send<VideoAudience>(`/api/admin/videos/${id}/audience`, 'PUT', a),
  completions: (id: number) => send<CompletionReport>(`/api/admin/videos/${id}/completions`),

  schedule: (date?: string) => send<WeekSchedule>(`/api/schedule${date ? `?date=${date}` : ''}`),
  mySchedule: () => send<ShiftView[]>('/api/schedule/mine'),
  saveSchedule: (weekStart: string, shifts: ShiftInput[], notes: Record<number, string>,
    managersOnDuty: { date: string; userId: number }[], removed: number[]) =>
    send<WeekSchedule>(`/api/schedule/${weekStart}`, 'PUT', { shifts, notes, managersOnDuty, removed }),
  scheduleTemplate: () => send<ScheduleTemplate>('/api/schedule/template'),
  saveScheduleTemplate: (t: Pick<ScheduleTemplate, 'shifts' | 'notes' | 'managersOnDuty' | 'removed'>) =>
    send<ScheduleTemplate>('/api/schedule/template', 'PUT', t),
  publishSchedule: (weekStart: string, published: boolean) =>
    send<WeekSchedule>(`/api/schedule/${weekStart}/published`, 'PUT', { published }),
  /** Pick when a reviewed week posts on its own; null cancels it. */
  postScheduleAt: (weekStart: string, postAt: string | null) =>
    send<WeekSchedule>(`/api/schedule/${weekStart}/post-at`, 'PUT', { postAt }),
  submitSchedule: (weekStart: string) => send<WeekSchedule>(`/api/schedule/${weekStart}/submit`, 'POST').then(todosChanged),
  scheduleLooksGood: (weekStart: string) => send<WeekSchedule>(`/api/schedule/${weekStart}/looks-good`, 'POST').then(todosChanged),
  sendBackSchedule: (weekStart: string, note: string) =>
    send<WeekSchedule>(`/api/schedule/${weekStart}/send-back`, 'POST', { note }).then(todosChanged),
  waitingSchedules: () => send<PendingWeek[]>('/api/schedule/waiting'),

  pushKey: () => send<{ publicKey: string }>('/api/push/key'),
  pushSubscribe: (s: { endpoint: string; p256dh: string; auth: string }) => send<void>('/api/push/subscribe', 'POST', s),
  pushUnsubscribe: (endpoint: string) => send<void>('/api/push/unsubscribe', 'POST', { endpoint }),
  pushTest: () => send<{ service: string; status: number; answer: string }[]>('/api/push/test', 'POST'),

  teamBoard: (page: number) => send<TeamFeed>(`/api/team-board?page=${page}`),
  createTeamPost: (p: { body: string; withPhotos: boolean }) => send<{ id: number }>('/api/team-board', 'POST', p),
  /** One shrunk JPEG at a time, so a post with many photos never hits a size limit. */
  uploadTeamPhoto: async (id: number, photo: Blob) => {
    const res = await fetch(`${BASE}/api/team-board/${id}/images`, {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'image/jpeg' },
      body: photo,
    });
    if (!res.ok) {
      const j = await res.json().catch(() => null);
      throw new Error(j?.message || 'A photo could not be uploaded');
    }
  },
  deleteTeamPost: (id: number) => send<void>(`/api/team-board/${id}`, 'DELETE'),
  pinTeamPost: (id: number, pinned: boolean) => send<void>(`/api/team-board/${id}/pinned`, 'PUT', { pinned }),
  likeTeamPost: (id: number, liked: boolean) => send<void>(`/api/team-board/${id}/like`, liked ? 'PUT' : 'DELETE'),
  commentOnTeamPost: (id: number, body: string) => send<void>(`/api/team-board/${id}/comments`, 'POST', { body }),
  deleteTeamComment: (id: number) => send<void>(`/api/team-board/comments/${id}`, 'DELETE'),

  myTimeOff: () => send<TimeOffRequest[]>('/api/time-off/mine'),
  requestTimeOff: (r: { startDate: string; endDate: string; note: string | null }) =>
    send<TimeOffRequest>('/api/time-off', 'POST', r),
  cancelTimeOff: (id: number) => send<void>(`/api/time-off/${id}`, 'DELETE'),
  sendTimeOffAgain: (id: number, r: { startDate: string; endDate: string; reply: string | null }) =>
    send<TimeOffRequest>(`/api/time-off/${id}/send-again`, 'PUT', r),
  dismissTimeOff: (id: number) => send<TimeOffRequest>(`/api/time-off/${id}/dismiss`, 'PUT'),
  /** Owners only: remove a request completely and quietly (e.g. a test). */
  removeTimeOff: (id: number) => send<void>(`/api/time-off/${id}/remove`, 'DELETE'),
  salesSummaryRecipients: () => send<SummaryRecipient[]>('/api/owner/daily-sales/recipients'),
  setSalesSummaryRecipient: (userId: number, on: boolean) =>
    send<SummaryRecipient[]>('/api/owner/daily-sales/recipients', 'PUT', { userId, on }),
  /** One employee's My week numbers for their Employee info profile (pay only for people who see the Payroll tab). */
  memberWeeks: (userId: number) => send<MyStats>(`/api/admin/team/${userId}/weeks`),
  callIns: (userId?: number) => send<CallIns>(`/api/call-ins${userId ? `?userId=${userId}` : ''}`),
  addCallIn: (userId: number, date: string, note: string) =>
    send<CallInView>('/api/call-ins', 'POST', { userId, date, note: note.trim() || null }),
  deleteCallIn: (id: number) => send<void>(`/api/call-ins/${id}`, 'DELETE'),
  conversations: () => send<Conversations>('/api/conversations'),
  addConversation: (employeeId: number, date: string, notes: string) =>
    send<Conversation>('/api/conversations', 'POST', { employeeId, date, notes }),
  changeConversation: (id: number, date: string, notes: string) =>
    send<Conversation>(`/api/conversations/${id}`, 'PUT', { date, notes }),
  deleteConversation: (id: number) => send<void>(`/api/conversations/${id}`, 'DELETE'),
  modCandidates: () => send<ModCandidate[]>('/api/owner/manager-on-duty'),
  setModCandidate: (userId: number, on: boolean) =>
    send<ModCandidate[]>('/api/owner/manager-on-duty', 'PUT', { userId, on }),
  payrollCosts: () => send<PayrollCosts>('/api/owner/payroll-costs'),
  savePayrollCost: (c: PayrollCostInput) => send<PayrollCosts>('/api/owner/payroll-costs', 'PUT', c),
  deletePayrollCost: (checkDate: string) => send<PayrollCosts>(`/api/owner/payroll-costs/${checkDate}`, 'DELETE'),
  bestDays: () => send<BestDays>('/api/owner/best-days'),
  missed: (days: number) => send<MissedView>(`/api/missed?days=${days}`),
  bookedSoon: () => send<BookedSoon[]>('/api/missed/booked-soon'),
  refreshMissed: (days: number) => send<MissedView>(`/api/missed/refresh?days=${days}`, 'POST'),
  dailySales: () => send<DailySalesView>('/api/owner/daily-sales'),
  goals: () => send<GoalsView>('/api/goals'),
  booked: (date: string) => send<BookedDay>(`/api/goals/booked?date=${date}`),
  monthlyGoals: (month: string) => send<MonthlyGoals>(`/api/owner/goals/${month}`),
  setMonthlyGoals: (month: string, g: MonthlyGoals) => send<MonthlyGoals>(`/api/owner/goals/${month}`, 'PUT', g),
  retryDailySales: (date: string) => send<DailySalesView>(`/api/owner/daily-sales/${date}/retry`, 'POST'),
  timeOffBlackouts: () => send<BlackoutDay[]>('/api/time-off/blackouts'),
  timeOffCalendar: (from: string, to: string) => send<TimeOffCalendar>(`/api/time-off/calendar?from=${from}&to=${to}`),
  blackOutDay: (date: string, note: string | null) => send<BlackoutDay>(`/api/time-off/blackouts/${date}`, 'PUT', { note }),
  setDayNote: (date: string, note: string | null) => send<{ date: string; text: string | null }>(`/api/time-off/notes/${date}`, 'PUT', { note }),
  clearBlackout: (date: string) => send<void>(`/api/time-off/blackouts/${date}`, 'DELETE'),
  closedDays: (from: string, to: string) => send<ClosedDayMark[]>(`/api/closed-days?from=${from}&to=${to}`),
  setClosedDay: (date: string, closed: boolean, note: string | null) =>
    send<ClosedDayMark>(`/api/closed-days/${date}`, 'PUT', { closed, note }),
  holidays: () => send<HolidayChoice[]>('/api/owner/holidays'),
  setHoliday: (holiday: HolidayKey, on: boolean) => send<HolidayChoice[]>('/api/owner/holidays', 'PUT', { holiday, on }),
  addTimeOffNote: (id: number, note: string) => send<TimeOffRequest>(`/api/time-off/${id}/internal-notes`, 'POST', { note }),
  deleteTimeOffNote: (id: number, noteId: number) => send<TimeOffRequest>(`/api/time-off/${id}/internal-notes/${noteId}`, 'DELETE'),
  timeOffQueue: () => send<TimeOffQueue>('/api/time-off/queue'),
  approveTimeOff: (id: number) => send<TimeOffRequest>(`/api/time-off/${id}/approve`, 'PUT', {}),
  sendBackTimeOff: (id: number, message: string) =>
    send<TimeOffRequest>(`/api/time-off/${id}/send-back`, 'PUT', { message }),

  vacationPayCheckDates: () => send<string[]>('/api/vacation-pay/check-dates'),
  myVacationPay: () => send<VacationPayRequest[]>('/api/vacation-pay/mine'),
  requestVacationPay: (r: { hours: number; checkDate: string }) =>
    send<VacationPayRequest>('/api/vacation-pay', 'POST', r),
  cancelVacationPay: (id: number) => send<void>(`/api/vacation-pay/${id}`, 'DELETE'),
  vacationPayQueue: () => send<VacationPayQueue>('/api/vacation-pay/queue'),
  approveVacationPay: (id: number) => send<VacationPayRequest>(`/api/vacation-pay/${id}/approve`, 'PUT', {}),
  sendBackVacationPay: (id: number, message: string) =>
    send<VacationPayRequest>(`/api/vacation-pay/${id}/send-back`, 'PUT', { message }),

  payPeriods: () => send<PayPeriods>('/api/payroll/periods'),
  payrollEmployees: () => send<Person[]>('/api/payroll/employees'),
  payrollNotes: (checkDate: string) => send<PayrollNote[]>(`/api/payroll/notes?checkDate=${checkDate}`),
  addPayrollNote: (n: PayrollNoteInput) => send<PayrollNote>('/api/payroll/notes', 'POST', n),
  updatePayrollNote: (id: number, n: PayrollNoteInput) => send<PayrollNote>(`/api/payroll/notes/${id}`, 'PUT', n),
  deletePayrollNote: (id: number) => send<void>(`/api/payroll/notes/${id}`, 'DELETE'),
  acknowledgePayrollNote: (id: number) => send<PayrollNote>(`/api/payroll/notes/${id}/acknowledge`, 'PUT', {}),
  finishPayrollNote: (id: number) => send<PayrollNote>(`/api/payroll/notes/${id}/finish`, 'PUT', {}),
  reopenPayrollNote: (id: number) => send<PayrollNote>(`/api/payroll/notes/${id}/reopen`, 'PUT', {}),
  finishPto: (id: number) => send<void>(`/api/payroll/pto/${id}/finish`, 'PUT', {}),
  reopenPto: (id: number) => send<void>(`/api/payroll/pto/${id}/reopen`, 'PUT', {}),
  payrollSummary: (checkDate: string) => send<PayrollSummary>(`/api/payroll/summary?checkDate=${checkDate}`),

  myPermissions: () => send<MyPermissions>('/api/me/permissions'),
  celebrations: () => send<Celebrations>('/api/celebrations'),
  /** Birthdays and anniversaries between two dates, for the calendar (managers and up). */
  calendarCelebrations: (from: string, to: string) => send<Celebration[]>(`/api/celebrations/calendar?from=${from}&to=${to}`),
  permissionRules: () => send<PermissionRule[]>('/api/owner/permissions'),
  updatePermissions: (roles: Partial<Record<PermissionKey, UserRole[]>>) =>
    send<PermissionRule[]>('/api/owner/permissions', 'PUT', { roles }),

  positions: () => send<string[]>('/api/apply/positions'),
  apply: (a: ApplicationRequest) => send<void>('/api/apply', 'POST', a),
  applications: () => send<JobApplication[]>('/api/owner/applications'),
  newApplicationCount: () => send<number>('/api/owner/applications/new-count'),
  /** iVision: the Home check-in rate card and the Loyalty tab. */
  loyaltyHome: () => send<LoyaltyHome>('/api/loyalty/home'),
  kioskClient: (phone: string) => send<KioskClient>(`/api/loyalty/client?phone=${encodeURIComponent(phone)}`),
  coupons: (from: string, to: string) => send<CouponReport>(`/api/loyalty/coupons?from=${from}&to=${to}`),
  searchClients: (q: string) => send<SalonClientMatch[]>(`/api/loyalty/search?q=${encodeURIComponent(q)}`),
  stylistCheckIns: (from: string, to: string) => send<StylistCheckIns>(`/api/loyalty/stylists?from=${from}&to=${to}`),
  textList: () => send<TextList>('/api/loyalty/text-list'),
  campaigns: (from: string, to: string) => send<CampaignReport>(`/api/loyalty/campaigns?from=${from}&to=${to}`),
  /** Owners only: their own visits as a client, from Salon Ultimate. */
  myVisits: (refresh = false) => send<MyVisits>(`/api/owner/my-visits${refresh ? '?refresh=true' : ''}`),
  searchVisitClients: (name: string) => send<VisitClient[]>(`/api/owner/my-visits/search?name=${encodeURIComponent(name)}`),
  chooseVisitClient: (clientId: number, name: string) =>
    send<MyVisits>('/api/owner/my-visits/client', 'PUT', { clientId, name }),
  application: (id: number) => send<JobApplication>(`/api/owner/applications/${id}`),
  updateApplication: (id: number, u: { status?: ApplicationStatus; ownerNotes?: string }) =>
    send<JobApplication>(`/api/owner/applications/${id}`, 'PUT', u),
  deleteApplication: (id: number) => send<void>(`/api/owner/applications/${id}`, 'DELETE'),

  models: () => send<HaircutModel[]>('/api/admin/models'),
  createModel: (m: ModelInput) => send<HaircutModel>('/api/admin/models', 'POST', m),
  updateModel: (id: number, m: ModelInput) => send<HaircutModel>(`/api/admin/models/${id}`, 'PUT', m),
  deleteModel: (id: number) => send<void>(`/api/admin/models/${id}`, 'DELETE'),

  myTodos: () => send<Todo[]>('/api/todos/mine'),
  todoHistory: () => send<TodoHistory>('/api/todos/history'),
  deleteFinishedTodo: (id: number) => send<void>(`/api/todos/history/${id}`, 'DELETE'),
  deleteTodoHistory: (part: keyof TodoHistory) => send<void>(`/api/todos/history?part=${part.toUpperCase()}`, 'DELETE'),
  setTodoDone: (id: number, done: boolean) => send<Todo>(`/api/todos/${id}/${done ? 'done' : 'not-done'}`, 'PUT', {}).then(todosChanged),
  assignedTodos: () => send<Todo[]>('/api/todos/assigned'),
  todoAssignOptions: () => send<TodoAssignOptions>('/api/todos/assign-options'),
  assignTodo: (text: string, userIds: number[], dueDate: string | null) =>
    send<Todo[]>('/api/todos', 'POST', { text, userIds, dueDate }).then(todosChanged),
  transferTodo: (id: number, userId: number) => send<Todo>(`/api/todos/${id}/transfer`, 'PUT', { userId }).then(todosChanged),
  todoTransfers: () => send<TodoTransfer[]>('/api/todos/transfers'),
  /** Who new birthday and anniversary to-dos go to. */
  celebrationTodoPerson: () => send<{ person: TodoPerson | null }>('/api/todos/celebrations/person'),
  setCelebrationTodoPerson: (userId: number | null) =>
    send<{ person: TodoPerson | null }>('/api/todos/celebrations/person', 'PUT', { userId }).then(todosChanged),
  removeTodo: (id: number) => send<void>(`/api/todos/${id}`, 'DELETE').then(todosChanged),
  removeSavedTodoItem: (id: number) => send<void>(`/api/todos/items/${id}`, 'DELETE'),

  myMeetings: () => send<MyMeetings>('/api/meetings/mine'),
  /** Your meetings that are overdue or due within a week. */
  meetingTodos: () => send<MeetingAssignment[]>('/api/meetings/to-do'),
  employeeMeetings: (employeeId: number) => send<Meeting[]>(`/api/meetings/employees/${employeeId}`),
  meetingSkips: (employeeId: number) => send<MeetingSkip[]>(`/api/meetings/employees/${employeeId}/skips`),
  skipMeeting: (employeeId: number, reason: string) =>
    send<MeetingAssignment>(`/api/meetings/employees/${employeeId}/skips`, 'POST', { reason }),
  reviewNumbers: (employeeId: number) => send<ReviewNumbers>(`/api/meetings/employees/${employeeId}/numbers`),
  haircutTimes: (employeeId: number) => send<HaircutTimes>(`/api/meetings/employees/${employeeId}/haircut-times`),
  /** Start a meeting: the employee is told and sees the same numbers until it's saved or closed. */
  startMeeting: (employeeId: number) => send<MeetingAssignment>(`/api/meetings/employees/${employeeId}/open`, 'POST'),
  closeMeeting: (employeeId: number) => send<void>(`/api/meetings/employees/${employeeId}/open`, 'DELETE'),
  /** The numbers from a meeting already held. */
  meetingNumbers: (id: number) => send<MeetingNumbers>(`/api/meetings/${id}/numbers`),
  meetingGoals: (employeeId: number) => send<GoalList>(`/api/meetings/employees/${employeeId}/goals`),
  addMeetingGoal: (employeeId: number, measure: GoalMeasure, target: number, reachBy: string) =>
    send<GoalList>(`/api/meetings/employees/${employeeId}/goals`, 'POST', { measure, target, reachBy }),
  changeMeetingGoal: (id: number, target: number, reachBy: string) =>
    send<GoalList>(`/api/meetings/goals/${id}`, 'PUT', { target, reachBy }),
  stopMeetingGoal: (id: number) => send<GoalList>(`/api/meetings/goals/${id}`, 'DELETE'),
  /** topicIds: the owner's topics checked off in this meeting. */
  addMeeting: (employeeId: number, date: string, notes: string, topicIds: number[] = []) =>
    send<Meeting>('/api/meetings', 'POST', { employeeId, date, notes, topicIds }),
  updateMeeting: (id: number, date: string, notes: string) => send<Meeting>(`/api/meetings/${id}`, 'PUT', { date, notes }),
  deleteMeeting: (id: number) => send<void>(`/api/meetings/${id}`, 'DELETE'),
  meetingRecord: () => send<MeetingRecord>('/api/meetings/record'),
  /** The year's guesses: what to ask (ask is false once answered), and sending them. */
  guessForm: () => send<GuessForm>('/api/team-guesses'),
  sendGuesses: (picks: Record<string, number>) => send<void>('/api/team-guesses', 'POST', { picks }),
  guessResults: () => send<GuessResults>('/api/team-guesses/results'),
  setGuessAnswer: (question: string, userId: number | null) => send<GuessResults>('/api/team-guesses/answer', 'PUT', { question, userId }),
  meetingTopics: () => send<{ topics: MeetingTopic[]; people: Person[] }>('/api/meetings/topics'),
  addMeetingTopic: (text: string, employeeId: number | null) => send<MeetingTopic>('/api/meetings/topics', 'POST', { text, employeeId }),
  deleteMeetingTopic: (id: number) => send<void>(`/api/meetings/topics/${id}`, 'DELETE'),
  meetingTopicsFor: (employeeId: number) => send<PendingTopic[]>(`/api/meetings/employees/${employeeId}/topics`),
  assignMeetings: (managerId: number, employeeIds: number[], frequency: MeetingFrequency, firstDue: string | null) =>
    send<MeetingRecord>('/api/meetings/assignments', 'POST', { managerId, employeeIds, frequency, firstDue }),
  changeMeetingAssignment: (id: number, managerId: number, frequency: MeetingFrequency, firstDue: string | null) =>
    send<MeetingRecord>(`/api/meetings/assignments/${id}`, 'PUT', { managerId, frequency, firstDue }),
  endMeetingAssignment: (id: number) => send<MeetingRecord>(`/api/meetings/assignments/${id}`, 'DELETE'),

  notifications: () => send<{ unread: number; notifications: AppNotification[] }>('/api/notifications'),
  /** Marks anything pointing to this page read; returns how many are still unread. */
  notificationsSeen: (path: string) => send<{ unread: number }>('/api/notifications/seen', 'POST', { path }),
  readNotification: (id: number) => send<void>(`/api/notifications/${id}/read`, 'PUT', {}),
  readAllNotifications: () => send<void>('/api/notifications/read-all', 'PUT', {}),
  deleteNotification: (id: number) => send<void>(`/api/notifications/${id}`, 'DELETE'),
  deleteAllNotifications: () => send<void>('/api/notifications', 'DELETE'),
  /** My account: the kinds of notifications that can reach you, and which you get. */
  notificationChoices: () => send<NotificationChoice[]>('/api/notifications/choices'),
  setNotificationChoice: (kind: NotificationKind, on: boolean) =>
    send<NotificationChoice[]>('/api/notifications/choices', 'PUT', { kind, on }),

  challenges: () => send<Challenges>('/api/challenges'),
  createChallenge: (c: { userIds: number[]; measures: GoalMeasure[]; startDate: string; endDate: string }) =>
    send<Challenge>('/api/challenges', 'POST', c),
  answerChallenge: (id: number, a: { accept?: boolean; tellChanges?: boolean }) =>
    send<Challenge>(`/api/challenges/${id}`, 'PUT', a),
  cancelChallenge: (id: number) => send<void>(`/api/challenges/${id}`, 'DELETE'),
  contests: () => send<Contest[]>('/api/contests'),
  contestPeople: () => send<{ userId: number; name: string }[]>('/api/contests/people'),
  createContest: (c: ContestInput) => send<Contest>('/api/contests', 'POST', c),
  updateContest: (id: number, c: ContestInput) => send<Contest>(`/api/contests/${id}`, 'PUT', c),
  deleteContest: (id: number) => send<void>(`/api/contests/${id}`, 'DELETE'),
  checkContest: (id: number) => send<Contest>(`/api/contests/${id}/check`, 'POST', {}),
  /** What each person's service would be worth with this handicap (100 for anyone at the average or better). */
  previewContestWorth: (p: { metric: ContestMetric; handicap: ContestHandicap; startDate: string | null; userIds: number[] }) =>
    send<{ userId: number; worth: number }[]>('/api/contests/worth-preview', 'POST', p),

  contacts: () => send<BusinessContact[]>('/api/admin/contacts'),
  createContact: (c: ContactInput) => send<BusinessContact>('/api/admin/contacts', 'POST', c),
  updateContact: (id: number, c: ContactInput) => send<BusinessContact>(`/api/admin/contacts/${id}`, 'PUT', c),
  deleteContact: (id: number) => send<void>(`/api/admin/contacts/${id}`, 'DELETE'),

  team: () => send<TeamMember[]>('/api/admin/team'),
  member: (userId: number) => send<TeamMember>(`/api/admin/team/${userId}`),
  /** Owner adds a new hire with their hiring terms; answers with their private link. */
  hire: (employee: NewEmployee, hiring: InfoValues) =>
    send<{ member: TeamMember; invite: Invite }>('/api/employee-info/hire', 'POST', { employee, hiring }),
  newInvite: (userId: number, email: boolean) => send<Invite>(`/api/employee-info/people/${userId}/invite`, 'POST', { email }),
  checkInvite: (token: string) => send<{ firstName: string | null; email: string }>('/api/employee-info/invite/check', 'POST', { token }),
  acceptInvite: (token: string, password: string) => send<void>('/api/employee-info/invite/accept', 'POST', { token, password }),

  /** Your own information. */
  myInfo: () => send<EmployeeInfo>('/api/employee-info/me'),
  saveMyInfo: (section: InfoSection, values: InfoValues, done: boolean) =>
    send<EmployeeInfo>(`/api/employee-info/me/${section}`, 'PUT', { values, done }),
  signTerms: (name: string, version: string) => send<EmployeeInfo>('/api/employee-info/me/sign', 'POST', { name, version }),

  /** Everyone else's, as far as the owner's Settings allow. */
  employeeInfoPeople: () => send<EmployeeInfoPeople>('/api/employee-info/people'),
  employeeInfo: (userId: number) => send<EmployeeInfo>(`/api/employee-info/people/${userId}`),
  saveEmployeeInfo: (userId: number, section: InfoSection, values: InfoValues) =>
    send<EmployeeInfo>(`/api/employee-info/people/${userId}/${section}`, 'PUT', { values, done: false }),
  askForInfo: (userId: number) => send<EmployeeInfo>(`/api/employee-info/people/${userId}/ask`, 'POST'),
  askEveryoneForInfo: () => send<{ asked: number }>('/api/employee-info/ask-everyone', 'POST'),
  sendTerms: (userId: number) => send<EmployeeInfo>(`/api/employee-info/people/${userId}/send-terms`, 'POST'),
  /** Payroll setup happens on ADP's site; these only keep track of the invite and whether it's finished. */
  gotAdpEmail: () => send<EmployeeInfo>('/api/employee-info/me/adp-got', 'POST'),
  setMyAdpDone: (done: boolean) => send<EmployeeInfo>('/api/employee-info/me/adp', 'PUT', { done }),
  setEmployeeAdpDone: (userId: number, done: boolean) => send<EmployeeInfo>(`/api/employee-info/people/${userId}/adp-done`, 'PUT', { done }),
  /** Blank removes it. */
  setEmployeeAdpLink: (userId: number, link: string) => send<EmployeeInfo>(`/api/employee-info/people/${userId}/adp-link`, 'PUT', { link }),
  setEmployeeAdpSent: (userId: number, done: boolean) => send<EmployeeInfo>(`/api/employee-info/people/${userId}/adp-sent`, 'PUT', { done }),

  /** Stylist new hire checklists (managers and up). */
  checklists: () => send<Checklists>('/api/admin/checklists'),
  checklist: (userId: number) => send<Checklist>(`/api/admin/checklists/${userId}`),
  startChecklist: (userId: number) => send<Checklist>(`/api/admin/checklists/${userId}`, 'POST'),
  removeChecklist: (userId: number) => send<void>(`/api/admin/checklists/${userId}`, 'DELETE'),
  markChecklist: (userId: number, key: string, done: boolean) =>
    send<Checklist>(`/api/admin/checklists/${userId}/mark`, 'PUT', { key, done }),
  saveChecklistNotes: (userId: number, classes: string, notes: string) =>
    send<Checklist>(`/api/admin/checklists/${userId}/notes`, 'PUT', { classes, notes }),

  employmentRecords: (userId: number) => send<EmploymentRecords>(`/api/employment-records/${userId}`),
  /** Former employees you can manage; `termination` is null when nothing was filled in. */
  formerRecords: () => send<{ userId: number; termination: Termination | null }[]>('/api/employment-records/former'),
  /** Also disables their account if it still works. */
  saveTermination: (userId: number, t: TerminationInput) =>
    send<EmploymentRecords>(`/api/employment-records/${userId}/termination`, 'PUT', t),
  addDiscipline: (userId: number, d: { date: string; type: DisciplineType; note: string }) =>
    send<EmploymentRecords>(`/api/employment-records/${userId}/discipline`, 'POST', d),
  deleteDiscipline: (userId: number, id: number) =>
    send<EmploymentRecords>(`/api/employment-records/${userId}/discipline/${id}`, 'DELETE'),

  deleteMember: (userId: number) => send<void>(`/api/admin/team/${userId}`, 'DELETE'),
  updateDetails: (userId: number, d: EmployeeDetails) =>
    send<TeamMember>(`/api/admin/team/${userId}/details`, 'PUT', d),
  updateMember: (userId: number, change: { active?: boolean; role?: UserRole; inactive?: boolean }) =>
    send<TeamMember>(`/api/admin/team/${userId}`, 'PUT', change),
  linkSalonUltimate: (userId: number, name: string | null) =>
    send<TeamMember>(`/api/admin/team/${userId}/salon-ultimate`, 'PUT', { name }),

  myStats: () => send<MyStats>('/api/stats/mine'),
  teamStats: (week?: string) => send<TeamStats>(`/api/stats/team${week ? `?week=${week}` : ''}`),
  pullStats: (week: string) => send<StatsImport>(`/api/stats/import?week=${week}`, 'POST'),
  /** `month` is the 1st of the month, e.g. 2026-12-01 (this month when left out). */
  monthStats: (month?: string) => send<MonthStats>(`/api/stats/team/month${month ? `?month=${month.slice(0, 7)}` : ''}`),
  pullMonthStats: (month: string) => send<MonthImport>(`/api/stats/import-month?month=${month.slice(0, 7)}`, 'POST'),
  payRules: () => send<PayRules>('/api/owner/pay-rules'),
  loadPayRules: (u: PayRulesUpload) => send<PayRules>('/api/owner/pay-rules', 'PUT', u),
  setBump: (role: 'LEAD' | 'LEAD_PROD' | 'MANAGER', amount: number) => send<PayRules>('/api/owner/pay-rules/bump', 'PUT', { role, amount }),
  setMinimumRate: (amount: number) => send<PayRules>('/api/owner/pay-rules/minimum', 'PUT', { amount }),
  setReceptionistRate: (amount: number) => send<PayRules>('/api/owner/pay-rules/receptionist-rate', 'PUT', { amount }),
  setBaseRate: (p: PayPersonInput) => send<PayRules>('/api/owner/pay-rules/people', 'PUT', p),
  setPersonBump: (b: { name: string; kind: BumpKind; amount: number | null }) =>
    send<PayRules>('/api/owner/pay-rules/people/bump', 'PUT', b),
  removePayPerson: (name: string) => send<PayRules>(`/api/owner/pay-rules/people?name=${encodeURIComponent(name)}`, 'DELETE'),
  payrollEntry: (checkDate: string) => send<PayrollEntry>(`/api/payroll/entry?checkDate=${checkDate}`),
  payrollReport: (checkDate: string) => send<PayrollReport>(`/api/payroll/report?checkDate=${checkDate}`),
  pullPayrollWeek: (week: string) => send<StatsImport>(`/api/payroll/pull?week=${week}`, 'POST'),
  salesCredits: (checkDate: string) => send<SalesCredits>(`/api/payroll/credits?checkDate=${checkDate}`),
  addSalesCredit: (c: { suName: string; date: string; amount: number; note: string | null }) =>
    send<SalesCredit>('/api/payroll/credits', 'POST', c),
  deleteSalesCredit: (id: number) => send<void>(`/api/payroll/credits/${id}`, 'DELETE'),
  salonUltimateNames: () => send<SalonUltimateName[]>('/api/stats/names'),
  adpSettings: () => send<AdpSettings>('/api/owner/adp'),
  setAdpCompany: (companyCode: string) => send<AdpSettings>('/api/owner/adp/company', 'PUT', { companyCode }),
  setAdpPerson: (p: AdpPersonInput) => send<AdpSettings>('/api/owner/adp/people', 'PUT', p),
  adpFile: (checkDate: string) => send<AdpFile>(`/api/payroll/adp?checkDate=${checkDate}`),
  /** Downloads the .csv to import into ADP; throws with the server's message if it can't be made yet. */
  downloadAdpFile: async (checkDate: string, fileName: string) => {
    const res = await fetch(`${BASE}/api/payroll/adp/file?checkDate=${checkDate}`, { credentials: 'include' });
    if (!res.ok) {
      let msg = `${res.status} ${res.statusText}`;
      try { const j = await res.json(); msg = j.message || j.error || msg; } catch { /* ignore */ }
      throw new Error(msg);
    }
    const url = URL.createObjectURL(await res.blob());
    const a = document.createElement('a');
    a.href = url;
    a.download = fileName;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  },

  resetPassword: (userId: number, password: string) =>
    send<void>(`/api/admin/team/${userId}/password`, 'POST', { password }),

  marketing: (from: string, to: string) => send<MarketingItem[]>(`/api/marketing?from=${from}&to=${to}`),
  addMarketing: (m: MarketingInput) => send<MarketingItem>('/api/marketing', 'POST', m),
  updateMarketing: (id: number, m: MarketingInput) => send<MarketingItem>(`/api/marketing/${id}`, 'PUT', m),
  deleteMarketing: (id: number) => send<void>(`/api/marketing/${id}`, 'DELETE'),

  /** The public home page: prices, hours, contact details and wording. No sign-in needed. */
  homeContent: () => send<HomeContent>('/api/site-content/home').then(withDefaults),
  /** Owners only. Returns the content as saved (trimmed, blank lines dropped). */
  saveHomeContent: (c: HomeContent) => send<HomeContent>('/api/owner/site-content/home', 'PUT', c).then(withDefaults),
};

/** "12:34" / "1:02:03" from seconds; empty when unknown. */
export function formatDuration(seconds: number | null): string {
  if (!seconds) return '';
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  const s = seconds % 60;
  const mm = h ? String(m).padStart(2, '0') : String(m);
  return `${h ? h + ':' : ''}${mm}:${String(s).padStart(2, '0')}`;
}
