'use client';

import { useState } from 'react';
import { api, type Todo, type TodoPerson } from '@/src/lib/api';
import { formatDateTime } from '@/src/lib/format';

/** Everyone this to-do has moved between, and who moved it. */
export function TransferHistory({ todo }: { todo: Todo }) {
  if (todo.transfers.length === 0) return null;
  return (
    <span className="block text-xs opacity-70">
      {todo.transfers.map((t) => (
        <span key={t.id} className="block">Transferred from {t.fromName} to {t.toName} by {t.byName}, {formatDateTime(t.at)}</span>
      ))}
    </span>
  );
}

/** Managers and up: move an unfinished to-do to someone else's list. */
export default function TransferTodo({ todo, people, onDone }: { todo: Todo; people: TodoPerson[]; onDone: (t: Todo) => void }) {
  const [open, setOpen] = useState(false);
  const [to, setTo] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  if (todo.completedAt) return null;

  function close() {
    setOpen(false);
    setTo('');
    setError(null);
  }

  async function transfer() {
    setBusy(true);
    setError(null);
    try {
      const moved = await api.transferTodo(todo.id, Number(to));
      close();
      onDone(moved);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not transfer that');
    } finally {
      setBusy(false);
    }
  }

  if (!open) return <button type="button" className="text-sm font-bold hover:underline" onClick={() => setOpen(true)}>Transfer</button>;
  return (
    <div className="w-full pb-1">
      <div className="flex flex-wrap items-center gap-2">
        <select className="input w-full cursor-pointer sm:w-64" aria-label={`Transfer "${todo.text}" to`} value={to} onChange={(e) => setTo(e.target.value)}>
          <option value="">Transfer to</option>
          {people.filter((p) => p.userId !== todo.assigneeId).map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
        </select>
        <button type="button" className="btn" disabled={busy || !to} onClick={() => void transfer()}>{busy ? 'Transferring…' : 'Transfer'}</button>
        <button type="button" className="btn-ghost" onClick={close}>Cancel</button>
      </div>
      {error && <p role="alert" className="mt-1 text-sm text-[var(--danger)]">{error}</p>}
    </div>
  );
}
