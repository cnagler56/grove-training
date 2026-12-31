'use client';

import { useState } from 'react';
import type { Todo, TodoHistory as History, TodoTransfer } from '@/src/lib/api';
import { formatDateTime } from '@/src/lib/format';
import TodoChecklist, { TodoDue } from './TodoChecklist';
import { TransferHistory } from './TransferTodo';

const SHOWN = 20;

/**
 * Finished to-dos, latest first: your own (uncheck one to put it back on your list), the ones you
 * assigned, birthday and anniversary ones, and the record of transfers.
 */
export default function TodoHistory({ history, transfers, transfersNote, onPutBack, onDelete, onDeleteAll, canDeleteCelebrations }: {
  history: History | null;
  transfers: TodoTransfer[];
  transfersNote: string;
  onPutBack: (t: Todo) => void;
  onDelete: (t: Todo, part: keyof History) => void;
  onDeleteAll: (part: keyof History) => void;
  canDeleteCelebrations: boolean;
}) {
  if (!history) return <section className="card p-5"><p className="text-sm opacity-60">Loading…</p></section>;
  return (
    <>
      <section className="card p-5">
        <Heading title="Done by me" onDeleteAll={history.mine.length > 0 ? () => onDeleteAll('mine') : undefined} />
        {history.mine.length === 0 ? (
          <p className="mt-2 text-sm opacity-80">Nothing done yet.</p>
        ) : (
          <>
            <p className="mt-1 text-sm opacity-70">Uncheck one to put it back on your list.</p>
            <More items={history.mine}>{(shown) => <TodoChecklist todos={shown} onChange={onPutBack} actions={(t) => <DeleteButton onClick={() => onDelete(t, 'mine')} />} />}</More>
          </>
        )}
      </section>
      <DoneByOthers title="Assigned by me" todos={history.assigned}
        onDelete={(t) => onDelete(t, 'assigned')} onDeleteAll={() => onDeleteAll('assigned')} />
      <DoneByOthers title="Birthdays and anniversaries" todos={history.celebrations}
        onDelete={canDeleteCelebrations ? (t) => onDelete(t, 'celebrations') : undefined}
        onDeleteAll={canDeleteCelebrations ? () => onDeleteAll('celebrations') : undefined} />
      {transfers.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Transfer record</h2>
          <p className="mt-1 text-sm opacity-70">{transfersNote}</p>
          <ul className="mt-2 max-h-96 divide-y divide-[var(--border)] overflow-y-auto text-sm">
            {transfers.map((t) => (
              <li key={t.id} className="py-3">
                <p className="break-words font-semibold">{t.text}</p>
                <p>From {t.fromName} to {t.toName}</p>
                <p className="text-xs opacity-60">By {t.byName}, {formatDateTime(t.at)}</p>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}

function Heading({ title, onDeleteAll }: { title: string; onDeleteAll?: () => void }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <h2 className="text-lg font-extrabold">{title}</h2>
      {onDeleteAll && (
        <button type="button" className="shrink-0 text-sm font-semibold text-[var(--danger)] hover:underline"
          aria-label={`Delete all: ${title}`} onClick={onDeleteAll}>Delete all</button>
      )}
    </div>
  );
}

const DeleteButton = ({ onClick }: { onClick: () => void }) => (
  <button type="button" className="shrink-0 text-xs font-semibold text-[var(--danger)] hover:underline" onClick={onClick}>Delete</button>
);

function DoneByOthers({ title, todos, onDelete, onDeleteAll }: {
  title: string; todos: Todo[]; onDelete?: (t: Todo) => void; onDeleteAll?: () => void;
}) {
  if (todos.length === 0) return null;
  return (
    <section className="card p-5">
      <Heading title={title} onDeleteAll={onDeleteAll} />
      <More items={todos}>
        {(shown) => (
          <ul className="mt-2 divide-y divide-[var(--border)] text-sm">
            {shown.map((t) => (
              <li key={t.id} className="flex items-start justify-between gap-3 py-3">
                <div className="min-w-0">
                  <p className="break-words font-semibold">{t.text}</p>
                  <TodoDue todo={t} />
                  {t.completedAt && (
                    <p className="text-xs font-semibold text-[var(--success)]">Done {formatDateTime(t.completedAt)} by {t.assigneeName}</p>
                  )}
                  <TransferHistory todo={t} />
                </div>
                {onDelete && <DeleteButton onClick={() => onDelete(t)} />}
              </li>
            ))}
          </ul>
        )}
      </More>
    </section>
  );
}

/** The first few of a long list, with a button for the rest. */
function More({ items, children }: { items: Todo[]; children: (shown: Todo[]) => React.ReactNode }) {
  const [all, setAll] = useState(false);
  return (
    <>
      {children(all ? items : items.slice(0, SHOWN))}
      {!all && items.length > SHOWN && (
        <button type="button" className="mt-2 text-sm font-semibold text-[var(--accent-strong)] hover:underline" onClick={() => setAll(true)}>
          Show {items.length - SHOWN} more
        </button>
      )}
    </>
  );
}
