'use client';

import Link from 'next/link';
import { useOpenTodos, useSchedulesToReview } from '@/src/lib/useOpenTodos';
import TodoChecklist from './TodoChecklist';

const SHOWN = 5;

/** Owners: right under the greeting, since the business and goals cards come before the list itself. */
export function TodosHomeLine() {
  const count = useOpenTodos(true).length + useSchedulesToReview(true).length;
  if (count === 0) return null;
  return (
    <Link href="/todos" className="card flex items-center justify-between gap-3 border-2 border-[var(--accent)] bg-[var(--accent-soft)] px-5 py-3 hover:underline">
      <span className="font-extrabold">You have {count} {count === 1 ? 'to-do' : 'to-dos'}</span>
      <span className="shrink-0 text-sm font-semibold text-[var(--accent-strong)]">See them</span>
    </Link>
  );
}

/** Home page: what's left on your to-do list, soonest due first. Hidden when there's nothing. */
export default function TodosHomeCard() {
  const todos = useOpenTodos(true);
  if (todos.length === 0) return null;
  const more = todos.length - SHOWN;
  return (
    <section className="card border-2 border-[var(--accent)] p-5">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-lg font-extrabold">Your to-do list</h2>
        <Link href="/todos" className="text-sm font-semibold text-[var(--accent-strong)] hover:underline">Open To-do page</Link>
      </div>
      {/* Checking one off refreshes the list, so it leaves the card. */}
      <div className="mt-1"><TodoChecklist todos={todos.slice(0, SHOWN)} onChange={() => {}} /></div>
      {more > 0 && <p className="text-sm font-semibold opacity-70">And {more} more on the To-do page.</p>}
    </section>
  );
}
