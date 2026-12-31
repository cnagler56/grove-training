'use client';

import { Suspense, useCallback, useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { api, type MeetingAssignment, type MyMeetings, type PendingTopic } from '@/src/lib/api';
import MeetingDue, { MeetingRhythm } from '@/src/components/MeetingDue';
import MeetingFields from '@/src/components/MeetingFields';
import ReviewNumbers from '@/src/components/ReviewNumbers';
import HaircutTimes from '@/src/components/HaircutTimes';
import GoalsView, { GoalEditor, GoalReminderSwitch, useGoals } from '@/src/components/MeetingGoals';
import { useDialogs } from '@/src/components/Dialogs';
import { TopicsToDiscuss, usePendingTopics } from '@/src/components/MeetingTopics';
import MeetingList, { EmployeeMeetings } from '@/src/components/MeetingList';
import { formatDate, formatDateTime } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { assignsMeetings, canManageSite, onSchedule } from '@/src/lib/roles';
import { todayIso } from '@/src/lib/schedule';
import { useUser } from '@/src/lib/UserContext';

export default function MeetingsPage() {
  // useSearchParams needs a Suspense boundary in the app router.
  return (
    <Suspense fallback={<p className="opacity-60">Loading…</p>}>
      <FromLink />
    </Suspense>
  );
}

/** How often an employee's open page checks whether their meeting started, or a goal was added. */
const CHECK_MS = 15_000;

/** "Open meeting" on the to-do list opens this with that person picked, even if it's already open. */
function FromLink() {
  const preset = Number(useSearchParams().get('employee')) || null;
  return <Meetings key={preset} preset={preset} />;
}

/**
 * For managers: who they're assigned to meet with, when it's due, and the meeting itself:
 * numbers, goals, and notes. For employees: the meeting going on now, their goals, and
 * past meetings.
 */
function Meetings({ preset }: { preset: number | null }) {
  const { user } = useUser();
  const [data, setData] = useState<MyMeetings | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [employeeId, setEmployeeId] = useState<number | null>(preset);
  // Bumped on each check, so the employee's goals reload with everything else.
  const [checks, setChecks] = useState(0);
  // Bumped when a meeting is recorded, so an open list of past meetings reloads.
  const [saves, setSaves] = useState(0);
  const formRef = useRef<HTMLDivElement>(null);

  const load = useCallback(() => {
    api.myMeetings().then(setData).catch((e) => setError(e instanceof Error ? e.message : 'Could not load your meetings'));
  }, []);
  useEffect(load, [load]);

  // The employee may have this open while the manager starts the meeting and adds goals.
  const hasManager = !!data?.withMe;
  useEffect(() => {
    if (!hasManager) return;
    const check = () => {
      if (document.visibilityState !== 'visible') return;
      load();
      setChecks((n) => n + 1);
    };
    const timer = setInterval(check, CHECK_MS);
    document.addEventListener('visibilitychange', check);
    return () => { clearInterval(timer); document.removeEventListener('visibilitychange', check); };
  }, [hasManager, load]);

  // Coming from the to-do list, go straight to the form.
  const loaded = data !== null;
  useEffect(() => {
    if (loaded && preset) formRef.current?.scrollIntoView({ block: 'start' });
  }, [loaded, preset]);

  if (!data) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const isEmployee = onSchedule(user?.roles);

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <h1 className="text-3xl font-extrabold tracking-tight">Meetings</h1>

      {user && data.withMe?.openSince && <MeetingNow item={data.withMe} />}

      {data.people.length > 0 && (
        <>
          <section className="card p-5">
            <h2 className="text-lg font-extrabold">People you meet with</h2>
            <ul className="mt-1 divide-y divide-[var(--border)]">
              {data.people.map((p) => (
                <PersonRow key={`${p.id}-${saves}`} item={p} onChanged={load} onOpen={() => {
                  setEmployeeId(p.employeeId);
                  formRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
                }} />
              ))}
            </ul>
          </section>

          <div ref={formRef} className="scroll-mt-4">
            <MeetingForm people={data.people} employeeId={employeeId} onEmployee={setEmployeeId}
              onChanged={load} onSaved={() => { setSaves(saves + 1); load(); }} />
          </div>
        </>
      )}

      {isEmployee && user && <MyGoals userId={user.userId} refresh={checks} />}

      {isEmployee && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Your meetings</h2>
          {data.withMe && (
            <p className="mt-1 text-sm">
              {data.withMe.managerName} meets with you {data.withMe.frequency === 'WEEKLY' ? 'weekly' : 'monthly'}.
              {(data.withMe.status === 'UPCOMING' || data.withMe.status === 'DUE_TODAY')
                && ` Your next meeting is by ${formatDate(data.withMe.nextDue, false)}.`}
            </p>
          )}
          <p className="mt-1 text-xs opacity-60">
            Other employees can&apos;t see these. Only you, owners, and the manager who meets with you can.
          </p>
          <div className="mt-2"><MeetingList meetings={data.meetings} mine /></div>
        </section>
      )}

      {!isEmployee && data.people.length === 0 && (
        <p className="card p-5 text-sm opacity-80">No one is assigned to meet with you.</p>
      )}

      {canManageSite(user?.roles) && (
        <p className="text-sm">
          <Link href="/meetings/record" className="font-semibold text-[var(--accent-strong)] hover:underline">
            {assignsMeetings(user?.roles) ? <>Assign managers and see everyone&apos;s meetings</> : 'See who is meeting with whom'}
          </Link>
        </p>
      )}
    </div>
  );
}

