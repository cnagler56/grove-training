'use client';

import { useState } from 'react';
import Link from 'next/link';
import { api, type EndedMeetings, type MeetingAssignment, type MeetingFrequency, type MeetingRecord, type Person } from '@/src/lib/api';
import DateField from '@/src/components/DateField';
import { useDialogs } from '@/src/components/Dialogs';
import MeetingDue, { MeetingRhythm } from '@/src/components/MeetingDue';
import { EmployeeMeetings } from '@/src/components/MeetingList';
import { formatDate } from '@/src/lib/format';
import { canManage } from '@/src/lib/roles';

function FrequencySelect({ value, onChange }: { value: MeetingFrequency; onChange: (f: MeetingFrequency) => void }) {
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-semibold opacity-80">How often</span>
      <select className="input cursor-pointer" value={value} onChange={(e) => onChange(e.target.value as MeetingFrequency)}>
        <option value="WEEKLY">Weekly</option>
        <option value="MONTHLY">Monthly</option>
      </select>
    </label>
  );
}

function ManagerSelect({ managers, value, onChange }: { managers: Person[]; value: number | null; onChange: (id: number | null) => void }) {
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-semibold opacity-80">Manager</span>
      <select className="input cursor-pointer" required value={value ?? ''}
        onChange={(e) => onChange(e.target.value ? Number(e.target.value) : null)}>
        <option value="">Pick a manager</option>
        {managers.map((m) => <option key={m.userId} value={m.userId}>{m.name}</option>)}
      </select>
    </label>
  );
}

/** Pick a manager, then who they'll meet with, and how often. */
export function AssignForm({ record, onAssigned }: { record: MeetingRecord; onAssigned: (r: MeetingRecord, message: string) => void }) {
  const [managerId, setManagerId] = useState<number | null>(null);
  const [picked, setPicked] = useState<number[]>([]);
  const [frequency, setFrequency] = useState<MeetingFrequency>('WEEKLY');
  const [firstDue, setFirstDue] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const manager = record.managers.find((m) => m.userId === managerId);
  // Only people ranked below the manager.
  const choices = manager ? record.employees.filter((e) => e.userId !== manager.userId && canManage(manager.role, e.role)) : [];

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!manager) return;
    setBusy(true);
    setError(null);
    try {
      const r = await api.assignMeetings(manager.userId, picked, frequency, firstDue);
      const names = choices.filter((c) => picked.includes(c.userId)).map((c) => c.name).join(', ');
      onAssigned(r, `${manager.name} will meet ${frequency === 'WEEKLY' ? 'weekly' : 'monthly'} with ${names}.`);
      setManagerId(null);
      setPicked([]);
      setFirstDue(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not assign that');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="card space-y-4 p-5">
      <h2 className="text-lg font-extrabold">Assign meetings</h2>
      <div className="grid gap-3 sm:grid-cols-3">
        <ManagerSelect managers={record.managers} value={managerId} onChange={(id) => { setManagerId(id); setPicked([]); }} />
        <FrequencySelect value={frequency} onChange={setFrequency} />
        <DateField label="First meeting due by" value={firstDue} onChange={setFirstDue}
          hint={`Blank means a ${frequency === 'WEEKLY' ? 'week' : 'month'} from today.`} />
      </div>
      {manager && (
        <fieldset className="text-sm">
          <legend className="mb-1 font-semibold opacity-80">Meets with</legend>
          {choices.length === 0 ? (
            <p className="opacity-60">Everyone {manager.name} could meet with already has someone.</p>
          ) : (
            <div className="grid gap-x-4 sm:grid-cols-2">
              {choices.map((p) => (
                <label key={p.userId} className="flex cursor-pointer items-center gap-2 py-1.5">
                  <input type="checkbox" className="h-5 w-5 shrink-0 accent-[var(--accent)]" checked={picked.includes(p.userId)}
                    onChange={() => setPicked(picked.includes(p.userId) ? picked.filter((i) => i !== p.userId) : [...picked, p.userId])} />
                  <span className="min-w-0 break-words font-semibold">{p.name}</span>
                </label>
              ))}
            </div>
          )}
        </fieldset>
      )}
      <button type="submit" className="btn" disabled={busy || !manager || picked.length === 0}>{busy ? 'Assigning…' : 'Assign'}</button>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
    </form>
  );
}

