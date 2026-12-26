'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type DisciplineType, type EmploymentRecords, type Termination, type TerminationInput } from '@/src/lib/api';
import { formatDate } from '@/src/lib/format';
import { todayIso } from '@/src/lib/schedule';
import DateField from '@/src/components/DateField';
import { useDialogs } from '@/src/components/Dialogs';

const TYPES: { value: DisciplineType; label: string }[] = [
  { value: 'VERBAL', label: 'Verbal warning' }, { value: 'WRITTEN', label: 'Written warning' },
  { value: 'FINAL', label: 'Final warning' }, { value: 'SUSPENSION', label: 'Suspension' }, { value: 'OTHER', label: 'Other' },
];
const message = (e: unknown) => (e instanceof Error ? e.message : 'Something went wrong');

/** "Rehire: Yes. Key returned: No." for the Former employees list. */
export const terminationLine = (t: Termination) =>
  `Left ${formatDate(t.date)}. Rehire: ${yesNo(t.rehire)}. Key returned: ${yesNo(t.keyReturned)}.`;
const yesNo = (v: boolean | null) => (v === null ? 'not filled in' : v ? 'Yes' : 'No');

/** Fills in or changes why someone left. For someone who still works here, saving also disables their account. */
export function TerminationDialog({ userId, name, active, initial, onClose, onSaved }: {
  userId: number; name: string; active: boolean; initial: Termination | null; onClose: () => void; onSaved: () => void;
}) {
  const [form, setForm] = useState<TerminationInput>(initial
    ? { date: initial.date, reason: initial.reason, rehire: initial.rehire, keyReturned: initial.keyReturned }
    : { date: active ? todayIso() : null, reason: '', rehire: null, keyReturned: null });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  async function save(e: React.FormEvent) {
    e.preventDefault();
    if (!form.date) { setError('Enter the termination date.'); return; }
    setSaving(true);
    setError(null);
    try {
      await api.saveTermination(userId, form);
      onSaved();
    } catch (err) {
      setError(message(err));
      setSaving(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 overflow-y-auto bg-black/40 print:hidden">
      <div className="flex min-h-full items-center justify-center p-4">
        <form role="dialog" aria-modal="true" aria-labelledby="termination-title" onSubmit={save} className="card w-full max-w-md space-y-4 p-6">
          <h2 id="termination-title" className="text-lg font-extrabold">{active ? `${name} is leaving` : `Termination details for ${name}`}</h2>
          {active && (
            <p className="text-sm opacity-80">
              Saving this disables their account right away, whatever date you enter. They&apos;ll be signed out and can&apos;t sign in
              again. Their history is kept. Remember to change the team code too.
            </p>
          )}
          <DateField label="Termination date" value={form.date} onChange={(date) => setForm({ ...form, date })} />
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">Reason</span>
            <textarea className="input min-h-20" required maxLength={1000} value={form.reason}
              onChange={(e) => setForm({ ...form, reason: e.target.value })} />
          </label>
          <YesNo label="Rehire?" value={form.rehire} onChange={(rehire) => setForm({ ...form, rehire })} />
          <YesNo label="Key returned?" value={form.keyReturned} onChange={(keyReturned) => setForm({ ...form, keyReturned })} />
          {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
          <div className="flex flex-wrap justify-end gap-2 pt-2">
            <button type="button" className="btn-ghost" onClick={onClose}>Cancel</button>
            <button type="submit" disabled={saving} className={active
              ? 'rounded-full bg-[var(--danger)] px-5 py-2 text-sm font-bold text-white hover:opacity-90 disabled:opacity-50' : 'btn'}>
              {saving ? 'Saving…' : active ? 'Save and disable account' : 'Save'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}

function YesNo({ label, value, onChange }: { label: string; value: boolean | null; onChange: (v: boolean | null) => void }) {
  return (
    <div className="flex items-center justify-between gap-3 text-sm" role="group" aria-label={label}>
      <span className="font-semibold opacity-80">{label}</span>
      <span className="flex gap-2">
        {[true, false].map((v) => (
          <button key={String(v)} type="button" aria-pressed={value === v} onClick={() => onChange(value === v ? null : v)}
            className={`min-w-14 border px-3 py-2 font-semibold ${value === v
              ? 'border-[var(--accent)] bg-[var(--accent)] text-white' : 'border-[var(--border)] bg-[var(--surface)]'}`}>
            {v ? 'Yes' : 'No'}
          </button>
        ))}
      </span>
    </div>
  );
}

/** On an Employee info profile, for people the owner allows: why they left, and their warning log. */
export default function EmploymentRecordsCards({ userId, name, active }: { userId: number; name: string; active: boolean }) {
  const [data, setData] = useState<EmploymentRecords | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);

  // `active` is here so disabling or re-enabling them loads it again.
  const load = useCallback(() => {
    api.employmentRecords(userId).then(setData).catch((e) => setError(message(e)));
  }, [userId]);
  useEffect(load, [load, active]);

  if (!data) return <section className="card p-5 text-sm opacity-60">{error ?? 'Loading…'}</section>;
  return (
    <div className="space-y-4">
      {(!active || data.earlier.length > 0) && (
        <section className="card p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-lg font-extrabold">Termination details</h2>
            {!active && <button className="btn-ghost" onClick={() => setEditing(true)}>{data.current ? 'Change' : 'Fill in'}</button>}
          </div>
          {!active && (data.current ? <Details t={data.current} /> : <p className="mt-1 text-sm opacity-70">Not filled in yet.</p>)}
          {data.earlier.map((t) => (
            <div key={t.id} className="mt-4 border-t border-[var(--border)] pt-3">
              <h3 className="text-sm font-bold">Before they were rehired</h3>
              <Details t={t} />
            </div>
          ))}
        </section>
      )}
      <DisciplineCard userId={userId} name={name} data={data} onChange={setData} />
      {editing && (
        <TerminationDialog userId={userId} name={name} active={false} initial={data.current}
          onClose={() => setEditing(false)} onSaved={() => { setEditing(false); load(); }} />
      )}
    </div>
  );
}

function Details({ t }: { t: Termination }) {
  return (
    <dl className="mt-2 grid gap-x-6 gap-y-2 text-sm sm:grid-cols-3">
      <Item label="Termination date">{formatDate(t.date)}</Item>
      <Item label="Rehire">{yesNo(t.rehire)}</Item>
      <Item label="Key returned">{yesNo(t.keyReturned)}</Item>
      <div className="sm:col-span-3"><Item label="Reason">{t.reason}</Item></div>
      <div className="text-xs opacity-60 sm:col-span-3">Filled in by {t.byName}</div>
    </dl>
  );
}

function Item({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <dt className="font-semibold opacity-70">{label}</dt>
      <dd className="whitespace-pre-line break-words">{children}</dd>
    </div>
  );
}

function DisciplineCard({ userId, name, data, onChange }: {
  userId: number; name: string; data: EmploymentRecords; onChange: (d: EmploymentRecords) => void;
}) {
  const dialogs = useDialogs();
  const [adding, setAdding] = useState(false);
  const [date, setDate] = useState<string | null>(todayIso());
  const [type, setType] = useState<DisciplineType>('VERBAL');
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function add(e: React.FormEvent) {
    e.preventDefault();
    if (!date) { setError('Enter the date.'); return; }
    setSaving(true);
    setError(null);
    try {
      onChange(await api.addDiscipline(userId, { date, type, note }));
      setAdding(false);
      setNote('');
      setType('VERBAL');
      setDate(todayIso());
    } catch (err) {
      setError(message(err));
    }
    setSaving(false);
  }

  async function remove(id: number, label: string) {
    if (!(await dialogs.confirm({
      title: 'Remove this entry?', message: `${label} will be erased from ${name}'s log. This can't be undone.`, confirmLabel: 'Remove', danger: true,
    }))) return;
    setError(null);
    try {
      onChange(await api.deleteDiscipline(userId, id));
    } catch (err) {
      setError(message(err));
    }
  }

  return (
    <section className="card p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-extrabold">Discipline and warnings</h2>
        {!adding && <button className="btn-ghost" onClick={() => setAdding(true)}>Add an entry</button>}
      </div>
      <p className="mt-1 text-sm opacity-70">{name} can&apos;t see this.</p>
      {adding && (
        <form onSubmit={add} className="mt-3 space-y-3 border-t border-[var(--border)] pt-3">
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="block text-sm">
              <span className="mb-1 block font-semibold opacity-80">Type</span>
              <select className="input" value={type} onChange={(e) => setType(e.target.value as DisciplineType)}>
                {TYPES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
              </select>
            </label>
            <DateField label="Date" value={date} onChange={setDate} max={todayIso()} />
          </div>
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">What happened</span>
            <textarea className="input min-h-20" required maxLength={2000} value={note} onChange={(e) => setNote(e.target.value)} />
          </label>
          <div className="flex gap-2">
            <button type="submit" className="btn" disabled={saving}>{saving ? 'Saving…' : 'Save entry'}</button>
            <button type="button" className="btn-ghost" onClick={() => { setAdding(false); setError(null); }}>Cancel</button>
          </div>
        </form>
      )}
      {error && <p role="alert" className="mt-2 text-sm text-[var(--danger)]">{error}</p>}
      {data.discipline.length === 0 ? <p className="mt-2 text-sm opacity-70">Nothing logged.</p> : (
        <ul className="mt-3 divide-y divide-[var(--border)] border-t border-[var(--border)]">
          {data.discipline.map((d) => (
            <li key={d.id} className="flex items-start justify-between gap-3 py-3 text-sm">
              <div className="min-w-0">
                <div className="font-bold">{d.label}, {formatDate(d.date)}</div>
                <div className="whitespace-pre-line break-words">{d.note}</div>
                <div className="text-xs opacity-60">Added by {d.byName}</div>
              </div>
              {d.canDelete && (
                <button className="shrink-0 py-1 font-bold text-[var(--danger)] hover:underline" onClick={() => void remove(d.id, d.label)}>Remove</button>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