/** The employee's side of a meeting in progress: the numbers their manager is looking at. */
function MeetingNow({ item }: { item: MeetingAssignment }) {
  return (
    <section className="card space-y-4 border-2 border-[var(--accent)] p-5">
      <div>
        <h2 className="text-lg font-extrabold">Your meeting with {item.managerName}</h2>
        <p className="mt-1 text-sm opacity-70">
          Started {formatDateTime(item.openSince)}. These are the numbers you&apos;re going over. The notes show here once {item.managerName} saves them.
        </p>
      </div>
      <ReviewNumbers employeeId={item.employeeId} employeeName={item.employeeName} mine />
      <HaircutTimes employeeId={item.employeeId} employeeName={item.employeeName} mine />
    </section>
  );
}

/** The employee's goals from their meetings, and the switch for reminders about them. */
function MyGoals({ userId, refresh }: { userId: number; refresh: number }) {
  const { goals, error } = useGoals(userId, refresh);
  return (
    <section className="card p-5">
      <h2 className="text-lg font-extrabold">Your goals</h2>
      {goals ? <GoalsView list={goals} empty="No goals right now. You and your manager can set them in a meeting." />
        : <p className={`mt-1 text-sm ${error ? 'text-[var(--danger)]' : 'opacity-60'}`}>{error ?? 'Loading…'}</p>}
      <GoalReminderSwitch />
    </section>
  );
}

function PersonRow({ item, onOpen, onChanged }: { item: MeetingAssignment; onOpen: () => void; onChanged: () => void }) {
  const [open, setOpen] = useState(false);
  return (
    <li className="py-3 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="min-w-0">
          <span className="block break-words font-semibold">{item.employeeName}</span>
          <MeetingDue item={item} />
          <MeetingRhythm item={item} />
          {item.openSince && <span className="block text-xs font-bold text-[var(--accent-strong)]">Meeting in progress, not saved yet</span>}
        </div>
        <div className="flex shrink-0 items-center gap-2">
          {item.lastMeeting && (
            <button type="button" className="btn-ghost" aria-expanded={open} onClick={() => setOpen(!open)}>
              {open ? 'Hide past meetings' : 'Past meetings'}
            </button>
          )}
          <button type="button" className="btn-ghost" onClick={onOpen}>{item.openSince ? 'Continue meeting' : 'Open meeting'}</button>
        </div>
      </div>
      {open && (
        <div className="mt-3 rounded-xl border border-[var(--border)] px-4 py-2">
          <EmployeeMeetings employeeId={item.employeeId} onChanged={onChanged} />
        </div>
      )}
    </li>
  );
}

/**
 * The manager's side. Picking someone shows their numbers to look over first; Start meeting shows the same
 * numbers to the employee and opens goals and notes.
 */
