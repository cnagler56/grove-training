'use client';

import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { useEffect, useRef, useState } from 'react';
import { api } from '@/src/lib/api';
import { UserProvider, useUser } from '@/src/lib/UserContext';
import { canManageSite, hasTodos, onSchedule, seesEmployeeInfo } from '@/src/lib/roles';
import { useOpenTodos, useSchedulesToReview } from '@/src/lib/useOpenTodos';
import { clearDelivered } from '@/src/lib/push';
import AdpEmailPopup from '@/src/components/AdpEmailPopup';
import TeamGuessPopup from '@/src/components/TeamGuessPopup';
import TodoPopup from '@/src/components/TodoPopup';

/** One page in the menu. `count` shows as a small number beside it (new applicants). */
type MenuItem = { href: string; label: string; count?: number };
/** A menu across the top. With one page it's a plain link; with more it opens a list. */
type MenuGroup = { label: string; items: MenuItem[] };

/** Manage videos, Payroll, Time off, and Meetings only match exactly; they're prefixes of other pages. */
const EXACT = ['/admin', '/payroll', '/time-off', '/meetings'];
const isOn = (pathname: string, href: string) => (EXACT.includes(href) ? pathname === href : pathname.startsWith(href));

/** A menu tab in the cap band. The open page's tab takes the page's gray, so it reads as joined to it. */
const pill = (active: boolean) => `block whitespace-nowrap px-3.5 py-2.5 font-semibold transition-colors ${
  active ? 'bg-[var(--background)] text-[var(--foreground)]' : 'text-white/90 hover:bg-[var(--header-deep)] hover:text-white'
}`;

/** Account links on the right of the cap band: plain words, underlined when open. */
const headerPill = (active: boolean) =>
  `whitespace-nowrap px-1 py-1 font-semibold md:px-2 text-white/90 hover:text-white ${active ? 'underline decoration-2 underline-offset-[6px] text-white' : ''}`;

function Count({ n, label, tone = 'accent' }: { n: number; label: string; tone?: 'accent' | 'danger' }) {
  if (n <= 0) return null;
  return (
    <span className={`ml-1.5 px-1.5 py-0.5 text-xs font-bold text-white ${tone === 'danger' ? 'bg-[var(--danger)]' : 'bg-[var(--ink)]'}`}
      aria-label={`${n} ${label}`}>
      {n}
    </span>
  );
}

/** Pages with wide tables and card grids get a wider layout (header included, so it lines up). */
const WIDE_PAGES = ['/payroll', '/my-week', '/admin/stats', '/schedule/edit', '/calendar'];
/** An employee's profile, e.g. /employee-info/12: wide for its Every week table. */
const PROFILE = /^\/employee-info\/\d+/;
const pageWidth = (pathname: string) =>
  (WIDE_PAGES.some((p) => pathname.startsWith(p)) || PROFILE.test(pathname) ? 'max-w-7xl' : 'max-w-5xl');

const hasMyWeek = (r: string | undefined) => !!r && !['CUSTOMER', 'OWNER', 'RECEPTIONIST'].includes(r);

/** The Schedule tab: anyone the owner lets see, build, or approve the schedule. */
const seesSchedule = (p: { viewSchedule: boolean; editSchedule: boolean; approveSchedule: boolean }) =>
  p.viewSchedule || p.editSchedule || p.approveSchedule;

/** The Calendar tab: time off for approvers, marketing for whoever may see it, birthdays and anniversaries for managers and up. */
const seesCalendar = (role: string | undefined, p: { approveTimeOff: boolean; viewMarketing: boolean }) =>
  p.approveTimeOff || p.viewMarketing || canManageSite(role as Parameters<typeof canManageSite>[0]);

