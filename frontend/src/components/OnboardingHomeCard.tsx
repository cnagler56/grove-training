'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { api } from '@/src/lib/api';
import type { EmployeeInfo } from '@/src/lib/employeeInfo';

/** Home page: shown until someone who was asked has filled everything out (and signed, if there's something to sign). */
export default function OnboardingHomeCard() {
  const [info, setInfo] = useState<EmployeeInfo | null>(null);
  useEffect(() => {
    api.myInfo().then(setInfo).catch(() => {});
  }, []);

  const answered = !!info?.personalDone && info.emergencyDone && info.favoritesDone;
  const signOnly = answered && info.termsWaiting;
  const adpOnly = answered && !info.termsWaiting;
  if (!info || info.status === 'COMPLETE' || (info.status === 'NOT_ASKED' && !info.termsWaiting)) return null;
  return (
    <section className="card border-2 border-[var(--accent)] p-5">
      <h2 className="text-lg font-extrabold">{signOnly ? 'Hiring terms to sign' : adpOnly ? 'Finish your payroll setup' : 'Fill out your information'}</h2>
      <p className="mt-3 text-sm">
        {signOnly ? 'Please read your hiring terms and sign them.'
          : adpOnly ? info.adpLink && !info.adpGotAt ? 'One step left. Your ADP link is ready, to add your tax and direct deposit information.'
            : info.adpGotAt ? 'One step left. Finish what ADP asks for, then mark it finished.'
            : info.adpSentAt ? 'One step left. Look for an email from ADP with a link to add your tax and direct deposit information.'
            : 'One step left. ADP will email you a link soon. We’ll let you know when to look for it.'
          : 'Your contact information, emergency contact, and favorite things. You can save and finish later.'}
      </p>
      <Link href="/onboarding" className="btn mt-4 inline-block">{info.status === 'IN_PROGRESS' && !signOnly && !adpOnly ? 'Continue' : 'Start'}</Link>
    </section>
  );
}