/**
 * One person someone meets with. `mine`: the viewer holds it, so they can open the meeting. Past meetings are for
 * whoever holds them and owners; the server enforces it.
 */
export function AssignmentRow({ item, managers, mine = false, isOwner, showManager = false, onRecord, onNotesChanged }: {
  item: MeetingAssignment;
  managers: Person[];
  mine?: boolean;
  isOwner: boolean;
  showManager?: boolean;
  onRecord: (r: MeetingRecord, message: string) => void;
  onNotesChanged: () => void;
}) {
  const dialogs = useDialogs();
  const [open, setOpen] = useState<'notes' | 'change' | 'skip' | null>(null);
  const [error, setError] = useState<string | null>(null);

  const seesPast = (mine || isOwner) && item.history;

  async function end() {
    setError(null);
    if (item.openSince) {
      setError('This meeting has started and isn\'t saved. Save it, or close it without saving, before ending these meetings.');
      return;
    }
    if (item.goals > 0) {
      const some = item.goals === 1 ? 'a goal' : `${item.goals} goals`;
      setError(`${item.employeeName} still has ${some} running. ${seesPast ? 'Stop' : `${item.managerName} or an owner has to stop`} ${item.goals === 1 ? 'it' : 'them'}${seesPast ? ' below' : ''} before ending these meetings.`);
      if (seesPast) setOpen('notes');
      return;
    }
    if (!(await dialogs.confirm({
      title: `End ${item.employeeName}'s meetings?`,
      message: `This only stops the ${item.frequency === 'WEEKLY' ? 'weekly' : 'monthly'} meetings. Past meetings are kept, and show again if you assign meetings with ${item.employeeName} later.`,
      confirmLabel: 'End meetings',
      danger: true,
    }))) return;
    try {
      onRecord(await api.endMeetingAssignment(item.id), `${item.employeeName}'s meetings ended.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not end it');
    }
  }

  const link = 'hover:underline';
  return (
    <li className="py-3 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="min-w-0">
          <span className="block break-words font-semibold">{item.employeeName}</span>
          {showManager ? <span className="block text-xs opacity-60">Was assigned to {item.managerName}</span> : <MeetingDue item={item} />}
          <MeetingRhythm item={item} />
          {mine && item.openSince && <span className="block text-xs font-bold text-[var(--accent-strong)]">Meeting in progress, not saved yet</span>}
        </div>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-2 font-bold text-[var(--accent-strong)]">
          {seesPast && (
            <button type="button" className={link} aria-expanded={open === 'notes'} onClick={() => setOpen(open === 'notes' ? null : 'notes')}>
              {open === 'notes' ? 'Hide past meetings' : 'Past meetings'}
            </button>
          )}
          {mine && !item.openSince && item.status !== 'ON_LEAVE' && (
            <button type="button" className={link} aria-expanded={open === 'skip'} onClick={() => setOpen(open === 'skip' ? null : 'skip')}>Skip</button>
          )}
          {item.canChange && (
            <>
              <button type="button" className={link} aria-expanded={open === 'change'} onClick={() => setOpen(open === 'change' ? null : 'change')}>
                Change
              </button>
              <button type="button" className={`${link} text-[var(--danger)]`} onClick={() => void end()}>End</button>
            </>
          )}
          {mine && (
            <Link href={`/meetings?employee=${item.employeeId}`} className="btn-ghost">{item.openSince ? 'Continue meeting' : 'Open meeting'}</Link>
          )}
        </div>
      </div>
      {error && <p className="mt-1 text-[var(--danger)]">{error}</p>}
      {open === 'notes' && (
        <div className="mt-3 rounded-xl border border-[var(--border)] px-4 py-2">
          <EmployeeMeetings employeeId={item.employeeId} employeeName={item.employeeName} onChanged={() => { setError(null); onNotesChanged(); }} />
        </div>
      )}
      {open === 'skip' && <SkipForm item={item} onCancel={() => setOpen(null)} onSkipped={() => { setOpen(null); onNotesChanged(); }} />}
      {open === 'change' && (
        <ChangeForm item={item} managers={managers} onCancel={() => setOpen(null)}
          onSaved={(r) => { setOpen(null); onRecord(r, `${item.employeeName}'s meetings updated.`); }} />
      )}
    </li>
  );
}

