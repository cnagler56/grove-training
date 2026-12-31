/**
 * Salon roles, highest first. Mirrors backend Role.java. The server enforces
 * these rules; the frontend uses them only to hide controls you can't use.
 */
export const ROLES = [
  { value: 'OWNER', label: 'Owner', rank: 6 },
  { value: 'GENERAL_MANAGER', label: 'General manager', rank: 5 },
  { value: 'MANAGER', label: 'Manager', rank: 4 },
  { value: 'LEAD', label: 'Lead', rank: 3 },
  { value: 'STYLIST', label: 'Stylist', rank: 2 },
  { value: 'RECEPTIONIST', label: 'Receptionist', rank: 2 },
  { value: 'CUSTOMER', label: 'Customer', rank: 1 },
] as const;

export type UserRole = (typeof ROLES)[number]['value'];

const byValue = Object.fromEntries(ROLES.map((r) => [r.value, r])) as Record<UserRole, (typeof ROLES)[number]>;
export const rank = (r: UserRole) => byValue[r]?.rank ?? 0;

export const roleLabel = (r: UserRole) => byValue[r]?.label ?? r;

/** Managers and up get the manager pages (upload videos, manage the team). */
/** Works shifts: everyone on staff except owners. They can ask for time off. */
export const onSchedule = (r: UserRole | undefined) => !!r && r !== 'OWNER' && r !== 'CUSTOMER';

export const canManageSite = (r: UserRole | undefined) => !!r && rank(r) >= rank('MANAGER');

/** The To-do tab: everyone on staff can be given to-dos; managers and up assign them, and leads can to owners. */
export const hasTodos = (r: UserRole | undefined) => !!r && r !== 'CUSTOMER';

export const assignsTodos = (r: UserRole | undefined) => canManageSite(r) || r === 'LEAD';

/** Every time off request needs a yes from an owner and a general manager; managers can only look. */
export const answersTimeOff = (r: UserRole | undefined) => r === 'OWNER' || r === 'GENERAL_MANAGER';

/** Owners and general managers assign employee meetings. Managers can look at the Meeting record too. */
export const assignsMeetings = (r: UserRole | undefined) => r === 'OWNER' || r === 'GENERAL_MANAGER';

/** The Employee info pages: anyone the owner lets see at least one part. */
export const seesEmployeeInfo = (p: { viewFavorites: boolean; viewPersonalInfo: boolean; viewHiringTerms: boolean }) =>
  p.viewFavorites || p.viewPersonalInfo || p.viewHiringTerms;

/** You can change people ranked below you; an owner can change anyone. */
export const canManage = (actor: UserRole, target: UserRole) => actor === 'OWNER' || rank(actor) > rank(target);

/**
 * Roles to offer in a dropdown, highest first: those below your own (all of
 * them for an owner), plus the person's current role so it still shows.
 */
export const roleOptions = (actor: UserRole, current: UserRole) =>
  ROLES.filter((r) => r.value === current || actor === 'OWNER' || rank(actor) > r.rank);

/** Badge colors: managers in the brand color, leads purple, other staff green, customers muted. */
export function roleBadgeClass(r: UserRole): string {
  if (canManageSite(r)) return 'bg-[var(--accent-soft)] text-[var(--accent-strong)]';
  if (r === 'CUSTOMER') return 'bg-black/5 opacity-70';
  if (r === 'LEAD') return 'bg-[var(--lead-soft)] text-[var(--lead)]';
  return 'bg-[var(--success-soft)] text-[var(--success)]';
}
