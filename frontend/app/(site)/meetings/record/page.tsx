'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type MeetingAssignment, type MeetingFrequency, type MeetingRecord, type Person } from '@/src/lib/api';
import DateField from '@/src/components/DateField';
import { useDialogs } from '@/src/components/Dialogs';
import MeetingDue, { MeetingRhythm } from '@/src/components/MeetingDue';
import { EmployeeMeetings } from '@/src/components/MeetingList';
import OwnerMeetingTopics from '@/src/components/MeetingTopics';
import { canManage } from '@/src/lib/roles';
import { useUser } from '@/src/lib/UserContext';

/**
 * Who is meeting with whom, grouped by manager: the last meeting, and what's due or
 * overdue. Owners and general managers assign managers here. Only owners can open
 * everyone's notes; the server enforces all of it.
 */
export default function MeetingRecordPage() {
  const { user } = useUser();
  const isOwner = user?.roles === 'OWNER';
  const [record, setRecord] = useState<MeetingRecord | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [assigning, setAssigning] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [lookUp, setLookUp] = useState<number | null>(null);

  const load = useCallback(() => {
    api.meetingRecord().then(setRecord).catch((e) => setError(e instanceof Error ? e.message : 'Could not load the meetings'));
  }, []);
  useEffect(load, [load]);

  if (!record) return <p className="opacity-60">{error ?? 'Loading…'}</p>;

  const changed = (r: MeetingRecord, message: string) => { setRecord(r); setNotice(message); };
  const stuck = record.assignments.filter((a) => a.status === 'NEEDS_MANAGER');
  const held = record.assignments.filter((a) => a.status !== 'NEEDS_MANAGER');
  const overdue = held.filter((a) => a.status === 'OVERDUE').length;
  const byManager = [...new Map(held.map((a) => [a.managerId, a.managerName]))]
    .map(([id, name]) => ({ id, name, rows: held.filter((a) => a.managerId === id) }))
    .sort((a, b) => a.name.localeCompare(b.name));
  const showForm = assigning || record.assignments.length === 0;
  const rowProps = { managers: record.managers, isOwner, onRecord: changed, onNotesChanged: load };

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-3xl font-extrabold tracking-tight">Meeting record</h1>
          {held.length > 0 && (
            <p className={`mt-1 text-sm font-semibold ${overdue > 0 ? 'text-[var(--danger)]' : 'opacity-70'}`}>
              {overdue > 0 ? `${overdue} overdue` : 'Nothing overdue'}
            </p>
          )}
        </div>
        {record.assignments.length > 0 && record.employees.length > 0 && (
          <button type="button" className="btn" onClick={() => { setNotice(null); setAssigning(!assigning); }}>
            {assigning ? 'Close' : 'Assign meetings'}
          </button>
        )}
      </div>

      {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}

      {showForm && record.employees.length > 0 && (
        <AssignForm record={record} onAssigned={(r, message) => { changed(r, message); setAssigning(false); }} />
      )}

      {stuck.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Needs a new manager</h2>
          <p className="mt-1 text-sm opacity-70">The manager left, or changed roles and can&apos;t meet with them now.</p>
          <ul className="mt-1 divide-y divide-[var(--border)]">
            {stuck.map((a) => <AssignmentRow key={a.id} item={a} showManager {...rowProps} />)}
          </ul>
        </section>
      )}

      {byManager.map((m) => (
        <section key={m.id} className="card p-5">
          <h2 className="text-lg font-extrabold">{m.name}</h2>
          <ul className="mt-1 divide-y divide-[var(--border)]">
            {m.rows.map((a) => <AssignmentRow key={a.id} item={a} {...rowProps} />)}
          </ul>
        </section>
      ))}

      {record.assignments.length > 0 && record.employees.length > 0 && (
        <p className="text-sm"><b>No one assigned:</b> {record.employees.map((e) => e.name).join(', ')}</p>
      )}

      {isOwner && (
        <OwnerMeetingTopics people={[...new Map(record.assignments.map((a) => [a.employeeId, { userId: a.employeeId, name: a.employeeName }]))]
          .map(([, p]) => p).sort((a, b) => a.name.localeCompare(b.name))} />
      )}

      {isOwner && record.history.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Look up past meetings</h2>
          <p className="mt-1 text-sm opacity-70">Includes people whose meetings ended or who left.</p>
          <select className="input mt-3 cursor-pointer sm:max-w-xs" aria-label="Show meetings for" value={lookUp ?? ''}
            onChange={(e) => setLookUp(e.target.value ? Number(e.target.value) : null)}>
            <option value="">Pick an employee</option>
            {record.history.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
          </select>
          {lookUp && <div className="mt-2"><EmployeeMeetings key={lookUp} employeeId={lookUp} onChanged={load} /></div>}
        </section>
      )}
    </div>
  );
}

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
function AssignForm({ record, onAssigned }: { record: MeetingRecord; onAssigned: (r: MeetingRecord, message: string) => void }) {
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

function AssignmentRow({ item, managers, isOwner, showManager = false, onRecord, onNotesChanged }: {
  item: MeetingAssignment;
  managers: Person[];
  isOwner: boolean;
  showManager?: boolean;
  onRecord: (r: MeetingRecord, message: string) => void;
  onNotesChanged: () => void;
}) {
  const dialogs = useDialogs();
  const [open, setOpen] = useState<'notes' | 'change' | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function end() {
    if (!(await dialogs.confirm({
      title: `End ${item.employeeName}'s meetings?`,
      message: `${item.managerName} won't be asked to meet with ${item.employeeName} anymore. Notes from past meetings are kept.`,
      confirmLabel: 'End meetings',
      danger: true,
    }))) return;
    setError(null);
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
        </div>
        <div className="flex shrink-0 gap-4 font-bold text-[var(--accent-strong)]">
          {isOwner && item.lastMeeting && (
            <button type="button" className={link} aria-expanded={open === 'notes'} onClick={() => setOpen(open === 'notes' ? null : 'notes')}>
              {open === 'notes' ? 'Hide notes' : 'Notes'}
            </button>
          )}
          {item.canChange && (
            <>
              <button type="button" className={link} aria-expanded={open === 'change'} onClick={() => setOpen(open === 'change' ? null : 'change')}>
                Change
              </button>
              <button type="button" className={`${link} text-[var(--danger)]`} onClick={() => void end()}>End</button>
            </>
          )}
        </div>
      </div>
      {error && <p className="mt-1 text-[var(--danger)]">{error}</p>}
      {open === 'notes' && (
        <div className="mt-3 rounded-xl border border-[var(--border)] px-4 py-2">
          <EmployeeMeetings employeeId={item.employeeId} onChanged={onNotesChanged} />
        </div>
      )}
      {open === 'change' && (
        <ChangeForm item={item} managers={managers} onCancel={() => setOpen(null)}
          onSaved={(r) => { setOpen(null); onRecord(r, `${item.employeeName}'s meetings updated.`); }} />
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
