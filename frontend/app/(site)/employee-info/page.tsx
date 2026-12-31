'use client';

import { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { api, type AdminStatus, type TeamMember, type Termination } from '@/src/lib/api';
import { canManageSite, onSchedule, rank, roleBadgeClass, roleLabel, seesEmployeeInfo } from '@/src/lib/roles';
import { STATUS_LABEL, type EmployeeInfoPeople, type EmployeeInfoRow } from '@/src/lib/employeeInfo';
import { displayPhone, employeeName, formatBirthday, formatDate, tenure } from '@/src/lib/format';
import { useDialogs } from '@/src/components/Dialogs';
import { terminationLine } from '@/src/components/EmploymentRecords';
import { useUser } from '@/src/lib/UserContext';

/** What's still needed from someone, in words. */
function waitingOn(p: EmployeeInfoRow, owner: boolean): string {
  const yours = owner ? [p.adpInviteNeeded && 'Send their ADP invite', p.termsNeeded && 'Add their hiring terms'].filter(Boolean) : [];
  if (yours.length) return yours.join('. ');
  if (p.invitePending) return "Hasn't opened their link";
  if (p.termsWaiting) return 'Terms to sign';
  if (p.adpWaiting) return 'ADP setup to finish';
  return '';
}

/** Everyone who works here. Managers and up get the whole list; others, the people the owner lets them see something about. */
export default function EmployeeInfoPage() {
  const { user } = useUser();
  return canManageSite(user?.roles) ? <ManagerList /> : <InfoOnlyList />;
}

function InfoOnlyList() {
  const [data, setData] = useState<EmployeeInfoPeople | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => { api.employeeInfoPeople().then(setData).catch((e) => setError(e.message)); }, []);
  if (!data) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  return (
    <div>
      <h1 className="text-3xl font-extrabold tracking-tight">Employee info</h1>
      <p className="mt-1 text-sm opacity-70">Open someone to see what the owner lets you see.</p>
      <ul className="card mt-6 divide-y divide-[var(--rule)]">
        {data.people.map((p) => (
          <li key={p.userId}>
            <Link href={`/employee-info/${p.userId}`} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 px-4 py-3 text-sm hover:bg-[var(--surface-2)]">
              <span>
                <span className="block font-bold">{p.name}</span>
                <span className="text-[var(--muted)]">{roleLabel(p.role)}</span>
              </span>
              <span className="text-right">
                <span className={`block font-semibold ${p.status === 'COMPLETE' ? 'text-[var(--success)]' : ''}`}>{STATUS_LABEL[p.status]}</span>
                <span className="text-[var(--muted)]">{waitingOn(p, false)}</span>
              </span>
            </Link>
          </li>
        ))}
        {data.people.length === 0 && <li className="px-4 py-3 text-sm">Nobody to show.</li>}
      </ul>
    </div>
  );
}

/** Name, role, phone, hired, birthday, information, videos. Phones stack them instead. */
const COLUMNS = 'md:grid md:grid-cols-[minmax(0,2.2fr)_minmax(0,1.2fr)_minmax(0,1.2fr)_minmax(0,1.1fr)_minmax(0,0.8fr)_minmax(0,1.4fr)_3.5rem] md:gap-3';

type Show = 'ACTIVE' | 'INACTIVE' | 'BOTH';
const SHOW: { value: Show; label: string }[] = [
  { value: 'ACTIVE', label: 'Active' }, { value: 'INACTIVE', label: 'Inactive' }, { value: 'BOTH', label: 'Both' },
];

type SortKey = 'name' | 'role' | 'hireDate' | 'birthday';
const SORTS: { key: SortKey; label: string }[] = [
  { key: 'name', label: 'Name' }, { key: 'role', label: 'Role' }, { key: 'hireDate', label: 'Hire date' }, { key: 'birthday', label: 'Birthday' },
];

/**
 * Highest role first, longest here first, birthdays through the year from January; ties by
 * name. Anyone with no date goes last whichever way it's sorted.
 */
function sorted(list: TeamMember[], key: SortKey, reverse: boolean): TeamMember[] {
  const value = (m: TeamMember): string | null => {
    if (key === 'role') return String(9 - rank(m.role)) + roleLabel(m.role);
    if (key === 'hireDate') return m.hireDate;
    if (key === 'birthday') return m.birthday && m.birthday.slice(5);
    return employeeName(m).toLowerCase();
  };
  return [...list].sort((a, b) => {
    const x = value(a);
    const y = value(b);
    if (!x || !y) return x ? -1 : y ? 1 : employeeName(a).localeCompare(employeeName(b));
    return x.localeCompare(y) * (reverse ? -1 : 1) || employeeName(a).localeCompare(employeeName(b));
  });
}

