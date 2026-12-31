'use client';

import { useState } from 'react';
import { api, type TimeOffRequest } from '@/src/lib/api';
import { longDayLabel } from '@/src/lib/schedule';

/**
 * Internal notes on a time off request, between owners and general managers. Shows nothing to
 * anyone else (the server doesn't send them). `open` starts with the box showing.
 */
export default function TimeOffNotes({ r, onChanged, open = false }: { r: TimeOffRequest; onChanged: () => void; open?: boolean }) {
  const [text, setText] = useState('');
  const [writing, setWriting] = useState(open);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  if (!r.canNote) return null;

  async function run(action: () => Promise<unknown>) {
    setBusy(true);
    setError(null);
    try {
      await action();
      onChanged();
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function add(e: React.FormEvent) {
    e.preventDefault();
    if (!text.trim()) return;
    if (await run(() => api.addTimeOffNote(r.id, text.trim()))) {
      setText('');
      setWriting(open);
    }
  }

  if (!writing && r.internalNotes.length === 0) {
    return (
      <div className="basis-full">
        <button type="button" className="text-xs font-semibold text-[var(--accent-strong)] hover:underline" onClick={() => setWriting(true)}>Add internal note</button>
      </div>
    );
  }
  return (
    <div className="basis-full rounded-lg bg-[var(--surface-2)] px-3 py-2">
      <div className="text-xs"><b>Internal notes</b> <span className="opacity-70">Only owners and general managers see these. {r.name} doesn&apos;t.</span></div>
      {r.internalNotes.length > 0 && (
        <ul className="mt-1 space-y-1">
          {r.internalNotes.map((n) => (
            <li key={n.id}>
              <span className="whitespace-pre-line break-words"><b>{n.author}:</b> {n.text}</span>
              <span className="ml-2 text-xs opacity-60">{longDayLabel(n.at.slice(0, 10))}</span>
              {n.mine && (
                <button type="button" className="ml-2 text-xs opacity-60 hover:text-[var(--danger)] hover:underline hover:opacity-100" disabled={busy}
                  onClick={() => void run(() => api.deleteTimeOffNote(r.id, n.id))}>Delete note</button>
              )}
            </li>
          ))}
        </ul>
      )}
      {writing ? (
        <form onSubmit={add} className="mt-2 flex flex-wrap gap-2">
          <input className="input min-w-0 flex-1 basis-48 py-1.5" value={text} maxLength={500} onChange={(e) => setText(e.target.value)}
            aria-label={`Internal note about ${r.name}'s request`} placeholder="Write an internal note" />
          <button type="submit" className="btn-ghost" disabled={busy || !text.trim()}>Add note</button>
        </form>
      ) : (
        <button type="button" className="mt-1 text-xs font-semibold text-[var(--accent-strong)] hover:underline" onClick={() => setWriting(true)}>Add another</button>
      )}
      {error && <p className="mt-1 text-xs text-[var(--danger)]">{error}</p>}
    </div>
  );
}
