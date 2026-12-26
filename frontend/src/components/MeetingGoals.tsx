'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type GoalList, type GoalMeasure, type MeetingGoal } from '@/src/lib/api';
import { formatDate } from '@/src/lib/format';
import { showReviewNumber } from '@/src/lib/reviews';
import { addDays, longDayLabel, todayIso, weekRangeLabel } from '@/src/lib/schedule';
import DateField from './DateField';
import { useDialogs } from './Dialogs';

/** How far ahead a new goal's date starts out. */
const DEFAULT_WEEKS = 4;

/** Someone's goals, loaded again whenever `refresh` changes. */
export function useGoals(employeeId: number | null, refresh = 0) {
  const [loaded, setLoaded] = useState<{ id: number; goals: GoalList } | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    if (!employeeId) return;
    let live = true;
    api.meetingGoals(employeeId)
      .then((g) => { if (live) { setLoaded({ id: employeeId, goals: g }); setError(null); } })
      .catch((e) => { if (live) setError(e instanceof Error ? e.message : 'Could not load the goals'); });
    return () => { live = false; };
  }, [employeeId, refresh]);
  const set = useCallback((goals: GoalList) => { if (employeeId) setLoaded({ id: employeeId, goals }); }, [employeeId]);
  return { goals: loaded && loaded.id === employeeId ? loaded.goals : null, set, error };
}

/** Rounded down, so a total never reads as the goal before it gets there. */
const showDown = (g: MeetingGoal, n: number) => showReviewNumber(g, g.unit === 'CENTS' ? n : Math.floor(n));

/** One goal: the target, this week so far, and the last full week. */
function GoalRow({ goal: g, through, children }: { goal: MeetingGoal; through: string | null; children?: React.ReactNode }) {
  const soFar = g.soFar;
  const left = soFar !== null && !g.rate ? Math.ceil(g.target - soFar) : null;
  const weeks = g.weeksCounted === 1 ? 'week' : 'weeks';
  return (
    <li className="py-3 text-sm">
      <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
        <span className="font-bold">{g.label}</span>
        <span className="font-semibold tabular-nums">
          {showReviewNumber(g, g.target)}{g.rate ? ' for the week' : ' a week'}, {g.current ? 'by' : 'ended'} {formatDate(g.stoppedOn ?? g.reachBy, false)}
        </span>
      </div>
      {g.current && through && (
        soFar === null ? (
          <p className="mt-1 opacity-70">No number for this week yet.</p>
        ) : (
          <>
            {!g.rate && (
              <div className="mt-2 h-2.5 overflow-hidden rounded-full bg-[var(--surface-2)]" aria-hidden="true">
                <div className="h-full rounded-full bg-[var(--accent)]" style={{ width: `${Math.min(100, Math.max(0, (soFar / g.target) * 100))}%` }} />
              </div>
            )}
            <p className="mt-1.5">
              <b className="tabular-nums">{showDown(g, soFar)}</b> this week through {longDayLabel(through)}.{' '}
              {left !== null && (left > 0
                ? <span className="tabular-nums">{showReviewNumber(g, left)} to go.</span>
                : <span className="font-bold text-[var(--success)]">Goal reached this week.</span>)}
              {g.rate && (soFar >= g.target
                ? <span className="font-bold text-[var(--success)]">At or above the goal.</span>
                : <span className="tabular-nums">{showReviewNumber(g, g.target - soFar)} under the goal.</span>)}
            </p>
          </>
        )
      )}
      {g.latest && (
        <p className="mt-1 text-xs opacity-70">
          {g.current ? 'Last full week' : 'Its last week'} ({weekRangeLabel(g.latest.weekStart)}): <b className="tabular-nums">{showDown(g, g.latest.value)}</b>
          {g.startedAt && g.startedAt.weekStart !== g.latest.weekStart && <>. When it was set: <span className="tabular-nums">{showDown(g, g.startedAt.value)}</span></>}
        </p>
      )}
      {g.weeksCounted > 0 && (
        <p className={`mt-1 text-xs ${g.weeksReached > 0 ? 'font-semibold text-[var(--success)]' : 'opacity-70'}`}>
          Reached in {g.weeksReached} of {g.weeksCounted} full {weeks} since it was set.
        </p>
      )}
      <p className="mt-1 text-xs opacity-60">Set {formatDate(g.setOn, false)} by {g.setByName}</p>
      {children}
    </li>
  );
}

/** Where the numbers come from and which days are in them. */
function Freshness({ list }: { list: GoalList }) {
  return (
    <p className="mt-2 text-xs opacity-60">
      {list.through
        ? `This week includes the days through ${longDayLabel(list.through)}.`
        : 'No days are in for this week yet.'}
      {list.missing.length > 0 && ` Not counted yet: ${list.missing.map(longDayLabel).join('; ')}.`}
      {' '}Each day is added at night after the salon closes. Weeks run Saturday to Friday.
    </p>
  );
}

