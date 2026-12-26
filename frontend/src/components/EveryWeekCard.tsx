'use client';

import { useEffect, useState } from 'react';
import { api, type MyStats } from '@/src/lib/api';
import EveryWeekTable from '@/src/components/EveryWeekTable';

/**
 * On an Employee info profile: the employee's "Every week" table from their My week page.
 * Pay rate and tips columns only come for people who can see the Payroll tab.
 */
export default function EveryWeekCard({ userId, name }: { userId: number; name: string }) {
  const [data, setData] = useState<MyStats | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.memberWeeks(userId).then(setData).catch((e) => setError(e instanceof Error ? e.message : 'Could not load'));
  }, [userId]);

  return (
    <section className="card overflow-x-auto">
      <h2 className="px-5 pt-5 text-lg font-extrabold">Every week</h2>
      <p className="px-5 text-xs opacity-60">{name}&apos;s numbers from My week, newest first.</p>
      {!data ? (
        <p className="px-5 pb-5 pt-2 text-sm opacity-60">{error ?? 'Loading…'}</p>
      ) : !data.linked ? (
        <p className="px-5 pb-5 pt-2 text-sm opacity-80">
          Not linked to Salon Ultimate yet. Pick their Salon Ultimate name under Account to see their weeks.
        </p>
      ) : data.weeks.length === 0 ? (
        <p className="px-5 pb-5 pt-2 text-sm opacity-80">No weeks yet.</p>
      ) : (
        <div className="pb-2">
          <EveryWeekTable weeks={data.weeks} />
        </div>
      )}
    </section>
  );
}
