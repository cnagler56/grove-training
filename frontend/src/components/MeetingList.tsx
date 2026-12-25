'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type Meeting, type MeetingNumbers } from '@/src/lib/api';
import { formatDate } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { useDialogs } from './Dialogs';
import { HaircutTimesTable } from './HaircutTimes';
import MeetingFields from './MeetingFields';
import GoalsView, { useGoals } from './MeetingGoals';
import { ReviewNumbersTable } from './ReviewNumbers';

const FIRST_SHOWN = 5;

/** Fetches and shows one employee's goals and meetings, for the manager who meets with them and for owners. */
export function EmployeeMeetings({ employeeId, onChanged }: { employeeId: number; onChanged: () => void }) {
  const [meetings, setMeetings] = useState<Meeting[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    api.employeeMeetings(employeeId).then(setMeetings)
      .catch((e) => setError(e instanceof Error ? e.message : 'Could not load the meetings'));
  }, [employeeId]);
  useEffect(load, [load]);

  const { goals } = useGoals(employeeId);

  if (error) return <p className="text-sm text-[var(--danger)]">{error}</p>;
  if (!meetings) return <p className="text-sm opacity-60">Loading…</p>;
  return (
    <>
      {goals && goals.goals.length > 0 && (
        <div className="border-b border-[var(--border)] py-2">
          <h3 className="text-sm font-extrabold">Goals</h3>
          <GoalsView list={goals} empty="No current goals." />
        </div>
      )}
      <MeetingList meetings={meetings} onChanged={() => { load(); onChanged(); }} />
    </>
  );
}

/** Meetings with their notes, newest first. Only the latest few until you ask for the rest. */
export default function MeetingList({ meetings, onChanged, mine = false }: { meetings: Meeting[]; onChanged?: () => void; mine?: boolean }) {
  const [all, setAll] = useState(false);
  if (meetings.length === 0) return <p className="text-sm opacity-60">No meetings yet.</p>;
  const shown = all ? meetings : meetings.slice(0, FIRST_SHOWN);
  return (
    <>
      <ul className="divide-y divide-[var(--border)]">
        {shown.map((m) => <MeetingItem key={m.id} meeting={m} onChanged={onChanged} mine={mine} />)}
      </ul>
      {shown.length < meetings.length && (
        <button type="button" className="mt-2 text-sm font-bold text-[var(--accent-strong)] hover:underline" onClick={() => setAll(true)}>
          Show all {meetings.length} meetings
        </button>
      )}
    </>
  );
}

/** The numbers they went over in a meeting, fetched when opened. */
function PastNumbers({ meeting: m, mine }: { meeting: Meeting; mine: boolean }) {
  const [data, setData] = useState<MeetingNumbers | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    api.meetingNumbers(m.id).then(setData).catch((e) => setError(e instanceof Error ? e.message : 'Could not load the numbers'));
  }, [m.id]);
  if (error) return <p className="mt-2 text-[var(--danger)]">{error}</p>;
  if (!data) return <p className="mt-2 opacity-60">Loading…</p>;
  return (
    <div className="mt-3 space-y-3">
      <ReviewNumbersTable data={data.numbers} employeeName={m.employeeName} mine={mine} past />
      {data.haircuts && <HaircutTimesTable data={data.haircuts} employeeName={m.employeeName} mine={mine} />}
    </div>
  );
}

function MeetingItem({ meeting: m, onChanged, mine }: { meeting: Meeting; onChanged?: () => void; mine: boolean }) {
  const dialogs = useDialogs();
  const [editing, setEditing] = useState(false);
  const [numbers, setNumbers] = useState(false);
  const [date, setDate] = useState<string | null>(m.date);
  const [notes, setNotes] = useState(m.notes);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useUnsavedChangesGuard(editing && (notes !== m.notes || date !== m.date));

  function startEditing() {
    setDate(m.date);
    setNotes(m.notes);
    setError(null);
    setEditing(true);
  }

  async function save(e: React.FormEvent) {
    e.preventDefault();
    if (!date) { setError('Pick the day you met'); return; }
    setBusy(true);
    setError(null);
    try {
      await api.updateMeeting(m.id, date, notes);
      setEditing(false);
      onChanged?.();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save that');
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!(await dialogs.confirm({
      title: 'Delete this meeting?',
      message: `${m.employeeName}'s meeting on ${formatDate(m.date)} and its notes will be gone for everyone. This can't be undone.`,
      confirmLabel: 'Delete meeting',
      danger: true,
    }))) return;
    setError(null);
    try {
      await api.deleteMeeting(m.id);
      onChanged?.();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not delete it');
    }
  }

  if (editing) {
    return (
      <li className="py-3">
        <form onSubmit={save} className="space-y-3">
          <MeetingFields employeeName={m.employeeName} date={date} notes={notes} onDate={setDate} onNotes={setNotes} />
          <div className="flex gap-2">
            <button type="submit" className="btn" disabled={busy || !date || !notes.trim()}>{busy ? 'Saving…' : 'Save changes'}</button>
            <button type="button" className="btn-ghost" onClick={() => setEditing(false)}>Cancel</button>
          </div>
          {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
        </form>
      </li>
    );
  }

  return (
    <li className="py-3 text-sm">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <div className="font-bold">{formatDate(m.date)}</div>
          <div className="text-xs opacity-60">
            With {m.managerName}{m.editedAt ? `, edited ${formatDate(m.editedAt)}` : ''}
          </div>
        </div>
        <div className="flex shrink-0 gap-3 text-xs font-bold">
          {m.canEdit && <button type="button" className="text-[var(--accent-strong)] hover:underline" onClick={startEditing}>Edit</button>}
          {m.canDelete && <button type="button" className="text-[var(--danger)] hover:underline" onClick={() => void remove()}>Delete</button>}
        </div>
      </div>
      <p className="mt-1.5 whitespace-pre-wrap break-words">{m.notes}</p>
      <button type="button" className="mt-1.5 py-1 text-xs font-bold text-[var(--accent-strong)] hover:underline" aria-expanded={numbers}
        onClick={() => setNumbers(!numbers)}>
        {numbers ? 'Hide the numbers' : 'Numbers from this meeting'}
      </button>
      {numbers && <PastNumbers meeting={m} mine={mine} />}
      {error && <p className="mt-1 text-[var(--danger)]">{error}</p>}
    </li>
  );
}