function PastGoals({ list }: { list: GoalList }) {
  const [open, setOpen] = useState(false);
  const past = list.goals.filter((g) => !g.current);
  if (past.length === 0) return null;
  return (
    <div className="mt-2">
      <button type="button" className="text-sm font-bold text-[var(--accent-strong)] hover:underline" aria-expanded={open} onClick={() => setOpen(!open)}>
        {open ? 'Hide past goals' : `Past goals (${past.length})`}
      </button>
      {open && (
        <ul className="mt-1 divide-y divide-[var(--border)]">
          {past.map((g) => <GoalRow key={g.id} goal={g} through={null} />)}
        </ul>
      )}
    </div>
  );
}

/** Goals to look at, not change: for the employee, and with someone's past meetings. */
export default function GoalsView({ list, empty }: { list: GoalList; empty: string }) {
  const current = list.goals.filter((g) => g.current);
  return (
    <>
      {current.length === 0 ? <p className="mt-1 text-sm opacity-70">{empty}</p> : (
        <>
          <ul className="divide-y divide-[var(--border)]">
            {current.map((g) => <GoalRow key={g.id} goal={g} through={list.through} />)}
          </ul>
          <Freshness list={list} />
        </>
      )}
      <PastGoals list={list} />
    </>
  );
}

/** In the meeting: earlier goals and how they're going, with a form to set, change, or stop them. */
export function GoalEditor({ employeeId, employeeName }: { employeeId: number; employeeName: string }) {
  const { goals: list, set, error: loadError } = useGoals(employeeId);
  const { confirm } = useDialogs();
  const [adding, setAdding] = useState(false);
  const [changing, setChanging] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);

  if (!list) return <p className={`text-sm ${loadError ? 'text-[var(--danger)]' : 'opacity-60'}`}>{loadError ?? 'Loading goals…'}</p>;
  const current = list.goals.filter((g) => g.current);
  const free = list.measures.filter((m) => !current.some((g) => g.measure === m.measure));

  async function stop(g: MeetingGoal) {
    const isNew = g.setOn === todayIso();
    if (!(await confirm({
      title: `${isNew ? 'Remove' : 'Stop'} the ${g.label} goal?`,
      message: isNew ? `${employeeName} won't see it anymore.` : `It moves to ${employeeName}'s past goals, and reminders about it stop.`,
      confirmLabel: isNew ? 'Remove goal' : 'Stop goal',
      danger: true,
    }))) return;
    setError(null);
    try {
      set(await api.stopMeetingGoal(g.id));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not stop that goal');
    }
  }

  return (
    <section className="rounded-xl border border-[var(--border)] p-4 text-sm">
      <h3 className="font-extrabold">Goals for {employeeName}</h3>
      <p className="mt-1 text-xs opacity-60">{employeeName} sees these on their Meetings tab as soon as you add them.</p>
      {!list.linked ? (
        <p className="mt-2 opacity-70">Goals need their account matched to a Salon Ultimate name. Set it on their Employee info profile.</p>
      ) : (
        <>
          {current.length > 0 && (
            <>
              <ul className="divide-y divide-[var(--border)]">
                {current.map((g) => (
                  <GoalRow key={g.id} goal={g} through={list.through}>
                    {changing === g.id ? (
                      <GoalForm list={list} goal={g} onCancel={() => setChanging(null)}
                        onSave={async (_, target, by) => { set(await api.changeMeetingGoal(g.id, target, by)); setChanging(null); }} />
                    ) : (
                      <div className="mt-2 flex gap-4 text-xs font-bold">
                        <button type="button" className="py-1 text-[var(--accent-strong)] hover:underline" onClick={() => setChanging(g.id)}>Change</button>
                        <button type="button" className="py-1 text-[var(--danger)] hover:underline" onClick={() => void stop(g)}>
                          {g.setOn === todayIso() ? 'Remove' : 'Stop'}
                        </button>
                      </div>
                    )}
                  </GoalRow>
                ))}
              </ul>
              <Freshness list={list} />
            </>
          )}
          {adding ? (
            <GoalForm list={{ ...list, measures: free }} onCancel={() => setAdding(false)}
              onSave={async (measure, target, by) => { set(await api.addMeetingGoal(employeeId, measure, target, by)); setAdding(false); }} />
          ) : free.length > 0 && (
            <button type="button" className="btn-ghost mt-3" onClick={() => setAdding(true)}>{current.length ? 'Add another goal' : 'Set a goal'}</button>
          )}
        </>
      )}
      <PastGoals list={list} />
      {error && <p className="mt-2 text-[var(--danger)]">{error}</p>}
    </section>
  );
}