/** Skipping needs a reason, which stays with their past meetings. */
function SkipForm({ item, onSkipped, onCancel }: { item: MeetingAssignment; onSkipped: () => void; onCancel: () => void }) {
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.skipMeeting(item.employeeId, reason);
      onSkipped();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not skip it');
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="mt-3 space-y-3 rounded-xl border border-[var(--border)] p-4">
      <label className="block text-sm">
        <span className="mb-1 block font-semibold opacity-80">Why skip the meeting due {formatDate(item.nextDue, false)}?</span>
        <input className="input" maxLength={500} required value={reason} onChange={(e) => setReason(e.target.value)} />
        <span className="mt-1 block text-xs opacity-60">
          Kept with their past meetings, where {item.employeeName} and owners can see it. The next one will be due a {item.frequency === 'WEEKLY' ? 'week' : 'month'} {item.status === 'OVERDUE' ? 'from today' : 'later'}.
        </span>
      </label>
      <div className="flex gap-2">
        <button type="submit" className="btn" disabled={busy || !reason.trim()}>{busy ? 'Saving…' : 'Skip meeting'}</button>
        <button type="button" className="btn-ghost" onClick={onCancel}>Cancel</button>
      </div>
      {error && <p className="text-[var(--danger)]">{error}</p>}
    </form>
  );
}

/** Someone whose meetings ended: what's on file, and any goals left running, to stop. */
export function EndedRow({ item, onChanged }: { item: EndedMeetings; onChanged: () => void }) {
  const [open, setOpen] = useState(false);
  return (
    <li className="py-3 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="min-w-0">
          <span className="block break-words font-semibold">{item.employeeName}</span>
          {item.goals > 0 && (
            <span className="block text-xs font-semibold text-[var(--danger)]">{item.goals === 1 ? '1 goal' : `${item.goals} goals`} still running</span>
          )}
          <span className="block text-xs opacity-60">
            {item.frequency === 'WEEKLY' ? 'Weekly' : 'Monthly'} with {item.managerName}, ended {formatDate(item.endedOn, false)}
          </span>
        </div>
        <button type="button" className="font-bold text-[var(--accent-strong)] hover:underline" aria-expanded={open} onClick={() => setOpen(!open)}>
          {open ? 'Hide past meetings' : item.goals > 0 ? 'Past meetings and goals' : 'Past meetings'}
        </button>
      </div>
      {open && (
        <div className="mt-3 rounded-xl border border-[var(--border)] px-4 py-2">
          <EmployeeMeetings employeeId={item.employeeId} employeeName={item.employeeName} onChanged={onChanged} />
        </div>
      )}
    </li>
  );
}

function ChangeForm({ item, managers, onSaved, onCancel }: {
  item: MeetingAssignment;
  managers: Person[];
  onSaved: (r: MeetingRecord) => void;
  onCancel: () => void;
}) {
  // Someone who left isn't in the list, so it starts blank and a new manager has to be picked.
  const [managerId, setManagerId] = useState<number | null>(
    item.status !== 'NEEDS_MANAGER' && managers.some((m) => m.userId === item.managerId) ? item.managerId : null);
  const [frequency, setFrequency] = useState(item.frequency);
  const [firstDue, setFirstDue] = useState<string | null>(item.nextDue);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!managerId) return;
    setBusy(true);
    setError(null);
    try {
      onSaved(await api.changeMeetingAssignment(item.id, managerId, frequency, item.started ? null : firstDue));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save that');
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="mt-3 space-y-3 rounded-xl border border-[var(--border)] p-4">
      <div className="grid gap-3 sm:grid-cols-3">
        <ManagerSelect managers={managers.filter((m) => m.userId !== item.employeeId)} value={managerId} onChange={setManagerId} />
        <FrequencySelect value={frequency} onChange={setFrequency} />
        {!item.started && <DateField label="First meeting due by" value={firstDue} onChange={setFirstDue} />}
      </div>
      <div className="flex gap-2">
        <button type="submit" className="btn" disabled={busy || !managerId}>{busy ? 'Saving…' : 'Save'}</button>
        <button type="button" className="btn-ghost" onClick={onCancel}>Cancel</button>
      </div>
      {error && <p className="text-[var(--danger)]">{error}</p>}
    </form>
  );
}
