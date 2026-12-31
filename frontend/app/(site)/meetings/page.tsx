'use client';

import { Suspense, useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { api, type MeetingAssignment, type MeetingRecord, type MyMeetings, type PendingTopic } from '@/src/lib/api';
import { AssignForm, AssignmentRow, EndedRow } from '@/src/components/MeetingAssignments';
import { MeetingRhythm } from '@/src/components/MeetingDue';
import MeetingFields from '@/src/components/MeetingFields';
import ReviewNumbers from '@/src/components/ReviewNumbers';
import HaircutTimes from '@/src/components/HaircutTimes';
import GoalsView, { GoalReminderSwitch, useGoals } from '@/src/components/MeetingGoals';
import { useDialogs } from '@/src/components/Dialogs';
import OwnerMeetingTopics, { TopicsToDiscuss, usePendingTopics } from '@/src/components/MeetingTopics';
import MeetingList, { EmployeeMeetings } from '@/src/components/MeetingList';
import { formatDate, formatDateTime } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { canManageSite, onSchedule } from '@/src/lib/roles';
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

/** "Open meeting", here or on the to-do list, opens this with that person picked. */
function FromLink() {
  return <Meetings employeeId={Number(useSearchParams().get('employee')) || null} />;
}

/**
 * Everything about meetings on one page. Managers and up see who meets with whom, their own people first, and
 * assign managers here; opening one of theirs shows just that meeting. Owners also get topics and everyone's
 * past meetings. Employees see the meeting going on now, their goals, and their past meetings.
 */
function Meetings({ employeeId }: { employeeId: number | null }) {
  const { user } = useUser();
  const router = useRouter();
  const manages = canManageSite(user?.roles);
  const isOwner = user?.roles === 'OWNER';
  const [data, setData] = useState<MyMeetings | null>(null);
  const [record, setRecord] = useState<MeetingRecord | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [assigning, setAssigning] = useState(false);
  const [lookUp, setLookUp] = useState<number | null>(null);
  // Bumped on each check, so the employee's goals reload with everything else.
  const [checks, setChecks] = useState(0);

  const load = useCallback(() => {
    const failed = (e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the meetings');
    api.myMeetings().then(setData).catch(failed);
    if (manages) api.meetingRecord().then(setRecord).catch(failed);
  }, [manages]);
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

  if (!data || (manages && !record)) return <p className="opacity-60">{error ?? 'Loading…'}</p>;

  const opened = data.people.find((p) => p.employeeId === employeeId);
  if (opened) {
    return (
      <div className="mx-auto max-w-3xl space-y-4">
        <Link href="/meetings" className="block w-fit text-sm font-semibold text-[var(--accent-strong)] hover:underline" onClick={() => setNotice(null)}>Back to all meetings</Link>
        <MeetingForm key={opened.employeeId} employee={opened} onChanged={load}
          onDone={(message) => { setNotice(message); load(); router.push('/meetings'); }} />
      </div>
    );
  }

  const isEmployee = onSchedule(user?.roles);
  const mine = new Set(data.people.map((p) => p.id));
  const others = (record?.assignments ?? []).filter((a) => !mine.has(a.id));
  const stuck = others.filter((a) => a.status === 'NEEDS_MANAGER');
  const held = others.filter((a) => a.status !== 'NEEDS_MANAGER');
  const byManager = [...new Map(held.map((a) => [a.managerId, a.managerName]))]
    .map(([id, name]) => ({ id, name, rows: held.filter((a) => a.managerId === id) }))
    .sort((a, b) => a.name.localeCompare(b.name));
  const total = data.people.length + held.length;
  const overdue = [...data.people, ...held].filter((a) => a.status === 'OVERDUE').length;
  const unassigned = record?.employees ?? [];
  const nobodyYet = !!record && total + stuck.length === 0;
  const changed = (r: MeetingRecord, message: string) => { setRecord(r); setNotice(message); load(); };
  const rowProps = { managers: record?.managers ?? [], isOwner, onRecord: changed, onNotesChanged: load };

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-3xl font-extrabold tracking-tight">Meetings</h1>
          {total > 0 && (
            <p className={`mt-1 text-sm font-semibold ${overdue > 0 ? 'text-[var(--danger)]' : 'opacity-70'}`}>
              {overdue > 0 ? `${overdue} overdue` : 'Nothing overdue'}
            </p>
          )}
        </div>
        {!nobodyYet && unassigned.length > 0 && (
          <button type="button" className="btn" onClick={() => { setNotice(null); setAssigning(!assigning); }}>
            {assigning ? 'Close' : 'Assign meetings'}
          </button>
        )}
      </div>

      {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}

      {user && data.withMe?.openSince && <MeetingNow item={data.withMe} refresh={checks} />}

      {record && unassigned.length > 0 && (assigning || nobodyYet) && (
        <AssignForm record={record} onAssigned={(r, message) => { changed(r, message); setAssigning(false); }} />
      )}
      {nobodyYet && unassigned.length === 0 && <p className="card p-5 text-sm opacity-80">No meetings are assigned yet.</p>}

      {stuck.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Needs a new manager</h2>
          <p className="mt-1 text-sm opacity-70">The manager left, or changed roles and can&apos;t meet with them now.</p>
          <ul className="mt-1 divide-y divide-[var(--border)]">
            {stuck.map((a) => <AssignmentRow key={a.id} item={a} showManager {...rowProps} />)}
          </ul>
        </section>
      )}

      {data.people.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">People you meet with</h2>
          <ul className="mt-1 divide-y divide-[var(--border)]">
            {data.people.map((a) => <AssignmentRow key={a.id} item={a} mine {...rowProps} />)}
          </ul>
        </section>
      )}

      {byManager.map((m) => (
        <section key={m.id} className="card p-5">
          <h2 className="text-lg font-extrabold">{m.name} meets with</h2>
          <ul className="mt-1 divide-y divide-[var(--border)]">
            {m.rows.map((a) => <AssignmentRow key={a.id} item={a} {...rowProps} />)}
          </ul>
        </section>
      ))}

      {!nobodyYet && unassigned.length > 0 && (
        <p className="text-sm"><b>No one assigned:</b> {unassigned.map((e) => e.name).join(', ')}</p>
      )}

      {record && record.ended.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Ended meetings</h2>
          <p className="mt-1 text-sm opacity-70">No one meets with them now. Assign meetings again and all of this comes along.</p>
          <ul className="mt-1 divide-y divide-[var(--border)]">
            {record.ended.map((e) => <EndedRow key={e.employeeId} item={e} onChanged={load} />)}
          </ul>
        </section>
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
          <div className="mt-2"><MeetingList meetings={data.meetings} skips={data.skips} mine /></div>
        </section>
      )}

      {isOwner && <OwnerMeetingTopics />}

      {isOwner && record && record.history.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Look up past meetings</h2>
          <p className="mt-1 text-sm opacity-70">Includes people whose meetings ended or who left.</p>
          <select className="input mt-3 cursor-pointer sm:max-w-xs" aria-label="Show meetings for" value={lookUp ?? ''}
            onChange={(e) => setLookUp(e.target.value ? Number(e.target.value) : null)}>
            <option value="">Pick an employee</option>
            {record.history.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
          </select>
          {lookUp && <div className="mt-2"><EmployeeMeetings key={lookUp} employeeId={lookUp}
            employeeName={record.history.find((p) => p.userId === lookUp)?.name ?? ''} onChanged={load} /></div>}
        </section>
      )}
    </div>
  );
}

