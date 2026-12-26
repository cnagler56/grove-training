'use client';

import { useState } from 'react';
import Link from 'next/link';
import { api, type CallInView } from '@/src/lib/api';
import { useDialogs } from '@/src/components/Dialogs';
import { formatDate } from '@/src/lib/format';
import { weekday } from '@/src/lib/schedule';

const DAY_SHORT = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

/** "Mon, Nov 2, 2026". */
const dayAndDate = (iso: string) => `${DAY_SHORT[weekday(iso)]}, ${formatDate(iso)}`;

/**
 * Call ins, newest first: the day, who (optional), the note, and who logged it,
 * with Remove for one logged by mistake. Used on the Call ins tab and Employee info profiles.
 */
export default function CallInList({ items, showName = true, linkNames = false, onRemoved }: {
  items: CallInView[];
  /** Show whose call in it is (off on a person's own profile). */
  showName?: boolean;
  /** Names link to the person's Employee info profile (for people who can open the Employee info page). */
  linkNames?: boolean;
  onRemoved: () => void;
}) {
  const dialogs = useDialogs();
  const [error, setError] = useState<string | null>(null);

  async function remove(c: CallInView) {
    if (!(await dialogs.confirm({
      title: 'Remove this call in?',
      message: `${c.name} on ${dayAndDate(c.date)}. Use this for one logged by mistake.`,
      confirmLabel: 'Remove',
      danger: true,
    }))) return;
    setError(null);
    try {
      await api.deleteCallIn(c.id);
      onRemoved();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not remove it');
    }
  }

  if (items.length === 0) return <p className="text-sm opacity-60">No call ins.</p>;
  return (
    <>
      {error && <p className="mb-2 text-sm text-[var(--danger)]">{error}</p>}
      <ul className="divide-y divide-[var(--border)]">
        {items.map((c) => (
          <li key={c.id} className="flex items-start justify-between gap-3 py-2.5 text-sm">
            <div className="min-w-0">
              <div className="font-bold">
                {dayAndDate(c.date)}
                {showName && (
                  <>
                    <span className="font-normal opacity-50"> · </span>
                    {linkNames
                      ? <Link href={`/employee-info/${c.userId}`} className="hover:underline">{c.name}</Link>
                      : c.name}
                  </>
                )}
              </div>
              {c.note && <div className="mt-0.5 whitespace-pre-wrap">{c.note}</div>}
              {c.loggedByName && <div className="mt-0.5 text-xs opacity-60">Logged by {c.loggedByName}</div>}
            </div>
            <button className="shrink-0 text-xs font-bold text-[var(--danger)] hover:underline" onClick={() => void remove(c)}>
              Remove
            </button>
          </li>
        ))}
      </ul>
    </>
  );
}
