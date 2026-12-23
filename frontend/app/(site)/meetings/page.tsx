'use client';

import { Suspense, useCallback, useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { api, type MeetingAssignment, type MyMeetings, type PendingTopic } from '@/src/lib/api';
import MeetingDue, { MeetingRhythm } from '@/src/components/MeetingDue';
import MeetingFields from '@/src/components/MeetingFields';
import ReviewNumbers from '@/src/components/ReviewNumbers';
import HaircutTimes from '@/src/components/HaircutTimes';
import { TopicsToDiscuss, usePendingTopics } from '@/src/components/MeetingTopics';
import MeetingList, { EmployeeMeetings } from '@/src/components/MeetingList';
import { formatDate } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { assignsMeetings, onSchedule } from '@/src/lib/roles';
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

/** "Record meeting" on the to-do list opens this with that person picked, even if it's already open. */
function FromLink() {
  const preset = Number(useSearchParams().get('employee')) || null;
  return <Meetings key={preset} preset={preset} />;
}

/**
 * For managers: who they're assigned to meet with, when it's due, and the form to
 * record a meeting. For employees: their own meetings and the notes from each.
 */
function Meetings({ preset }: { preset: number | null }) {
  const { user } = useUser();
  const [data, setData] = useState<MyMeetings | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [employeeId, setEmployeeId] = useState<number | null>(preset);
  // Bumped when a meeting is recorded, so an open list of past meetings reloads.
  const [saves, setSaves] = useState(0);
  const formRef = useRef<HTMLDivElement>(null);

  const load = useCallback(() => {
    api.myMeetings().then(setData).catch((e) => setError(e instanceof Error ? e.message : 'Could not load your meetings'));
  }, []);
  useEffect(load, [load]);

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

      {data.people.length > 0 && (
        <>
          <section className="card p-5">
            <h2 className="text-lg font-extrabold">People you meet with</h2>
            <ul className="mt-1 divide-y divide-[var(--border)]">
              {data.people.map((p) => (
                <PersonRow key={`${p.id}-${saves}`} item={p} onChanged={load} onRecord={() => {
                  setEmployeeId(p.employeeId);
                  formRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
                }} />
              ))}
            </ul>
          </section>

          <div ref={formRef} className="scroll-mt-4">
            <RecordForm people={data.people} employeeId={employeeId} onEmployee={setEmployeeId}
              onSaved={() => { setSaves(saves + 1); load(); }} />
          </div>
        </>
      )}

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
          <div className="mt-2"><MeetingList meetings={data.meetings} /></div>
        </section>
      )}

      {!isEmployee && data.people.length === 0 && (
        <p className="card p-5 text-sm opacity-80">No one is assigned to meet with you.</p>
      )}

      {assignsMeetings(user?.roles) && (
        <p className="text-sm">
          <Link href="/meetings/record" className="font-semibold text-[var(--accent-strong)] hover:underline">
            Assign managers and see everyone&apos;s meetings
          </Link>
        </p>
      )}
    </div>
  );
}

function PersonRow({ item, onRecord, onChanged }: { item: MeetingAssignment; onRecord: () => void; onChanged: () => void }) {
  const [open, setOpen] = useState(false);
  return (
    <li className="py-3 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="min-w-0">
          <span className="block break-words font-semibold">{item.employeeName}</span>
          <MeetingDue item={item} />
          <MeetingRhythm item={item} />
        </div>
        <div className="flex shrink-0 items-center gap-2">
          {item.lastMeeting && (
            <button type="button" className="btn-ghost" aria-expanded={open} onClick={() => setOpen(!open)}>
              {open ? 'Hide past meetings' : 'Past meetings'}
            </button>
          )}
          <button type="button" className="btn-ghost" onClick={onRecord}>Record meeting</button>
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

function RecordForm({ people, employeeId, onEmployee, onSaved }: {
  people: MeetingAssignment[];
  employeeId: number | null;
  onEmployee: (id: number | null) => void;
  onSaved: () => void;
}) {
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

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!employee || !date) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const saved = await api.addMeeting(employee.employeeId, date, notes, checked);
      setNotice(`Saved. ${saved.employeeName} can see the notes now.`);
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
      <h2 className="text-lg font-extrabold">Record a meeting</h2>
      <label className="block text-sm sm:max-w-xs">
        <span className="mb-1 block font-semibold opacity-80">Employee</span>
        <select className="input cursor-pointer" required value={employee?.employeeId ?? ''}
          onChange={(e) => { setNotice(null); onEmployee(e.target.value ? Number(e.target.value) : null); }}>
          <option value="">Pick an employee</option>
          {people.map((p) => <option key={p.employeeId} value={p.employeeId}>{p.employeeName}</option>)}
        </select>
      </label>
      {employee && <TopicsToDiscuss topics={pending.filter((t) => !checked.includes(t.id))} onCheck={checkOff} />}
      {employee && <ReviewNumbers key={employee.employeeId} employeeId={employee.employeeId} employeeName={employee.employeeName} />}
      {employee && <HaircutTimes key={`cuts-${employee.employeeId}`} employeeId={employee.employeeId} employeeName={employee.employeeName} />}
      <MeetingFields employeeName={employee?.employeeName ?? ''} date={date} notes={notes} onDate={setDate} onNotes={setNotes} />
      <div className="flex flex-wrap items-center gap-3">
        <button type="submit" className="btn" disabled={busy || !employee || !date || !notes.trim()}>{busy ? 'Saving…' : 'Save meeting'}</button>
        {notice && <span className="text-sm font-semibold text-[var(--success)]">{notice}</span>}
      </div>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
    </form>
  );
}
