'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type Challenge, type ChallengeMeasure, type Challenges, type GoalMeasure } from '@/src/lib/api';
import DateField from '@/src/components/DateField';
import { useDialogs } from '@/src/components/Dialogs';
import { formatDate, ordinal } from '@/src/lib/format';
import { todayIso } from '@/src/lib/schedule';
import { useUser } from '@/src/lib/UserContext';

const message = (e: unknown) => (e instanceof Error ? e.message : 'Something went wrong. Try again in a moment.');

const joined = (parts: string[]) => (parts.length < 2 ? parts.join('') : `${parts.slice(0, -1).join(', ')} and ${parts[parts.length - 1]}`);

function show(m: ChallengeMeasure, v: number | null | undefined): string {
  if (v === null || v === undefined) return 'not in yet';
  if (m.unit === 'NUMBER') return v.toLocaleString('en-US');
  const digits = m.unit === 'CENTS' ? 2 : 0;
  return v.toLocaleString('en-US', { style: 'currency', currency: 'USD', minimumFractionDigits: digits, maximumFractionDigits: digits });
}

/**
 * Challenge coworkers on one or more goal items over some days. They're in once they accept, and only
 * people in it (and managers and up) see its numbers.
 */
export default function ChallengesPage() {
  const [data, setData] = useState<Challenges | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    api.challenges().then(setData).catch((e) => setError(message(e)));
  }, []);
  useEffect(load, [load]);

  if (!data) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const waiting = data.challenges.filter((c) => c.mine && c.mine.accepted === null && (c.status === 'LIVE' || c.status === 'UPCOMING'));
  const rest = data.challenges.filter((c) => !waiting.includes(c));
  const going = rest.filter((c) => c.status !== 'FINISHED');
  const past = rest.filter((c) => c.status === 'FINISHED');

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">Challenge</h1>
        <p className="mt-1 text-sm opacity-70">Take on one or more coworkers and see who comes out ahead. Numbers update each night after closing.</p>
      </div>

      <Section title="Waiting for your answer" list={waiting} onChanged={load} />
      {data.canChallenge
        ? <NewChallenge data={data} onSaved={load} />
        : <p className="card p-5 text-sm">Your account isn&apos;t linked to Salon Ultimate, so you can&apos;t start a challenge. A manager can link it on Employee info.</p>}
      <Section title="Going on" list={going} onChanged={load} empty="No challenges right now." />
      <Section title="Past challenges" list={past} onChanged={load} />
    </div>
  );
}

function Section({ title, list, onChanged, empty }: { title: string; list: Challenge[]; onChanged: () => void; empty?: string }) {
  if (list.length === 0 && !empty) return null;
  return (
    <section className="space-y-3">
      <h2 className="text-lg font-extrabold">{title}</h2>
      {list.length === 0 ? <p className="text-sm opacity-60">{empty}</p>
        : list.map((c) => <ChallengeCard key={c.id} challenge={c} onChanged={onChanged} />)}
    </section>
  );
}

