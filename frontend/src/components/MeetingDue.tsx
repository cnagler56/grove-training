import type { MeetingAssignment, MeetingFrequency } from '@/src/lib/api';
import { formatDate } from '@/src/lib/format';

export const frequencyLabel = (f: MeetingFrequency) => (f === 'WEEKLY' ? 'Weekly' : 'Monthly');

function dueText(a: MeetingAssignment): string {
  switch (a.status) {
    case 'OVERDUE': return `Overdue, was due ${formatDate(a.nextDue, false)}`;
    case 'DUE_TODAY': return 'Due today';
    case 'ON_LEAVE': return 'On leave, nothing due';
    case 'NEEDS_MANAGER': return 'Needs a new manager';
    default: return `Due ${formatDate(a.nextDue, false)}`;
  }
}

/** When an employee meeting is due, in red once it's late or no one can hold it. */
export default function MeetingDue({ item }: { item: MeetingAssignment }) {
  const late = item.status === 'OVERDUE' || item.status === 'NEEDS_MANAGER';
  return (
    <span className={`block text-xs font-semibold ${late ? 'text-[var(--danger)]' : 'opacity-70'}`}>{dueText(item)}</span>
  );
}

/** "Weekly, last met Dec 5". */
export function MeetingRhythm({ item }: { item: MeetingAssignment }) {
  return (
    <span className="block text-xs opacity-60">
      {frequencyLabel(item.frequency)}, {item.lastMeeting ? `last met ${formatDate(item.lastMeeting, false)}` : 'no meetings yet'}
    </span>
  );
}
