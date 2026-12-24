'use client';

import { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { api } from '@/src/lib/api';
import { STATUS_LABEL, type EmployeeInfoPeople, type EmployeeInfoRow } from '@/src/lib/employeeInfo';
import { onSchedule, roleLabel } from '@/src/lib/roles';
import { useDialogs } from '@/src/components/Dialogs';

/** What's still needed from someone, in words. */
function waitingOn(p: EmployeeInfoRow): string {
  if (p.invitePending) return "Hasn't opened their link";
  if (p.termsWaiting) return 'Terms to sign';
  return '';
}

/** Everyone's onboarding at a glance. Who can open it is on Settings; only owners can ask or add. */
export default function EmployeeInfoPage() {
  const dialogs = useDialogs();
  const [data, setData] = useState<EmployeeInfoPeople | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const load = useCallback(() => { api.employeeInfoPeople().then(setData).catch((e) => setError(e.message)); }, []);
  useEffect(load, [load]);

  if (!data) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const toAsk = data.people.filter((p) => p.status === 'NOT_ASKED' && onSchedule(p.role)).length;

  async function askEveryone() {
    if (!(await dialogs.confirm({
      title: 'Ask everyone to fill theirs out?',
      message: 'Everyone who hasn\'t been asked or finished gets a notification and a card on their Home page. What you already have for them is filled in.',
      confirmLabel: 'Ask everyone',
    }))) return;
    setError(null);
    try {
      const { asked } = await api.askEveryoneForInfo();
      setNotice(`Asked ${asked} ${asked === 1 ? 'person' : 'people'}.`);
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
    }
  }

  return (
    <div>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-3xl font-extrabold tracking-tight">Employee info</h1>
        {data.canEdit && (
          <div className="flex flex-wrap gap-2">
            {toAsk > 0 && <button className="btn-ghost" onClick={() => void askEveryone()}>Ask everyone</button>}
            <Link href="/admin/team/new" className="btn">Add employee</Link>
          </div>
        )}
      </div>
      <p className="mt-1 text-sm opacity-70">
        {data.canEdit ? 'Personal information, emergency contacts, favorite things, and hiring terms. Open someone to see or fill in theirs.'
          : 'Open someone to see what the owner lets you see.'}
      </p>
      {data.canEdit && !data.idsReady && (
        <p className="mt-4 border-2 border-[var(--warn)] bg-[var(--surface)] p-3 text-sm">
          SSN, passport, and license numbers aren&apos;t being collected yet. Add EMPLOYEE_INFO_KEY to the server to turn them on.
        </p>
      )}
      {error && <p role="alert" className="mt-4 text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p role="status" className="mt-4 text-sm font-semibold text-[var(--success)]">{notice}</p>}

      <ul className="card mt-6 divide-y divide-[var(--rule)]">
        {data.people.map((p) => (
          <li key={p.userId}>
            <Link href={`/employee-info/${p.userId}`} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 px-4 py-3 text-sm hover:bg-[var(--surface-2)]">
              <span>
                <span className="block font-bold">{p.name}</span>
                <span className="text-[var(--muted)]">{roleLabel(p.role)}</span>
              </span>
              <span className="text-right">
                <span className={`block font-semibold ${p.status === 'COMPLETE' ? 'text-[var(--success)]' : ''}`}>{STATUS_LABEL[p.status]}</span>
                <span className="text-[var(--muted)]">{[waitingOn(p), p.idsStored ? 'Not marked entered in ADP' : ''].filter(Boolean).join('. ')}</span>
              </span>
            </Link>
          </li>
        ))}
        {data.people.length === 0 && <li className="px-4 py-3 text-sm">Nobody to show.</li>}
      </ul>
    </div>
  );
}