function NewChallenge({ data, onSaved }: { data: Challenges; onSaved: () => void }) {
  const [open, setOpen] = useState(false);
  const [people, setPeople] = useState<number[]>([]);
  const [measures, setMeasures] = useState<GoalMeasure[]>([]);
  const [startDate, setStartDate] = useState<string | null>(todayIso());
  const [endDate, setEndDate] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const flip = <T,>(list: T[], item: T) => (list.includes(item) ? list.filter((x) => x !== item) : [...list, item]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!startDate || !endDate) return;
    setBusy(true);
    setError(null);
    try {
      await api.createChallenge({ userIds: people, measures, startDate, endDate });
      setNotice(`Sent to ${joined(data.people.filter((p) => people.includes(p.userId)).map((p) => p.name))}.`);
      setPeople([]);
      setMeasures([]);
      setStartDate(todayIso());
      setEndDate(null);
      setOpen(false);
      onSaved();
    } catch (err) {
      setError(message(err));
    } finally {
      setBusy(false);
    }
  }

  if (!open) {
    return (
      <div className="flex flex-wrap items-center gap-3">
        <button type="button" className="btn" onClick={() => { setNotice(null); setOpen(true); }}>Challenge someone</button>
        {notice && <span className="text-sm font-semibold text-[var(--success)]">{notice}</span>}
      </div>
    );
  }
  return (
    <form onSubmit={submit} className="card space-y-4 p-5">
      <h2 className="text-lg font-extrabold">New challenge</h2>
      <fieldset>
        <legend className="mb-1 text-sm font-semibold opacity-80">Who to challenge</legend>
        <div className="grid grid-cols-2 gap-x-3 sm:grid-cols-3">
          {data.people.map((p) => (
            <Check key={p.userId} label={p.name} checked={people.includes(p.userId)} onChange={() => setPeople(flip(people, p.userId))} />
          ))}
        </div>
      </fieldset>
      <fieldset>
        <legend className="mb-1 text-sm font-semibold opacity-80">What counts</legend>
        <div className="grid grid-cols-2 gap-x-3 sm:grid-cols-3">
          {data.measures.map((m) => (
            <Check key={m.measure} label={m.label} checked={measures.includes(m.measure)} onChange={() => setMeasures(flip(measures, m.measure))} />
          ))}
        </div>
      </fieldset>
      {measures.length > 1 && (
        <p className="text-sm opacity-70">Each item gives a point for every person you&apos;re ahead of. Most points wins.</p>
      )}
      <div className="grid gap-3 sm:grid-cols-2">
        <DateField label="First day" value={startDate} onChange={setStartDate} />
        <DateField label="Last day" value={endDate} onChange={setEndDate} />
      </div>
      <p className="text-sm opacity-70">They get a notification and are in once they accept. Everyone in it sees each other&apos;s numbers for these items, and so do managers.</p>
      <div className="flex flex-wrap gap-2">
        <button type="submit" className="btn" disabled={busy || people.length === 0 || measures.length === 0 || !startDate || !endDate}>
          {busy ? 'Sending…' : 'Send challenge'}
        </button>
        <button type="button" className="btn-ghost" onClick={() => { setError(null); setOpen(false); }}>Cancel</button>
      </div>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
    </form>
  );
}

function Check({ label, checked, disabled, onChange }: { label: string; checked: boolean; disabled?: boolean; onChange: () => void }) {
  return (
    <label className="flex cursor-pointer items-center gap-2 py-1.5 text-sm">
      <input type="checkbox" checked={checked} disabled={disabled} onChange={onChange} /> {label}
    </label>
  );
}

const TIMING: Record<Challenge['status'], (c: Challenge) => string> = {
  UPCOMING: (c) => `Starts ${formatDate(c.startDate, false)}`,
  LIVE: (c) => (c.endDate === todayIso() ? 'On now, last day' : `On now until ${formatDate(c.endDate, false)}`),
  ENDED: () => 'Over, waiting for the last numbers',
  FINISHED: (c) => `Finished ${formatDate(c.endDate, false)}`,
};