function ManagerList() {
  const { user, perms } = useUser();
  const dialogs = useDialogs();
  const [team, setTeam] = useState<TeamMember[] | null>(null);
  const [status, setStatus] = useState<AdminStatus | null>(null);
  const [info, setInfo] = useState<EmployeeInfoPeople | null>(null);
  // Why each former employee left, for people the owner allows. Null = not filled in.
  const [left, setLeft] = useState<Record<number, Termination | null>>({});
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  // Inactive covers people taking time off and people who left.
  const [show, setShow] = useState<Show>('ACTIVE');
  const [sort, setSort] = useState<{ key: SortKey; reverse: boolean }>({ key: 'name', reverse: false });
  // Clicking the heading it's already sorted by turns it around.
  const sortBy = (key: SortKey) => setSort({ key, reverse: key === sort.key && !sort.reverse });

  useEffect(() => {
    api.team().then(setTeam).catch((e) => setError(e.message));
    api.adminStatus().then(setStatus).catch(() => {});
  }, []);
  const seesInfo = seesEmployeeInfo(perms);
  const loadInfo = useCallback(() => {
    if (seesInfo) api.employeeInfoPeople().then(setInfo).catch(() => {});
  }, [seesInfo]);
  useEffect(loadInfo, [loadInfo]);
  const keepsRecords = perms.employmentRecords;
  useEffect(() => {
    if (!keepsRecords) return;
    api.formerRecords().then((l) => setLeft(Object.fromEntries(l.map((f) => [f.userId, f.termination])))).catch(() => {});
  }, [keepsRecords]);

  if (!team) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const current = team.filter((m) => m.active);
  const working = current.filter((m) => !m.inactiveSince).length;
  const counts: Record<Show, number> = { ACTIVE: working, INACTIVE: team.length - working, BOTH: team.length };
  const listed = sorted(current.filter((m) => show === 'BOTH' || (show === 'INACTIVE') === !!m.inactiveSince), sort.key, sort.reverse);
  const former = show === 'ACTIVE' ? [] : sorted(team.filter((m) => !m.active), sort.key, sort.reverse);
  const infoOf = new Map((info?.people ?? []).map((p) => [p.userId, p]));
  const toAsk = info?.canEdit ? info.people.filter((p) => p.status === 'NOT_ASKED' && onSchedule(p.role)).length : 0;

  async function askEveryone() {
    if (!(await dialogs.confirm({
      title: 'Ask everyone to fill theirs out?',
      message: 'Everyone who hasn\'t been asked or finished gets a notification and a card on their Home page. What you already have for them is filled in.',
      confirmLabel: 'Ask everyone',
    }))) return;
    setError(null);
    try {
      const { asked } = await api.askEveryoneForInfo();
      setNotice(`Asked ${asked} ${asked === 1 ? 'person' : 'people'}.`);
      loadInfo();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
    }
  }

  return (
    <div>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-3xl font-extrabold tracking-tight">Employee info</h1>
        <div className="flex flex-wrap gap-2">
          {toAsk > 0 && <button className="btn-ghost" onClick={() => void askEveryone()}>Ask everyone</button>}
          <Link href="/employee-info/new" className="btn">Add employee</Link>
        </div>
      </div>
      <p className="mt-1 text-sm opacity-70">
        Open someone to see or change their profile.{' '}
        {status?.signupOpen
          ? 'New staff join with the team code (TEAM_SIGNUP_CODE). Change it when someone leaves.'
          : 'Sign-up is closed: set TEAM_SIGNUP_CODE on the server to let new staff join.'}
      </p>

      {error && <p role="alert" className="mt-4 text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p role="status" className="mt-4 text-sm font-semibold text-[var(--success)]">{notice}</p>}

      <div className="mt-6 flex flex-wrap items-center justify-between gap-3 text-sm">
      <div className="flex" role="group" aria-label="Show">
        {SHOW.map((o) => (
          <button key={o.value} type="button" aria-pressed={show === o.value} onClick={() => setShow(o.value)}
            className={`-ml-px border px-4 py-2 font-semibold first:ml-0 ${show === o.value
              ? 'border-[var(--accent)] bg-[var(--accent)] text-white' : 'border-[var(--border)] bg-[var(--surface)] hover:bg-[var(--surface-2)]'}`}>
            {o.label} ({counts[o.value]})
          </button>
        ))}
      </div>
        <div className="flex items-center gap-2">
          <label className="flex items-center gap-2">
            <span className="whitespace-nowrap font-semibold opacity-80">Sort by</span>
            <select className="input w-auto" value={sort.key} onChange={(e) => setSort({ key: e.target.value as SortKey, reverse: false })}>
              {SORTS.map((o) => <option key={o.key} value={o.key}>{o.label}</option>)}
            </select>
          </label>
          <button type="button" className="btn-ghost" aria-pressed={sort.reverse} onClick={() => setSort({ ...sort, reverse: !sort.reverse })}>Reverse</button>
        </div>
      </div>

      {listed.length === 0 && former.length === 0 && <p className="mt-4 text-sm opacity-70">Nobody here.</p>}
      {listed.length > 0 && <div className="card mt-4">
        <div className={`hidden border-b border-[var(--border)] px-4 py-3 text-xs font-semibold uppercase tracking-wide opacity-60 ${COLUMNS}`}>
          <SortHead label="Name" on={sort.key === 'name'} onClick={() => sortBy('name')} />
          <SortHead label="Role" on={sort.key === 'role'} onClick={() => sortBy('role')} />
          <span>Phone</span>
          <SortHead label="Hired" on={sort.key === 'hireDate'} onClick={() => sortBy('hireDate')} />
          <SortHead label="Birthday" on={sort.key === 'birthday'} onClick={() => sortBy('birthday')} />
          <span>{seesInfo && 'Information'}</span><span>Videos</span>
        </div>
        <ul className="divide-y divide-[var(--border)]">
          {listed.map((m) => {
            const row = infoOf.get(m.userId);
            const waiting = row ? waitingOn(row, !!info?.canEdit) : '';
            return (
              <li key={m.userId}>
                <Link href={`/employee-info/${m.userId}`} className={`block space-y-1 px-4 py-3 text-sm hover:bg-[var(--surface-2)] md:items-center md:space-y-0 ${COLUMNS}`}>
                  <span className="block min-w-0">
                    <span className="font-bold">{employeeName(m)}</span>
                    {m.userId === user?.userId && <span className="opacity-60"> (you)</span>}
                    {m.inactiveSince && (
                      <span className="ml-2 rounded-full bg-[var(--surface-2)] px-2 py-0.5 text-xs font-bold opacity-80"
                        title={`Off the schedule since ${formatDate(m.inactiveSince)}`}>Inactive, taking time off</span>
                    )}
                    <span className="block break-words text-xs opacity-60">{m.email}</span>
                  </span>
                  <span className="block">
                    <span className={`inline-block rounded-full px-3 py-1 text-xs font-bold ${roleBadgeClass(m.role)}`}>{roleLabel(m.role)}</span>
                  </span>
                  <Cell label="Phone">{displayPhone(m.phone)}</Cell>
                  <Cell label="Hired">
                    {m.hireDate && (
                      <>
                        {formatDate(m.hireDate)}
                        {tenure(m.hireDate) && <span className="text-xs opacity-60 md:block"> <span className="md:hidden">(</span>{tenure(m.hireDate)}<span className="md:hidden">)</span></span>}
                      </>
                    )}
                  </Cell>
                  <Cell label="Birthday">{formatBirthday(m.birthday)}</Cell>
                  <Cell label="Information" hide={!row}>
                    {row && (
                      <>
                        <span className={row.status === 'COMPLETE' ? 'font-semibold text-[var(--success)]' : 'font-semibold'}>{STATUS_LABEL[row.status]}</span>
                        {waiting && <span className="block text-xs text-[var(--muted)]">{waiting}</span>}
                      </>
                    )}
                  </Cell>
                  <Cell label="Videos watched">{String(m.videosCompleted)}</Cell>
                </Link>
              </li>
            );
          })}
        </ul>
      </div>}

      {former.length > 0 && (
        <section className="mt-8">
          <h2 className="text-lg font-extrabold">Former employees</h2>
          <p className="text-sm opacity-70">They can&apos;t sign in. Their history is kept. To bring someone back, open them and choose Re-enable.</p>
          <ul className="card mt-3 divide-y divide-[var(--border)]">
            {former.map((m) => (
              <li key={m.userId}>
                <Link href={`/employee-info/${m.userId}`} className="block px-4 py-3 text-sm hover:bg-[var(--surface-2)]">
                  <span className="font-bold">{employeeName(m)}</span>
                  <span className="block text-xs opacity-60">
                    {m.disabledAt ? `Disabled ${formatDate(m.disabledAt)}` : 'Disabled'}
                    {m.hireDate && ` · hired ${formatDate(m.hireDate)}`}
                  </span>
                  {m.userId in left && (
                    <span className="mt-1 block">{left[m.userId] ? terminationLine(left[m.userId]!) : 'Termination details not filled in.'}</span>
                  )}
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

/** A column heading that sorts by it; underlined while it's the one in use. */
function SortHead({ label, on, onClick }: { label: string; on: boolean; onClick: () => void }) {
  return (
    <button type="button" onClick={onClick} title={`Sort by ${label.toLowerCase()}`}
      className={`text-left uppercase tracking-wide hover:underline ${on ? 'font-extrabold underline' : ''}`}>
      {label}
    </button>
  );
}

/** One value in a row. Phones have no column headings, so there it carries its own label, and blanks are left out. */
function Cell({ label, hide = false, children }: { label: string; hide?: boolean; children: React.ReactNode }) {
  const empty = hide || !children;
  return (
    <span className={`min-w-0 break-words ${empty ? 'hidden md:block' : 'block'}`}>
      <span className="opacity-60 md:hidden">{label}: </span>
      {empty ? (hide ? null : <span className="opacity-40">—</span>) : children}
    </span>
  );
}
