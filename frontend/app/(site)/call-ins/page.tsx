'use client';

import { Suspense, useCallback, useEffect, useState } from 'react';
import { useSearchParams } from 'next/navigation';
import { api, type CallIns } from '@/src/lib/api';
import CallInList from '@/src/components/CallInList';
import DateField from '@/src/components/DateField';
import { canManageSite } from '@/src/lib/roles';
import { formatDate } from '@/src/lib/format';
import { todayIso } from '@/src/lib/schedule';
import { useUser } from '@/src/lib/UserContext';

export default function CallInsPage() {
  // useSearchParams needs a Suspense boundary in the app router.
  return (
    <Suspense fallback={<p className="opacity-60">Loading…</p>}>
      <CallInsTab />
    </Suspense>
  );
}

/**
 * Log when an employee calls in: pick the person, the day (today to start), and an
 * optional note. Below, every call in, newest first, for everyone or one person.
 * The owner decides on Settings who can use this tab.
 */
function CallInsTab() {
  const { user } = useUser();
  const params = useSearchParams();
  // "Add a call in" on an Employee info profile opens this with that person picked.
  const preset = Number(params.get('employee')) || null;
  const [data, setData] = useState<CallIns | null>(null);
  const [userId, setUserId] = useState<number | null>(preset);
  const [date, setDate] = useState<string | null>(todayIso());
  const [note, setNote] = useState('');
  const [showOnly, setShowOnly] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    api.callIns().then(setData).catch((e) => setError(e instanceof Error ? e.message : 'Could not load call ins'));
  }, []);
  useEffect(load, [load]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!userId || !date) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const saved = await api.addCallIn(userId, date, note);
      setNotice(`Logged ${saved.name}'s call in for ${formatDate(saved.date)}.`);
      setUserId(null);
      setDate(todayIso());
      setNote('');
      load();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not log the call in');
    } finally {
      setBusy(false);
    }
  }

  if (!data) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const shown = showOnly ? data.callIns.filter((c) => c.userId === showOnly) : data.callIns;

  return (
    <div className="mx-auto max-w-3xl">
      <h1 className="text-3xl font-extrabold tracking-tight">Call ins</h1>
      <p className="mt-1 text-sm opacity-70">Log when someone calls in and doesn&apos;t come to work.</p>

      <form onSubmit={submit} className="card mt-6 space-y-3 p-5">
        <h2 className="text-lg font-extrabold">Log a call in</h2>
        <div className="grid gap-3 sm:grid-cols-2">
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">Employee</span>
            <select className="input" value={userId ?? ''} required
              onChange={(e) => setUserId(e.target.value ? Number(e.target.value) : null)}>
              <option value="">Pick an employee</option>
              {data.people.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
            </select>
          </label>
          <DateField label="Date" value={date} onChange={setDate} max={todayIso()} />
        </div>
        <label className="block text-sm">
          <span className="mb-1 block font-semibold opacity-80">Note</span>
          <textarea className="input min-h-[4.5rem]" maxLength={500} value={note} onChange={(e) => setNote(e.target.value)}
            placeholder="Optional, e.g. sick, car trouble, called at 8am" />
        </label>
        <div className="flex flex-wrap items-center gap-3">
          <button type="submit" className="btn" disabled={busy || !userId || !date}>{busy ? 'Saving…' : 'Log call in'}</button>
          {notice && <span className="text-sm font-semibold text-[var(--success)]">{notice}</span>}
        </div>
        {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      </form>

      <section className="card mt-6 p-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-lg font-extrabold">
            {shown.length} call in{shown.length === 1 ? '' : 's'}
          </h2>
          <select className="input w-auto" aria-label="Show call ins for" value={showOnly ?? ''}
            onChange={(e) => setShowOnly(e.target.value ? Number(e.target.value) : null)}>
            <option value="">Everyone</option>
            {data.people.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
          </select>
        </div>
        <div className="mt-2">
          <CallInList items={shown} linkNames={canManageSite(user?.roles)} onRemoved={load} />
        </div>
      </section>
    </div>
  );
}