function ChallengeCard({ challenge: c, onChanged }: { challenge: Challenge; onChanged: () => void }) {
  const { user } = useUser();
  const dialogs = useDialogs();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const open = c.status === 'LIVE' || c.status === 'UPCOMING';
  const inIt = c.entries.filter((e) => e.accepted);
  const others = c.entries.filter((e) => !e.accepted);
  const ranked = inIt.some((e) => e.rank !== null);
  const seesNumbers = c.mine === null || c.mine.accepted === true;

  async function run(action: () => Promise<unknown>) {
    setBusy(true);
    setError(null);
    try {
      await action();
      onChanged();
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }

  async function cancel() {
    const over = c.status === 'FINISHED';
    if (await dialogs.confirm({
      title: over ? 'Delete this challenge?' : 'Cancel this challenge?',
      message: over ? 'It goes away for everyone in it.' : 'It goes away for everyone, and they get a notification.',
      confirmLabel: over ? 'Delete it' : 'Cancel challenge',
      cancelLabel: 'Keep it',
      danger: true,
    })) void run(() => api.cancelChallenge(c.id));
  }

  async function leave() {
    if (await dialogs.confirm({
      title: 'Leave this challenge?',
      message: `${c.createdByName} gets a notification. The others stay in it.`,
      confirmLabel: 'Leave',
      cancelLabel: 'Stay in',
      danger: true,
    })) void run(() => api.answerChallenge(c.id, { accept: false }));
  }

  return (
    <article className="card space-y-3 p-5 text-sm">
      <div>
        <div className="flex flex-wrap items-baseline justify-between gap-x-3">
          <h3 className="text-base font-extrabold">{joined(c.measures.map((m) => m.label))}</h3>
          <span className={`font-bold ${c.status === 'LIVE' ? 'text-[var(--success)]' : 'opacity-70'}`}>{TIMING[c.status](c)}</span>
        </div>
        <p className="opacity-70">
          {formatDate(c.startDate, false)} to {formatDate(c.endDate, false)}, from {c.mine?.madeIt ? 'you' : c.createdByName}
          {ranked && c.through && `. Numbers through ${formatDate(c.through, false)}`}
        </p>
      </div>

      {inIt.length > 0 && (
        <ul className="divide-y divide-[var(--border)] border-y border-[var(--border)]">
          {inIt.map((e) => {
            const tied = e.rank !== null && inIt.filter((o) => o.rank === e.rank).length > 1;
            return (
              <li key={e.userId} className={`px-2 py-2 ${e.userId === user?.userId ? 'bg-[var(--accent-soft)]' : ''}`}>
                <div className="flex items-baseline justify-between gap-3">
                  <span className="min-w-0 break-words font-bold">
                    {e.rank !== null && <span className="mr-2 opacity-70">{tied ? 'Tied ' : ''}{ordinal(e.rank)}</span>}
                    {e.name}{e.userId === user?.userId && ' (you)'}
                  </span>
                  {e.values && (
                    <span className="whitespace-nowrap font-bold">
                      {c.measures.length === 1 ? show(c.measures[0], e.values[0]) : `${e.points} ${e.points === 1 ? 'point' : 'points'}`}
                    </span>
                  )}
                </div>
                {e.values && c.measures.length > 1 && (
                  <p className="mt-0.5 flex flex-wrap gap-x-4 opacity-80">
                    {c.measures.map((m, i) => <span key={m.measure}>{m.label} {show(m, e.values![i])}</span>)}
                  </p>
                )}
              </li>
            );
          })}
        </ul>
      )}
      {others.length > 0 && (
        <p className="opacity-70">
          {others.map((e) => `${e.name} ${e.accepted === false ? 'is not in it' : open ? "hasn't answered" : 'never answered'}`).join('. ')}.
        </p>
      )}
      {seesNumbers && !ranked && c.status !== 'UPCOMING' && (
        <p className="opacity-70">
          {inIt.length < 2 ? (open ? 'Places start once someone accepts.' : 'No one took it up.')
            : c.status === 'FINISHED' ? "The numbers never came in, so there's no winner." : 'Places show after the first night of numbers.'}
        </p>
      )}

      {open && c.mine?.accepted === null && (
        <>
          <p>If you accept, everyone in it sees each other&apos;s numbers for {c.measures.length === 1 ? 'this item' : 'these items'}, and so do managers.</p>
          <div className="flex flex-wrap gap-2">
            <button type="button" className="btn" disabled={busy} onClick={() => void run(() => api.answerChallenge(c.id, { accept: true }))}>Accept</button>
            <button type="button" className="btn-ghost" disabled={busy} onClick={() => void run(() => api.answerChallenge(c.id, { accept: false }))}>Turn it down</button>
          </div>
        </>
      )}
      {open && c.mine?.accepted && (
        <Check label="Notify me when my position changes" checked={c.mine.tellChanges} disabled={busy}
          onChange={() => void run(() => api.answerChallenge(c.id, { tellChanges: !c.mine!.tellChanges }))} />
      )}
      <div className="flex flex-wrap gap-4 empty:hidden">
        {open && c.mine?.accepted && !c.mine.madeIt && (
          <button type="button" className="font-bold text-[var(--danger)] hover:underline" disabled={busy} onClick={() => void leave()}>Leave</button>
        )}
        {c.canCancel && (
          <button type="button" className="font-bold text-[var(--danger)] hover:underline" disabled={busy} onClick={() => void cancel()}>
            {c.status === 'FINISHED' ? 'Delete' : 'Cancel challenge'}
          </button>
        )}
      </div>
      {error && <p className="text-[var(--danger)]">{error}</p>}
    </article>
  );
}
