'use client';

import { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { api, type CallInView } from '@/src/lib/api';
import CallInList from '@/src/components/CallInList';
import { addDays, todayIso } from '@/src/lib/schedule';

/** On an Employee info profile, for people allowed to track call ins: this person's call ins, newest first. */
export default function CallInsCard({ userId, name }: { userId: number; name: string }) {
  const [items, setItems] = useState<CallInView[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    api.callIns(userId).then((r) => setItems(r.callIns)).catch((e) => setError(e instanceof Error ? e.message : 'Could not load'));
  }, [userId]);
  useEffect(load, [load]);

  const since = addDays(todayIso(), -90);
  const recent = (items ?? []).filter((c) => c.date >= since).length;

  return (
    <section className="card p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-extrabold">Call ins</h2>
        <Link href={`/call-ins?employee=${userId}`} className="btn-ghost inline-block">Log a call in</Link>
      </div>
      {!items ? (
        <p className="mt-2 text-sm opacity-60">{error ?? 'Loading…'}</p>
      ) : (
        <>
          <p className="mt-1 text-sm opacity-70">
            {items.length === 0
              ? `${name} has no call ins.`
              : `${items.length} in all, ${recent} in the last 90 days.`}
          </p>
          {items.length > 0 && (
            <div className="mt-2">
              <CallInList items={items} showName={false} onRemoved={load} />
            </div>
          )}
        </>
      )}
    </section>
  );
}