function Header() {
  const { user, perms, logout } = useUser();
  const pathname = usePathname();
  const role = user?.roles;
  const isOwner = role === 'OWNER';
  const isStaff = !!user && role !== 'CUSTOMER';
  const manages = canManageSite(role);

  // Owners see how many applications are still "New"; refreshed on every page change.
  const [newApplicants, setNewApplicants] = useState(0);
  useEffect(() => {
    if (!isOwner) return;
    api.newApplicationCount().then(setNewApplicants).catch(() => {});
  }, [isOwner, pathname]);

  // Unread notifications. Opening a page marks what pointed to it read, so this
  // runs on every page change, and again when the app comes back into view.
  const [unread, setUnread] = useState(0);
  useEffect(() => {
    if (!isStaff) return;
    const refresh = () => {
      api.notificationsSeen(window.location.pathname).then((r) => setUnread(r.unread)).catch(() => {});
      clearDelivered().catch(() => {});
    };
    refresh();
    const onVisible = () => { if (document.visibilityState === 'visible') refresh(); };
    // The Notifications page says when it's changed what's read.
    window.addEventListener('notifications-changed', refresh);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      window.removeEventListener('notifications-changed', refresh);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [isStaff, pathname]);

  // The menus, each holding only the pages this person can open. Empty ones are dropped.
  const page = (show: boolean, href: string, label: string, count?: number): MenuItem[] => (show ? [{ href, label, count }] : []);
  const groups: MenuGroup[] = [
    { label: 'Home', items: page(true, '/home', 'Home') },
    // The owner's own visits as a client, from Salon Ultimate.
    { label: 'My visits', items: page(isOwner, '/my-visits', 'My visits') },
    { label: 'Schedule', items: [
      ...page(seesSchedule(perms), '/schedule', 'Schedule'),
      ...page(onSchedule(role) || perms.approveTimeOff, '/time-off', 'Time off'),
      ...page(onSchedule(role) || isOwner, '/paid-time-off', 'Paid Time Off'),
      ...page(perms.callIns, '/call-ins', 'Call ins'),
    ] },
    // Shows each person only what they're allowed to see: time off, marketing, birthdays.
    { label: 'Calendar', items: page(seesCalendar(role, perms), '/calendar', 'Calendar') },
    { label: 'Training', items: [
      ...page(isStaff, '/videos', 'Videos'),
      ...page(manages, '/admin', 'Manage videos'),
    ] },
    { label: 'Contests', items: [
      ...page(isStaff, '/contests', 'Contests'),
      ...page(isStaff && role !== 'RECEPTIONIST', '/challenges', 'Challenge'),
    ] },
    { label: 'Numbers', items: [
      ...page(hasMyWeek(role), '/my-week', 'My week'),
      ...page(manages, '/admin/stats', 'Leaderboards'),
      ...page(perms.viewBestDays, '/best-days', 'Top 10 days'),
      ...page(isOwner, '/team-guesses', 'Team guesses'),
      ...page(perms.viewMissed, '/missed', 'Missed appointments'),
      ...page(isOwner, '/payroll-cost', 'Payroll cost'),
      // iVision: kiosk visits by phone, coupon results, the text list.
      ...page(perms.viewLoyalty, '/loyalty', 'Loyalty'),
    ] },
    { label: 'Payroll', items: [
      ...page(perms.viewPayroll, '/payroll', 'Payroll'),
      // People who can only add sales credits get the same page with just that card.
      ...page(perms.payrollNotes || perms.salesCredits, '/payroll-notes', perms.payrollNotes ? 'Payroll notes' : 'Sales credits'),
    ] },
    { label: 'People', items: [
      ...page(manages || seesEmployeeInfo(perms), '/employee-info', 'Employee info'),
      ...page(perms.conversations, '/conversations', 'Conversations'),
      ...page(manages, '/admin/checklists', 'New hire checklists'),
      ...page(isOwner, '/admin/applicants', 'Applicants', newApplicants),
      ...page(manages, '/admin/models', 'Models'),
      ...page(manages, '/admin/contacts', 'Contacts'),
    ] },
    { label: 'Meetings', items: [
      ...page(isStaff, '/meetings', 'Meetings'),
      ...page(manages, '/meetings/record', 'Meeting record'),
    ] },
    { label: 'Settings', items: [
      ...page(isOwner, '/admin/settings', 'Settings'),
      // The public page has no menus, so owners get there from here (opens with the editor up).
      ...page(isOwner, '/?edit=1', 'Edit public home page'),
    ] },
  ].filter((g) => g.items.length > 0);

  // Which menu is open on wide screens, and whether the phone menu is open.
  const [open, setOpen] = useState<string | null>(null);
  const [phoneMenu, setPhoneMenu] = useState(false);
  const closeAll = () => { setOpen(null); setPhoneMenu(false); };
  const navRef = useRef<HTMLElement>(null);
  useEffect(() => {
    if (!open && !phoneMenu) return;
    const onDown = (e: MouseEvent) => {
      if (navRef.current && !navRef.current.contains(e.target as Node)) closeAll();
    };
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') closeAll(); };
    document.addEventListener('mousedown', onDown);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onDown);
      document.removeEventListener('keydown', onKey);
    };
  }, [open, phoneMenu]);

  const showTodos = hasTodos(role);
  const openTodos = useOpenTodos(showTodos, pathname).length + useSchedulesToReview(showTodos, pathname).length;

  return (
    <header className="print:hidden" ref={navRef}>
      <div className="bg-[var(--header-from)] text-white">
        <div className={`mx-auto flex ${pageWidth(pathname)} items-center justify-between gap-2 px-4 py-3`}>
          <Link href={user ? '/home' : '/'} className="whitespace-nowrap text-xl font-extrabold uppercase tracking-wide [font-stretch:72%] md:text-2xl" onClick={closeAll}>
            Grove Salons
          </Link>
          {user && (
            <div className="flex items-center gap-2 text-sm">
              <span className="hidden font-semibold lg:inline">{user.firstName || user.email}</span>
              {isStaff && (
                <Link href="/notifications" className={headerPill(isOn(pathname, '/notifications'))} onClick={closeAll}>
                  Notifications
                  <Count n={unread} label="unread" tone="danger" />
                </Link>
              )}
              {/* Wide screens: everything in the header. Phones: the rest is under Menu. */}
              {showTodos && (
                <Link href="/todos" className={`hidden md:inline-block ${headerPill(isOn(pathname, '/todos'))}`}>
                  To-do
                  <Count n={openTodos} label="to do" tone="danger" />
                </Link>
              )}
              {isStaff && (
                <Link href="/account" className={`hidden md:inline-block ${headerPill(isOn(pathname, '/account'))}`}>My account</Link>
              )}
              <button onClick={() => void logout()} className={`hidden md:inline-block ${headerPill(false)}`}>Sign out</button>
              <button className={`md:hidden ${headerPill(phoneMenu)}`} aria-expanded={phoneMenu}
                onClick={() => setPhoneMenu(!phoneMenu)}>
                {phoneMenu ? 'Close' : 'Menu'}
                {!phoneMenu && <Count n={openTodos} label="to do" tone="danger" />}
              </button>
            </div>
          )}
        </div>
      </div>

      {/* One row of menus. Phones: it scrolls sideways, and an open menu lists its pages below the row. */}
      {user && (
        <nav className="border-t border-white/20 bg-[var(--header-from)]" aria-label="Pages">
          <div className={`mx-auto flex ${pageWidth(pathname)} items-end overflow-x-auto px-4 text-sm md:flex-wrap md:overflow-visible`}>
            {groups.map((g) => {
              const active = g.items.some((i) => isOn(pathname, i.href));
              if (g.items.length === 1) {
                const only = g.items[0];
                return (
                  <Link key={g.label} href={only.href} className={pill(active)} onClick={closeAll}>
                    {only.label}
                    <Count n={only.count ?? 0} label="new" />
                  </Link>
                );
              }
              const isOpen = open === g.label;
              const count = g.items.reduce((n, i) => n + (i.count ?? 0), 0);
              return (
                <div key={g.label} className="relative">
                  <button className={pill(active || isOpen)} aria-haspopup="true" aria-expanded={isOpen}
                    onClick={() => setOpen(isOpen ? null : g.label)}>
                    {g.label}
                    <Count n={count} label="new" />
                  </button>
                  {isOpen && (
                    <div className="absolute left-0 top-full z-30 hidden min-w-52 border border-[var(--ink)] border-t-0 bg-[var(--surface)] py-1 shadow-lg md:block">
                      {g.items.map((i) => (
                        <Link key={i.href} href={i.href} onClick={closeAll}
                          className={`block whitespace-nowrap border-b border-[var(--rule)] px-4 py-2.5 font-semibold text-[var(--foreground)] last:border-b-0 ${
                            isOn(pathname, i.href) ? 'bg-[var(--accent-soft)] text-[var(--accent-strong)]' : 'hover:bg-[var(--surface-2)]'
                          }`}>
                          {i.label}
                          <Count n={i.count ?? 0} label="new" />
                        </Link>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
          {/* Phones: the open menu's pages, under the row (a dropdown would be cut off by the scrolling row). */}
          {groups.filter((g) => g.label === open && g.items.length > 1).map((g) => (
            <div key={g.label} className="border-b border-[var(--border)] bg-[var(--surface)] text-sm md:hidden">
              {g.items.map((i) => (
                <Link key={i.href} href={i.href} onClick={closeAll}
                  className={`block border-b border-[var(--rule)] px-4 py-3 font-semibold last:border-b-0 ${
                    isOn(pathname, i.href) ? 'bg-[var(--accent-soft)] text-[var(--accent-strong)]' : ''
                  }`}>
                  {i.label}
                  <Count n={i.count ?? 0} label="new" />
                </Link>
              ))}
            </div>
          ))}
        </nav>
      )}

      {/* Phones: To-do, My account, and Sign out under the Menu button. */}
      {user && phoneMenu && (
        <nav className="border-b border-[var(--border)] bg-[var(--surface)] text-sm md:hidden" aria-label="Account">
          <div className="[&>*]:border-b [&>*]:border-[var(--rule)] [&>*:last-child]:border-b-0">
            {showTodos && <Link href="/todos" onClick={closeAll} className="block px-4 py-3 font-semibold">To-do<Count n={openTodos} label="to do" tone="danger" /></Link>}
            {isStaff && <Link href="/account" onClick={closeAll} className="block px-4 py-3 font-semibold">My account</Link>}
            <button onClick={() => { closeAll(); void logout(); }} className="block w-full px-4 py-3 text-left font-semibold">
              Sign out
            </button>
          </div>
        </nav>
      )}
    </header>
  );
}

/** Everything but /signin needs a signed-in user; /admin pages need a manager. */
function Gate({ children }: { children: React.ReactNode }) {
  const { user, perms, loading } = useUser();
  const pathname = usePathname();
  const router = useRouter();
  const isSignin = pathname === '/signin';
  const needsAdmin = pathname.startsWith('/admin');
  // Applicants, Settings, and an owner's own visits are for owners only.
  const needsOwner = pathname.startsWith('/admin/applicants')
    || pathname.startsWith('/admin/settings') || pathname.startsWith('/my-visits')
    || pathname.startsWith('/payroll-cost')
    || pathname.startsWith('/team-guesses');
  const needsStaff = pathname.startsWith('/videos') || pathname.startsWith('/account') || pathname.startsWith('/contests')
    || pathname.startsWith('/challenges')
    || pathname.startsWith('/notifications') || pathname.startsWith('/meetings') || pathname.startsWith('/onboarding');
  const needsEmployeeInfo = pathname.startsWith('/employee-info');
  const needsMeetingRecord = pathname.startsWith('/meetings/record');
  const needsMyWeek = pathname.startsWith('/my-week');
  const needsCalendar = pathname.startsWith('/calendar');
  const needsTimeOff = pathname.startsWith('/time-off');
  const needsVacationPay = pathname.startsWith('/paid-time-off');
  const needsTodos = pathname.startsWith('/todos');
  const needsPayrollNotes = pathname.startsWith('/payroll-notes');
  const needsPayroll = pathname === '/payroll' || pathname.startsWith('/payroll/');
  const needsCallIns = pathname.startsWith('/call-ins');
  const needsConversations = pathname.startsWith('/conversations');
  const needsLoyalty = pathname.startsWith('/loyalty');
  const needsMissed = pathname.startsWith('/missed');
  const needsBestDays = pathname.startsWith('/best-days');
  // Schedule access follows the owner's Settings.
  const needsScheduleView = pathname.startsWith('/schedule');
  const needsScheduleEdit = pathname.startsWith('/schedule/edit');
  const blocked = !!user && (
    (needsAdmin && !canManageSite(user.roles))
    || (needsOwner && user.roles !== 'OWNER')
    || (needsStaff && user.roles === 'CUSTOMER')
    || (needsMeetingRecord && !canManageSite(user.roles))
    || (needsMyWeek && !hasMyWeek(user.roles))
    || (needsTimeOff && !onSchedule(user.roles) && !perms.approveTimeOff)
    || (needsCalendar && !seesCalendar(user.roles, perms))
    || (needsVacationPay && !onSchedule(user.roles) && user.roles !== 'OWNER')
    || (needsTodos && !hasTodos(user.roles))
    || (needsPayrollNotes && !perms.payrollNotes && !perms.salesCredits)
    || (needsPayroll && !perms.viewPayroll)
    || (needsCallIns && !perms.callIns)
    || (needsConversations && !perms.conversations)
    || (needsLoyalty && !perms.viewLoyalty)
    || (needsMissed && !perms.viewMissed)
    || (needsBestDays && !perms.viewBestDays)
    || (needsEmployeeInfo && !canManageSite(user.roles) && !seesEmployeeInfo(perms))
    || (pathname.startsWith('/employee-info/new') && !canManageSite(user.roles))
    || (needsScheduleView && !seesSchedule(perms))
    || (needsScheduleEdit && !perms.editSchedule && !perms.approveSchedule));

  useEffect(() => {
    if (loading) return;
    if (!user && !isSignin) router.replace('/signin');
    else if (user && isSignin) router.replace('/home');
    else if (blocked) router.replace('/home');
  }, [user, loading, isSignin, blocked, router]);

  if (loading) return <p className="opacity-60">Loading…</p>;
  if (!user && !isSignin) return null;
  if (blocked) return null;
  return <>{children}</>;
}

/** Pages shown in a small window of their own, without the header, tabs, or pop-ups. */
const isBare = (pathname: string) => pathname.startsWith('/payroll/entry');

/** Pages that fill the screen, so they sit right under the menu bar instead of the usual top gap. */
const isTight = (pathname: string) => pathname.startsWith('/calendar') || pathname.startsWith('/schedule/edit');

function Main({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  if (isBare(pathname)) {
    return <main className="px-3 py-3"><Gate>{children}</Gate></main>;
  }
  return (
    <main className={`mx-auto ${pageWidth(pathname)} px-4 ${isTight(pathname) ? 'py-3' : 'py-8'} print:max-w-none print:p-0`}>
      <Gate>{children}</Gate>
    </main>
  );
}

export default function SiteShell({ children }: { children: React.ReactNode }) {
  const bare = isBare(usePathname());
  return (
    <UserProvider>
      {!bare && <Header />}
      <Main>{children}</Main>
      {!bare && <TodoPopup />}
      {!bare && <TeamGuessPopup />}
      {!bare && <AdpEmailPopup />}
    </UserProvider>
  );
}
