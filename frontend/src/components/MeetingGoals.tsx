'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import { api, type GoalList, type GoalMeasure, type GoalStanding, type MeetingGoal } from '@/src/lib/api';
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

const STANDING: Record<GoalStanding, [string, string]> = {
  STARTED: ['Just started', 'opacity-70'],
  ON_TRACK: ['On track', 'text-[var(--success)]'],
  CLOSE: ['Close', 'text-[var(--warn)]'],
  BEHIND: ['Behind', 'text-[var(--danger)]'],
  MET: ['Met', 'text-[var(--success)]'],
  MISSED: ['Not met', 'text-[var(--danger)]'],
};

export function Standing({ goal: g }: { goal: MeetingGoal }) {
  if (!g.standing) return null;
  const [label, color] = STANDING[g.standing];
  return <span className={`font-bold ${color}`}>{label}</span>;
}

/** Never rounded up to a goal it isn't at yet. */
export const showAverage = (g: MeetingGoal) => showReviewNumber(g, g.unit === 'MONEY' ? Math.floor(g.average!)
  : g.unit === 'NUMBER' ? Math.floor(g.average! * 10) / 10 : g.average!);

/** "Averaging $1,520 a week. Needs about $1,680 a week for the last 2 weeks." */
export function GoalPace({ goal: g }: { goal: MeetingGoal }) {
  const each = g.rate ? '' : ' a week';
  if (!g.current) {
    return g.average === null ? <>It ended before a full week was in.</> : <>Averaged <b className="tabular-nums">{showAverage(g)}</b>{each}.</>;
  }
  const left = g.weeksLeft === 0 ? `Ends ${formatDate(g.reachBy, false)}.` : g.weeksLeft === 1 ? 'This is the last week.' : `${g.weeksLeft} weeks left.`;
  if (g.average === null) return <>No full week is in yet. {left}</>;
  return (
    <>
      Averaging <b className="tabular-nums">{showAverage(g)}</b>{each}.{' '}
      {g.needed !== null
        ? <span className="tabular-nums">Needs about {showReviewNumber(g, g.needed)} {g.weeksLeft === 1 ? 'this week, the last one.' : `a week for the last ${g.weeksLeft} weeks.`}</span>
        : left}
    </>
  );
}

/** Rounded down, so a total never reads as the goal before it gets there. */
const showDown = (g: MeetingGoal, n: number) => showReviewNumber(g, g.unit === 'CENTS' ? n : Math.floor(n));

