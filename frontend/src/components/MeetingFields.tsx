import DateField from './DateField';
import { todayIso } from '@/src/lib/schedule';

export const MAX_MEETING_NOTES = 4000;

/** The date and notes of a meeting, with a plain reminder of who will read them. */
export default function MeetingFields({ employeeName, date, notes, onDate, onNotes }: {
  /** Blank until an employee is picked. */
  employeeName: string;
  date: string | null;
  notes: string;
  onDate: (iso: string | null) => void;
  onNotes: (text: string) => void;
}) {
  return (
    <>
      <div className="sm:max-w-xs">
        <DateField label="Date you met" value={date} onChange={onDate} max={todayIso()} />
      </div>
      <p className="rounded-xl bg-[var(--accent-soft)] px-4 py-3 text-sm">
        <b>{employeeName || 'The employee'} will see these notes.</b>{' '}
        So will owners, and any manager assigned to meet with them later.
      </p>
      <label className="block text-sm">
        <span className="mb-1 block font-semibold opacity-80">What did you discuss?</span>
        <textarea className="input min-h-40" maxLength={MAX_MEETING_NOTES} value={notes} required
          onChange={(e) => onNotes(e.target.value)}
          placeholder="What's going well, what to work on, and what you agreed to do next" />
      </label>
    </>
  );
}
