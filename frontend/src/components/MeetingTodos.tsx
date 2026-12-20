import Link from 'next/link';
import type { MeetingAssignment } from '@/src/lib/api';
import MeetingDue from './MeetingDue';

/**
 * Employee meetings on a manager's to-do list. There's no box to check: recording
 * the meeting is what takes it off. Used on the To-do page and in the pop-up.
 */
export default function MeetingTodos({ meetings, onOpen }: { meetings: MeetingAssignment[]; onOpen?: () => void }) {
  if (meetings.length === 0) return null;
  return (
    <ul className="divide-y divide-[var(--border)] border-b border-[var(--border)] last:border-b-0">
      {meetings.map((m) => (
        <li key={m.id} className="flex items-center justify-between gap-3 py-3 text-sm">
          <span className="min-w-0">
            <span className="block break-words font-semibold">Meet with {m.employeeName}</span>
            <MeetingDue item={m} />
          </span>
          <Link href={`/meetings?employee=${m.employeeId}`} className="btn-ghost shrink-0" onClick={onOpen}>Record meeting</Link>
        </li>
      ))}
    </ul>
  );
}
