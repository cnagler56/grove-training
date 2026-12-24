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

  const signOnly = info?.termsWaiting && info.personalDone && info.emergencyDone && info.favoritesDone;
  if (!info || info.status === 'COMPLETE' || (info.status === 'NOT_ASKED' && !info.termsWaiting)) return null;
  return (
    <section className="card border-2 border-[var(--accent)] p-5">
      <h2 className="text-lg font-extrabold">{signOnly ? 'Hiring terms to sign' : 'Fill out your information'}</h2>
      <p className="mt-3 text-sm">
        {signOnly ? 'Please read your hiring terms and sign them.'
          : 'Your contact information, emergency contact, and favorite things. You can save and finish later.'}
      </p>
      <Link href="/onboarding" className="btn mt-4 inline-block">{info.status === 'IN_PROGRESS' && !signOnly ? 'Continue' : 'Start'}</Link>
    </section>
  );
}
