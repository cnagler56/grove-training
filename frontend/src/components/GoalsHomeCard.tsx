'use client';

import Link from 'next/link';
import type { GoalList, MeetingGoal } from '@/src/lib/api';
import { showReviewNumber } from '@/src/lib/reviews';
import { longDayLabel } from '@/src/lib/schedule';
import { GoalPace, Standing, useGoals } from './MeetingGoals';

/** On Home for anyone with goals from their meetings: today's targets, then whether each is on track. */
export default function GoalsHomeCard({ userId }: { userId: number }) {
  const { goals: list } = useGoals(userId);
  const current = list?.goals.filter((g) => g.current) ?? [];
  if (!list || current.length === 0) return null;
  return (
    <section className="card border-2 border-[var(--accent)] p-5">
      <div className="flex items-end justify-between gap-2">
        <h2 className="text-lg font-extrabold">Your goals</h2>
        <Link href="/meetings" className="text-sm font-semibold text-[var(--accent-strong)] hover:underline">See details</Link>
      </div>
      <ThisWeek list={list} current={current} />
      <ul className="mt-3 divide-y divide-[var(--border)] border-t border-[var(--border)] text-sm">
        {current.map((g) => (
          <li key={g.id} className="py-2.5">
            <div className="flex flex-wrap items-baseline justify-between gap-x-3">
              <span className="font-bold">{g.label}</span>
              <Standing goal={g} />
            </div>
            <p className="mt-0.5 opacity-80">
              Goal {showReviewNumber(g, g.target)}{g.rate ? '' : ' a week'}. <GoalPace goal={g} />
            </p>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** Today's targets on a day they work; otherwise what's left this week, or why that isn't known. */
function ThisWeek({ list, current }: { list: GoalList; current: MeetingGoal[] }) {
  const { posted, worksToday, shiftsLeft, waitingFor } = list.plan;
  if (!posted) return <p className="mt-2 text-sm opacity-70">Daily targets show here once this week&apos;s schedule is posted.</p>;
  if (waitingFor.length > 0) {
    return (
      <p className="mt-2 text-sm opacity-70">
        {worksToday ? "Today's targets" : "What's left this week"} will show once the numbers for {waitingFor.map(longDayLabel).join(' and ')} are in.
      </p>
    );
  }
  // Off for the rest of the week: nothing left to aim for.
  if (shiftsLeft === 0) return null;
  const rows = current.map((g) => [g, target(g, worksToday)] as const).filter(([, t]) => t !== null);
  if (rows.length === 0) return null;
  return (
    <div className="mt-3 rounded-xl bg-[var(--accent-soft)] px-4 py-3 text-sm">
      <h3 className="font-extrabold">{worksToday ? "Today's targets" : 'Left this week'}</h3>
      <dl className="mt-1">
        {rows.map(([g, t]) => (
          <div key={g.id} className="flex items-baseline justify-between gap-3 py-0.5">
            <dt>{g.label}</dt>
            <dd className="text-right font-bold tabular-nums">{t}</dd>
          </div>
        ))}
      </dl>
      {!worksToday && <p className="mt-1 text-xs opacity-70">{shiftsLeft === 1 ? 'One shift' : `${shiftsLeft} shifts`} to go.</p>}
    </div>
  );
}

function target(g: MeetingGoal, worksToday: boolean): string | null {
  if (worksToday && g.today !== null) return showReviewNumber(g, g.today);
  if (g.leftThisWeek === null) return null;
  if (g.leftThisWeek === 0) return "This week's goal reached";
  const left = showReviewNumber(g, Math.ceil(g.leftThisWeek));
  return worksToday ? `${left} more this week` : left;
}