function MeetingForm({ people, employeeId, onEmployee, onChanged, onSaved }: {
  people: MeetingAssignment[];
  employeeId: number | null;
  onEmployee: (id: number | null) => void;
  onChanged: () => void;
  onSaved: () => void;
}) {
  const { confirm } = useDialogs();
  const [date, setDate] = useState<string | null>(todayIso());
  const [notes, setNotes] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  useUnsavedChangesGuard(notes.trim() !== '', {
    title: 'Leave without saving?', message: "The meeting you're writing up hasn't been saved.",
  });
  const employee = people.find((p) => p.employeeId === employeeId);
  const pending = usePendingTopics(employee?.employeeId ?? null);
  // Topics checked off for this person; they leave the list and go into the notes.
  const [checked, setChecked] = useState<number[]>([]);
  const [checkedFor, setCheckedFor] = useState<number | null>(null);
  if (checkedFor !== (employee?.employeeId ?? null)) {
    setCheckedFor(employee?.employeeId ?? null);
    setChecked([]);
  }

  function checkOff(t: PendingTopic) {
    setChecked((c) => [...c, t.id]);
    const line = `Discussed: ${t.text}`;
    setNotes((n) => (n.trim() ? `${n.trimEnd()}\n${line}` : line));
  }

  async function start() {
    if (!employee) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await api.startMeeting(employee.employeeId);
      onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start the meeting');
    } finally {
      setBusy(false);
    }
  }

  async function close() {
    if (!employee) return;
    if (!(await confirm({
      title: 'Close this meeting without saving?',
      message: `${notes.trim() ? 'Your notes will be lost, and ' : ''}${employee.employeeName} won't see the numbers anymore. Goals you set stay.`,
      confirmLabel: 'Close meeting',
      danger: true,
    }))) return;
    setError(null);
    try {
      await api.closeMeeting(employee.employeeId);
      setNotes('');
      setChecked([]);
      onEmployee(null);
      onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not close the meeting');
    }
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!employee || !date) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const saved = await api.addMeeting(employee.employeeId, date, notes, checked);
      setNotice(`Saved. ${saved.employeeName} can see the notes and numbers now.`);
      onEmployee(null);
      setDate(todayIso());
      setNotes('');
      onSaved();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the meeting');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="card space-y-4 p-5">
      <h2 className="text-lg font-extrabold">Hold a meeting</h2>
      <label className="block text-sm sm:max-w-xs">
        <span className="mb-1 block font-semibold opacity-80">Employee</span>
        <select className="input cursor-pointer" required value={employee?.employeeId ?? ''}
          onChange={(e) => { setNotice(null); onEmployee(e.target.value ? Number(e.target.value) : null); }}>
          <option value="">Pick an employee</option>
          {people.map((p) => <option key={p.employeeId} value={p.employeeId}>{p.employeeName}</option>)}
        </select>
      </label>
      {employee && (employee.openSince ? (
        <p className="rounded-xl bg-[var(--accent-soft)] px-4 py-3 text-sm">
          <b>Meeting started {formatDateTime(employee.openSince)}.</b> {employee.employeeName} sees these numbers and goals on their Meetings tab now.
          Topics from the owner{pending.length === 0 ? '' : ' below'} and call ins only show here.
        </p>
      ) : (
        <div className="rounded-xl bg-[var(--accent-soft)] px-4 py-3 text-sm">
          <p>Look over the numbers first if you like. When you start, {employee.employeeName} is told and sees them too.</p>
          <button type="button" className="btn mt-3" disabled={busy} onClick={() => void start()}>{busy ? 'Starting…' : 'Start meeting'}</button>
        </div>
      ))}
      {employee && <TopicsToDiscuss topics={pending.filter((t) => !checked.includes(t.id))} onCheck={employee.openSince ? checkOff : undefined} />}
      {employee && <ReviewNumbers key={employee.employeeId} employeeId={employee.employeeId} employeeName={employee.employeeName} />}
      {employee && <HaircutTimes key={`cuts-${employee.employeeId}`} employeeId={employee.employeeId} employeeName={employee.employeeName} />}
      {employee?.openSince && (
        <>
          <GoalEditor key={`goals-${employee.employeeId}`} employeeId={employee.employeeId} employeeName={employee.employeeName} />
          <MeetingFields employeeName={employee.employeeName} date={date} notes={notes} onDate={setDate} onNotes={setNotes} />
          <div className="flex flex-wrap items-center gap-3">
            <button type="submit" className="btn" disabled={busy || !date || !notes.trim()}>{busy ? 'Saving…' : 'Save meeting'}</button>
            <button type="button" className="btn-ghost" disabled={busy} onClick={() => void close()}>Close without saving</button>
          </div>
        </>
      )}
      {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
    </form>
  );
}
