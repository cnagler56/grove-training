import Link from 'next/link';
import type { PendingWeek } from '@/src/lib/api';
import { formatDateTime } from '@/src/lib/format';
import { weekRangeLabel } from '@/src/lib/schedule';

/**
 * Submitted schedules on a reviewer's to-do list. There's no box to check: saying it looks
 * good or sending it back is what takes it off. Used on the To-do page and in the pop-up.
 */
export default function ScheduleTodos({ weeks, onOpen }: { weeks: PendingWeek[]; onOpen?: () => void }) {
  if (weeks.length === 0) return null;
  return (
    <ul className="divide-y divide-[var(--border)] border-b border-[var(--border)] last:border-b-0">
      {weeks.map((w) => (
        <li key={w.weekStart} className="flex items-center justify-between gap-3 py-3 text-sm">
          <span className="min-w-0">
            <span className="block break-words font-semibold">Review the schedule for {weekRangeLabel(w.weekStart)}</span>
            {w.submittedByName && <span className="block text-xs opacity-60">From {w.submittedByName}, {formatDateTime(w.submittedAt)}</span>}
          </span>
          <Link href={`/schedule/edit?week=${w.weekStart}`} className="btn-ghost shrink-0" onClick={onOpen}>Review</Link>
        </li>
      ))}
    </ul>
  );
}