/** The employee's side of a meeting in progress: the numbers their manager is looking at, and goals as they're set. */
function MeetingNow({ item, refresh }: { item: MeetingAssignment; refresh: number }) {
  return (
    <section className="card space-y-4 border-2 border-[var(--accent)] p-5">
      <div>
        <h2 className="text-lg font-extrabold">Your meeting with {item.managerName}</h2>
        <p className="mt-1 text-sm opacity-70">
          Started {formatDateTime(item.openSince)}. These are the numbers you&apos;re going over. The notes show here once {item.managerName} saves them.
        </p>
      </div>
      <ReviewNumbers employeeId={item.employeeId} employeeName={item.employeeName} mine refresh={refresh} />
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

/**
 * The manager's side of one meeting. It shows their numbers to look over first; Start meeting shows the same
 * numbers to the employee and opens the notes and the goal boxes beside the numbers.
 */
function MeetingForm({ employee, onChanged, onDone }: {
  employee: MeetingAssignment;
  onChanged: () => void;
  /** Saved, or closed without saving; the message is for the list they go back to. */
  onDone: (message: string | null) => void;
}) {
  const { confirm } = useDialogs();
  const [date, setDate] = useState<string | null>(todayIso());
  const [notes, setNotes] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useUnsavedChangesGuard(notes.trim() !== '', {
    title: 'Leave without saving?', message: "The meeting you're writing up hasn't been saved.",
  });
  const pending = usePendingTopics(employee.employeeId);
  // Topics checked off for this person; they leave the list and go into the notes.
  const [checked, setChecked] = useState<number[]>([]);

  function checkOff(t: PendingTopic) {
    setChecked((c) => [...c, t.id]);
    const line = `Discussed: ${t.text}`;
    setNotes((n) => (n.trim() ? `${n.trimEnd()}\n${line}` : line));
  }

  async function start() {
    setBusy(true);
    setError(null);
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
      onDone(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not close the meeting');
    }
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!date) return;
    setBusy(true);
    setError(null);
    try {
      const saved = await api.addMeeting(employee.employeeId, date, notes, checked);
      setNotes('');
      onDone(`Saved. ${saved.employeeName} can see the notes and numbers now.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the meeting');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="card space-y-4 p-5">
      <div>
        <h1 className="text-2xl font-extrabold tracking-tight">Meeting with {employee.employeeName}</h1>
        <MeetingRhythm item={employee} />
      </div>
      {employee.openSince ? (
        <p className="rounded-xl bg-[var(--accent-soft)] px-4 py-3 text-sm">
          <b>Meeting started {formatDateTime(employee.openSince)}.</b> {employee.employeeName} sees these numbers and goals on their Meetings tab now.
          Topics from the owner{pending.length === 0 ? '' : ' below'} and call ins only show here.
        </p>
      ) : (
        <div className="rounded-xl bg-[var(--accent-soft)] px-4 py-3 text-sm">
          <p>Look over the numbers first if you like. When you start, {employee.employeeName} is told and sees them too.</p>
          <button type="button" className="btn mt-3" disabled={busy} onClick={() => void start()}>{busy ? 'Starting…' : 'Start meeting'}</button>
        </div>
      )}
      <TopicsToDiscuss topics={pending.filter((t) => !checked.includes(t.id))} onCheck={employee.openSince ? checkOff : undefined} />
      <ReviewNumbers employeeId={employee.employeeId} employeeName={employee.employeeName} setsGoals={!!employee.openSince} />
      <HaircutTimes employeeId={employee.employeeId} employeeName={employee.employeeName} />
      {employee.openSince && (
        <>
          <MeetingFields employeeName={employee.employeeName} date={date} notes={notes} onDate={setDate} onNotes={setNotes} />
          <div className="flex flex-wrap items-center gap-3">
            <button type="submit" className="btn" disabled={busy || !date || !notes.trim()}>{busy ? 'Saving…' : 'Save meeting'}</button>
            <button type="button" className="btn-ghost" disabled={busy} onClick={() => void close()}>Close without saving</button>
          </div>
        </>
      )}
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
    </form>
  );
}
