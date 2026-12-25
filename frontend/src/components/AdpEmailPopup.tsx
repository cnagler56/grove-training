'use client';

import { useEffect, useState } from 'react';
import { usePathname } from 'next/navigation';
import { api } from '@/src/lib/api';
import type { EmployeeInfo } from '@/src/lib/employeeInfo';
import { formatDate } from '@/src/lib/format';
import { useUser } from '@/src/lib/UserContext';

const SHOWN_KEY = 'grove_adp_popup_shown_for';

/** New hires, each time they open the site after their ADP invite was sent, until they open their link or say they found the email. */
export default function AdpEmailPopup() {
  const { user, loading } = useUser();
  const pathname = usePathname();
  const [info, setInfo] = useState<EmployeeInfo | null>(null);
  const [step, setStep] = useState<'ask' | 'got' | 'missing'>('ask');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const userId = user && user.roles !== 'CUSTOMER' && user.roles !== 'OWNER' ? user.userId : null;

  useEffect(() => {
    if (loading) return;
    try {
      if (userId === null) { sessionStorage.removeItem(SHOWN_KEY); return; }
      if (sessionStorage.getItem(SHOWN_KEY) === String(userId)) return;
    } catch { if (userId === null) return; }
    api.myInfo().then((i) => {
      if (!i.adpStep || !i.adpSentAt || i.adpGotAt || i.adpDoneAt) return;
      try { sessionStorage.setItem(SHOWN_KEY, String(userId)); } catch { /* It may show again on reload. */ }
      setStep('ask');
      setInfo(i);
    }).catch(() => {});
  }, [userId, loading]);

  if (!info || userId !== info.userId) return null;

  async function got() {
    setBusy(true);
    setError(null);
    try {
      await api.gotAdpEmail();
      setStep('got');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4 print:hidden">
      <div role="dialog" aria-modal="true" aria-labelledby="adp-popup-title" className="card w-full max-w-md space-y-4 p-6 text-sm">
        <h2 id="adp-popup-title" className="text-lg font-extrabold">
          {step === 'got' ? 'Great, open it next' : step === 'missing' ? 'Still looking?' : info.adpLink ? 'Set up your payroll with ADP' : 'Look for an email from ADP'}
        </h2>
        {step === 'ask' && info.adpLink && (
          <p>ADP runs our payroll. Open their site to add your tax and direct deposit information. When you&apos;ve finished, come back and mark it finished in your information.</p>
        )}
        {step === 'ask' && !info.adpLink && (
          <p>
            ADP runs our payroll. They emailed <span className="break-all font-semibold">{info.email}</span> on {formatDate(info.adpSentAt)} with
            a link to add your tax and direct deposit information. Have you found it?
          </p>
        )}
        {step === 'got' && <p>Follow the link in the email. When you&apos;ve finished, mark it finished under {pathname.startsWith('/onboarding') ? 'Payroll setup on this page' : 'Payroll setup in your information'}.</p>}
        {step === 'missing' && <p>Check your spam or junk folder for anything from ADP. If it isn&apos;t there, tell your manager so it can be sent again. We&apos;ll ask you again next time.</p>}
        {error && <p role="alert" className="text-[var(--danger)]">{error}</p>}
        <div className="flex flex-wrap gap-2">
          {step === 'ask' && info.adpLink ? (
            <>
              <a className="btn inline-flex items-center" href={info.adpLink} target="_blank" rel="noopener noreferrer"
                onClick={() => { api.gotAdpEmail().catch(() => {}); setInfo(null); }}>Open ADP</a>
              <button className="btn-ghost" onClick={() => setInfo(null)}>Later</button>
            </>
          ) : step === 'ask' ? (
            <>
              <button className="btn" autoFocus disabled={busy} onClick={() => void got()}>{busy ? 'Saving…' : 'Yes, I got the email'}</button>
              <button className="btn-ghost" disabled={busy} onClick={() => setStep('missing')}>Not yet</button>
            </>
          ) : <button className="btn" autoFocus onClick={() => setInfo(null)}>Close</button>}
        </div>
      </div>
    </div>
  );
}