/** Not a form element: it sits inside the meeting's own form, which has its own Save. */
function GoalForm({ list, goal, onSave, onCancel }: {
  list: GoalList;
  goal?: MeetingGoal;
  onSave: (measure: GoalMeasure, target: number, by: string) => Promise<void>;
  onCancel: () => void;
}) {
  const [measure, setMeasure] = useState<GoalMeasure>(goal?.measure ?? list.measures[0].measure);
  const [target, setTarget] = useState(goal ? String(goal.target) : '');
  const [by, setBy] = useState<string | null>(goal?.reachBy ?? addDays(todayIso(), DEFAULT_WEEKS * 7));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const picked = list.measures.find((m) => m.measure === measure);
  const amount = Number(target);

  async function save() {
    if (!(amount > 0) || !by) return;
    setBusy(true);
    setError(null);
    try {
      await onSave(measure, amount, by);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save that goal');
      setBusy(false);
    }
  }

  // Enter saves the goal, not the whole meeting.
  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key !== 'Enter' || !(e.target instanceof HTMLInputElement)) return;
    e.preventDefault();
    void save();
  };

  return (
    <div className="mt-3 space-y-3 rounded-xl bg-[var(--surface-2)] p-4" onKeyDown={onKeyDown}>
      <div className="grid gap-3 sm:grid-cols-3">
        {goal ? null : (
          <label className="block">
            <span className="mb-1 block font-semibold opacity-80">Goal for</span>
            <select className="input cursor-pointer" value={measure} onChange={(e) => setMeasure(e.target.value as GoalMeasure)}>
              {list.measures.map((m) => <option key={m.measure} value={m.measure}>{m.label}</option>)}
            </select>
          </label>
        )}
        <label className="block">
          <span className="mb-1 block font-semibold opacity-80">Each week{picked && picked.unit !== 'NUMBER' ? ', in dollars' : ''}</span>
          <input className="input" inputMode="decimal" value={target}
            onChange={(e) => { if (/^\d*\.?\d{0,2}$/.test(e.target.value)) setTarget(e.target.value); }} />
          {!goal && picked?.latest && (
            <span className="mt-1 block text-xs opacity-60">
              {showReviewNumber(picked, picked.latest.value)} the week of {weekRangeLabel(picked.latest.weekStart)}
            </span>
          )}
        </label>
        <DateField label="Reach it by" value={by} onChange={setBy} />
      </div>
      <div className="flex gap-2">
        <button type="button" className="btn" disabled={busy || !(amount > 0) || !by} onClick={() => void save()}>
          {busy ? 'Saving…' : goal ? 'Save goal' : 'Add goal'}
        </button>
        <button type="button" className="btn-ghost" onClick={onCancel}>Cancel</button>
      </div>
      {error && <p className="text-[var(--danger)]">{error}</p>}
    </div>
  );
}

/** The employee's own switch for goal reminders: the same one as on My account. */
export function GoalReminderSwitch() {
  const [on, setOn] = useState<boolean | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.notificationChoices()
      .then((all) => setOn(all.find((c) => c.kind === 'GOAL_REMINDERS')?.on ?? null))
      .catch(() => {});
  }, []);

  if (on === null) return null;

  async function toggle() {
    setBusy(true);
    setError(null);
    try {
      const all = await api.setNotificationChoice('GOAL_REMINDERS', !on);
      setOn(all.find((c) => c.kind === 'GOAL_REMINDERS')?.on ?? null);
    } catch (e) {
      setError(e instanceof Error ? e.message : "That didn't save. Try again in a moment.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mt-3 border-t border-[var(--border)] pt-3">
      <div className="flex items-center justify-between gap-4">
        <div className="min-w-0">
          <div className="text-sm font-semibold">Goal reminders</div>
          <div className="text-xs opacity-70">
            At 8am on days you work, where you are against your goals. To get them on your phone, turn on notifications there in My account.
          </div>
        </div>
        <button type="button" role="switch" aria-checked={on} aria-label="Goal reminders" disabled={busy} onClick={() => void toggle()}
          className={`w-16 shrink-0 rounded-full border px-3 py-1.5 text-sm font-semibold disabled:opacity-60 ${
            on ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-ink)]' : 'border-[var(--border)] bg-[var(--surface)]'}`}>
          {on ? 'On' : 'Off'}
        </button>
      </div>
      {error && <p className="mt-2 text-sm text-[var(--danger)]">{error}</p>}
    </div>
  );
}
