'use client';

import { useState } from 'react';
import type { TimeOffRequest } from '@/src/lib/api';
import DateField from '@/src/components/DateField';

/** The employee's answer to a request that came back: new dates, a reply, or both. `onSend` says whether it went. */
export default function TimeOffResend({ r, busy, onSend, onSent, onCancel }: {
  r: TimeOffRequest;
  busy: boolean;
  onSend: (start: string, end: string, reply: string | null) => Promise<boolean>;
  onSent: () => void;
  /** Take the whole request back. */
  onCancel: () => void;
}) {
  const [start, setStart] = useState<string | null>(r.startDate);
  const [end, setEnd] = useState<string | null>(r.endDate === r.startDate ? null : r.endDate);
  const [reply, setReply] = useState('');
  const changed = !!start && (start !== r.startDate || (end ?? start) !== r.endDate);

  async function send(e: React.FormEvent) {
    e.preventDefault();
    if (start && (changed || reply.trim()) && await onSend(start, end ?? start, reply.trim() || null)) onSent();
  }

  return (
    <form onSubmit={send} className="basis-full space-y-3 rounded-lg border border-[var(--border)] p-4">
      <div className="grid gap-3 sm:grid-cols-2">
        <DateField label="First day off" value={start} onChange={setStart} />
        <DateField label="Last day off" value={end} onChange={setEnd} hint="Leave blank for just one day" />
      </div>
      <label className="block text-sm">
        <span className="mb-1 block font-semibold opacity-80">Your reply{changed ? ' (optional)' : ''}</span>
        <textarea className="input min-h-16" value={reply} maxLength={500} onChange={(e) => setReply(e.target.value)}
          placeholder={`Answer ${r.decidedByName ?? 'your manager'}`} />
      </label>
      <p className="text-xs opacity-70">Change the dates, write a reply, or both. It goes back to be approved.</p>
      <div className="flex gap-2">
        <button type="submit" className="btn" disabled={busy || !start || (!changed && !reply.trim())}>{busy ? 'Sending…' : 'Send again'}</button>
        <button type="button" className="btn-ghost" disabled={busy} onClick={onCancel}>Cancel request</button>
      </div>
    </form>
  );
}
