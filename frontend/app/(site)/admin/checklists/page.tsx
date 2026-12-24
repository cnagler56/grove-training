'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { api } from '@/src/lib/api';
import type { Checklists } from '@/src/lib/checklists';
import { formatDate } from '@/src/lib/format';
import { roleLabel } from '@/src/lib/roles';

/** Managers and up: every stylist's new hire checklist and how far along it is. */
export default function ChecklistsPage() {
  const router = useRouter();
  const [data, setData] = useState<Checklists | null>(null);
  const [pick, setPick] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => { api.checklists().then(setData).catch((e) => setError(e.message)); }, []);

  if (!data) return <p className="opacity-60">{error ?? 'Loading…'}</p>;

  async function start(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.startChecklist(Number(pick));
      router.push(`/admin/checklists/${pick}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start it');
      setBusy(false);
    }
  }

  return (
    <div className="mx-auto max-w-3xl">
      <h1 className="text-3xl font-extrabold tracking-tight">New hire checklists</h1>
      <p className="mt-1 text-sm opacity-70">For stylists. New stylists get one when they&apos;re added.</p>
      {error && <p role="alert" className="mt-4 text-sm text-[var(--danger)]">{error}</p>}

      <ul className="card mt-6 divide-y divide-[var(--rule)]">
        {data.started.map((c) => (
          <li key={c.userId}>
            <Link href={`/admin/checklists/${c.userId}`} className="block px-4 py-3 text-sm hover:bg-[var(--surface-2)]">
              <span className="flex flex-wrap items-baseline justify-between gap-x-4">
                <span className="font-bold">{c.name}</span>
                <span className={`font-semibold ${c.done === c.total ? 'text-[var(--success)]' : ''}`}>
                  {c.done === c.total ? 'Complete' : `${c.done} of ${c.total} done`}
                </span>
              </span>
              <span className="text-[var(--muted)]">{roleLabel(c.role)}, started {formatDate(c.startedAt)}</span>
              <Progress done={c.done} total={c.total} />
            </Link>
          </li>
        ))}
        {data.started.length === 0 && <li className="px-4 py-3 text-sm">No checklists yet.</li>}
      </ul>

      {data.notStarted.length > 0 && (
        <form onSubmit={start} className="card mt-4 p-5">
          <h2 className="text-lg font-extrabold">Start one for someone else</h2>
          <div className="mt-4 flex flex-wrap gap-2">
            <select className="input w-auto min-w-52" aria-label="Employee" value={pick} onChange={(e) => setPick(e.target.value)} required>
              <option value="">Pick a stylist</option>
              {data.notStarted.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
            </select>
            <button className="btn" disabled={busy || !pick}>{busy ? 'Starting…' : 'Start checklist'}</button>
          </div>
        </form>
      )}
    </div>
  );
}

function Progress({ done, total }: { done: number; total: number }) {
  return (
    <span className="mt-2 block h-1.5 bg-[var(--surface-2)]" aria-hidden="true">
      <span className="block h-full bg-[var(--accent)]" style={{ width: `${(done / total) * 100}%` }} />
    </span>
  );
}