/** One goal: the target, this week so far, and the last full week. */
function GoalRow({ goal: g, through, children }: { goal: MeetingGoal; through: string | null; children?: React.ReactNode }) {
  const soFar = g.soFar;
  const left = soFar !== null && !g.rate ? Math.ceil(g.target - soFar) : null;
  return (
    <li className="py-3 text-sm">
      <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
        <span className="font-bold">{g.label}{g.standing && <>: <Standing goal={g} /></>}</span>
        <span className="font-semibold tabular-nums">
          {showReviewNumber(g, g.target)}{g.rate ? ' average' : ' a week'}, {g.current ? 'by' : 'ended'} {formatDate(g.stoppedOn ?? g.reachBy, false)}
        </span>
      </div>
      {(g.current || g.standing) && <p className="mt-1"><GoalPace goal={g} /></p>}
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

/** Goals to look at: for the employee, and with someone's past meetings, where `onStop` lets a manager or owner stop one. */
export default function GoalsView({ list, empty, onStop }: { list: GoalList; empty: string; onStop?: (g: MeetingGoal) => void }) {
  const current = list.goals.filter((g) => g.current);
  return (
    <>
      {current.length === 0 ? <p className="mt-1 text-sm opacity-70">{empty}</p> : (
        <>
          <ul className="divide-y divide-[var(--border)]">
            {current.map((g) => (
              <GoalRow key={g.id} goal={g} through={list.through}>
                {onStop && (
                  <button type="button" className="mt-1.5 py-1 text-xs font-bold text-[var(--danger)] hover:underline"
                    aria-label={`Stop the ${g.label} goal`} onClick={() => onStop(g)}>Stop goal</button>
                )}
              </GoalRow>
            ))}
          </ul>
          <Freshness list={list} />
        </>
      )}
      <PastGoals list={list} />
    </>
  );
}

/** A goal in the meeting's table, to look at. */
export function GoalShown({ goal: g }: { goal: MeetingGoal }) {
  return (
    <>
      <span className="font-bold">{showReviewNumber(g, g.target)}</span>
      <GoalNote goal={g} />
    </>
  );
}

function GoalNote({ goal: g }: { goal: MeetingGoal }) {
  return (
    <span className="block text-[11px]">
      {g.average !== null && <span className="block"><Standing goal={g} /></span>}
      {g.average !== null && <span className="block tabular-nums opacity-70">avg {showAverage(g)}</span>}
      <span className="opacity-70">by {formatDate(g.reachBy, false)}</span>
    </span>
  );
}

type GoalSaving = ReturnType<typeof useGoalSaving>;

/** Saves the goals typed into the meeting's table, one at a time, each as soon as its box is left. */
export function useGoalSaving(employeeId: number | null, employeeName: string, list: GoalList | null, onGoals?: (g: GoalList) => void) {
  const { confirm } = useDialogs();
  const current = list?.goals.filter((g) => g.current) ?? [];
  // One day for the whole list: the furthest one already set, or a few weeks out.
  const latest = current.map((g) => g.reachBy).filter((d) => d > todayIso()).sort().at(-1);
  const [picked, setPicked] = useState<string | null>(null);
  const by = picked ?? latest ?? addDays(todayIso(), DEFAULT_WEEKS * 7);
  const [error, setError] = useState<string | null>(null);
  const queue = useRef<Promise<unknown>>(Promise.resolve());

  /** False if it didn't save; the reason shows under the table. */
  function run(action: () => Promise<GoalList>): Promise<boolean> {
    const next = queue.current.then(async () => {
      setError(null);
      try {
        onGoals?.(await action());
        return true;
      } catch (e) {
        setError(e instanceof Error ? e.message : 'Could not save that goal');
        return false;
      }
    });
    queue.current = next;
    return next;
  }

  async function save(measure: GoalMeasure, goal: MeetingGoal | undefined, target: number) {
    if (!employeeId) return false;
    return run(() => (goal
      ? api.changeMeetingGoal(goal.id, target, goal.reachBy > todayIso() ? goal.reachBy : by)
      : api.addMeetingGoal(employeeId, measure, target, by)));
  }

  /** Clearing a box: the goal goes away, once they've said yes. */
  async function stop(g: MeetingGoal) {
    const isNew = g.setOn === todayIso();
    if (!(await confirm({
      title: `${isNew ? 'Remove' : 'Stop'} the ${g.label} goal?`,
      message: isNew ? `${employeeName} won't see it anymore.` : `It moves to ${employeeName}'s past goals, and reminders about it stop.`,
      confirmLabel: isNew ? 'Remove goal' : 'Stop goal',
      danger: true,
    }))) return false;
    return run(() => api.stopMeetingGoal(g.id));
  }

  /** A new day moves every goal in the list to it, and any added after. */
  function changeDate(day: string | null) {
    if (!day) return;
    setPicked(day);
    setError(null);
    for (const g of current) {
      if (g.reachBy !== day) void run(() => api.changeMeetingGoal(g.id, g.target, day));
    }
  }

  return { by, error, save, stop, changeDate };
}

/** A blank in the meeting's table. Typing a number sets the goal, a new number changes it, and clearing it stops it. */
export function GoalInput({ measure: m, goal, last, saving }: {
  measure: GoalList['measures'][number];
  goal?: MeetingGoal;
  /** The one before, when it ended not long ago: how it went, while deciding on the next. */
  last?: MeetingGoal;
  saving: GoalSaving;
}) {
  const saved = !goal ? '' : m.unit === 'CENTS' ? goal.target.toFixed(2) : String(goal.target);
  const [text, setText] = useState(saved);
  const [busy, setBusy] = useState(false);
  const allowed = m.unit === 'NUMBER' ? /^\d*$/ : /^\d*\.?\d{0,2}$/;

  async function leave() {
    if (busy || (text === '' ? !goal : Number(text) === goal?.target)) return;
    setBusy(true);
    const done = text === '' ? await saving.stop(goal!) : await saving.save(m.measure, goal, Number(text));
    // Kept their goal after all: put its number back. A number that didn't save stays, to fix.
    if (!done && text === '') setText(saved);
    setBusy(false);
  }

  return (
    <>
      <span className="flex items-center justify-end gap-1">
        {m.unit !== 'NUMBER' && <span className="opacity-60">$</span>}
        <input className="input w-14 px-1.5 py-1 text-right sm:w-20" inputMode={m.unit === 'NUMBER' ? 'numeric' : 'decimal'} maxLength={8}
          aria-label={`${m.label} goal each week${m.unit === 'NUMBER' ? '' : ', in dollars'}`} value={text} readOnly={busy}
          onChange={(e) => { if (allowed.test(e.target.value)) setText(e.target.value); }}
          onBlur={() => void leave()}
          // Enter saves the goal, not the whole meeting.
          onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); e.currentTarget.blur(); } }} />
      </span>
      {busy ? <span className="block text-[11px] opacity-70">Saving…</span> : goal ? <GoalNote goal={goal} /> : last && (
        <span className="block text-[11px]">
          <span className="block tabular-nums opacity-70">Last: {showReviewNumber(last, last.target)}</span>
          <Standing goal={last} />
        </span>
      )}
    </>
  );
}

/** Under the table: the day to reach the goals by, and anything that went wrong saving one. */
export function GoalDate({ saving, employeeName }: { saving: GoalSaving; employeeName: string }) {
  return (
    <div className="mt-3 space-y-2">
      {saving.error && <p className="font-semibold text-[var(--danger)]">{saving.error}</p>}
      <div className="sm:ml-auto sm:max-w-52">
        <DateField label="Reach the goals by" value={saving.by} onChange={saving.changeDate} />
      </div>
      <p className="text-xs opacity-60 sm:text-right">
        Each goal saves when you leave its box, and {employeeName} sees it right away. Clear a box to stop that goal.
      </p>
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
            At 8am on days you work, your targets for the day. To get them on your phone, turn on notifications there in My account.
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
