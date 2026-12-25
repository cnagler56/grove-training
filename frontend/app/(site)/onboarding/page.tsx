'use client';

import { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { api } from '@/src/lib/api';
import SectionFields, { TermsList } from '@/src/components/InfoFields';
import type { EmployeeInfo, InfoSection, InfoValues } from '@/src/lib/employeeInfo';
import { formatDate } from '@/src/lib/format';
import { confirmLeave, useUnsavedChangesGuard } from '@/src/lib/leaveGuard';

type Step = Exclude<InfoSection, 'HIRING'> | 'TERMS' | 'ADP';

const TITLES: Record<Step, string> = {
  PERSONAL: 'Personal information', EMERGENCY: 'Emergency contact', FAVORITES: 'My favorite things', TERMS: 'Hiring terms', ADP: 'Payroll setup',
};

const isDone = (i: EmployeeInfo, s: Step) =>
  (s === 'PERSONAL' ? i.personalDone : s === 'EMERGENCY' ? i.emergencyDone : s === 'FAVORITES' ? i.favoritesDone : s === 'TERMS' ? !i.termsWaiting : !!i.adpDoneAt);
const stepsFor = (i: EmployeeInfo): Step[] => ['PERSONAL', 'EMERGENCY', 'FAVORITES', ...(i.terms ? ['TERMS' as const] : []), ...(i.adpStep ? ['ADP' as const] : [])];
const saved = (i: EmployeeInfo, s: Step): InfoValues =>
  (s === 'PERSONAL' ? i.personal : s === 'EMERGENCY' ? i.emergency : s === 'FAVORITES' ? i.favorites : null) ?? {};

/** Everyone's own information: new hires go through it step by step, and anyone can come back to change theirs. */
export default function OnboardingPage() {
  const [info, setInfo] = useState<EmployeeInfo | null>(null);
  const [step, setStep] = useState<Step>('PERSONAL');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.myInfo().then((i) => {
      setInfo(i);
      setStep(stepsFor(i).find((s) => !isDone(i, s)) ?? 'PERSONAL');
    }).catch((e) => setError(e.message));
  }, []);

  /** After a step is finished: on to the next one that isn't, or stay when everything is done. */
  const onSaved = useCallback((next: EmployeeInfo, moveOn: boolean) => {
    setInfo(next);
    const left = stepsFor(next).find((s) => !isDone(next, s));
    if (moveOn && left) setStep(left);
    if (moveOn) window.scrollTo({ top: 0 });
  }, []);

  if (!info) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const steps = stepsFor(info);
  const complete = steps.every((s) => isDone(info, s));

  return (
    <div className="mx-auto max-w-3xl">
      <h1 className="text-3xl font-extrabold tracking-tight">My information</h1>
      <p className="mt-1 text-sm opacity-70">
        {complete ? 'Everything is filled out. Come back any time something changes.'
          : `${steps.filter((s) => isDone(info, s)).length} of ${steps.length} finished. You can save and come back later.`}
      </p>

      <div className="mt-5 grid grid-cols-2 gap-px border border-[var(--border)] bg-[var(--border)] sm:auto-cols-fr sm:grid-flow-col sm:grid-cols-none">
        {steps.map((s) => (
          <button key={s} aria-current={s === step ? 'step' : undefined}
            onClick={async () => { if (s !== step && await confirmLeave()) setStep(s); }}
            className={`px-3 py-2.5 text-left text-sm font-semibold ${s === step ? 'bg-[var(--accent)] text-white' : 'bg-[var(--surface)] hover:bg-[var(--surface-2)]'}`}>
            <span className="block">{TITLES[s]}</span>
            <span className="block text-xs font-normal">{isDone(info, s) ? (s === 'TERMS' ? 'Signed' : 'Done') : 'To do'}</span>
          </button>
        ))}
      </div>

      {step === 'TERMS'
        ? <Terms info={info} onSaved={onSaved} />
        : step === 'ADP' ? <AdpSetup info={info} onSaved={onSaved} />
        : <SectionForm key={step} section={step} info={info} onSaved={onSaved} />}
      <p className="mt-6 text-sm"><Link href="/home" className="underline underline-offset-4">Back to Home</Link></p>
    </div>
  );
}

function SectionForm({ section, info, onSaved }: {
  section: Exclude<Step, 'TERMS' | 'ADP'>; info: EmployeeInfo; onSaved: (i: EmployeeInfo, moveOn: boolean) => void;
}) {
  const [values, setValues] = useState<InfoValues>(() => saved(info, section));
  const [dirty, setDirty] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const done = isDone(info, section);
  useUnsavedChangesGuard(dirty);

  async function save(finish: boolean) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const next = await api.saveMyInfo(section, values, finish);
      setValues(saved(next, section));
      setDirty(false);
      setNotice(finish || done ? 'Saved.' : 'Saved. Come back any time to finish.');
      onSaved(next, finish && !done);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="card mt-4 space-y-5 p-5" onSubmit={(e) => { e.preventDefault(); void save(true); }}>
      <h2 className="text-lg font-extrabold">{TITLES[section]}</h2>
      {section === 'PERSONAL' && (
        <p className="text-sm text-[var(--muted)]">You sign in with {info.email}. Ask your manager if that needs to change.</p>
      )}
      {section === 'FAVORITES' && (
        <p className="text-sm text-[var(--muted)]">So we know how to treat you. Skip anything you&apos;d rather not answer.</p>
      )}
      <SectionFields section={section} values={values} strict
        set={(k, v) => { setValues((all) => ({ ...all, [k]: v })); setDirty(true); setNotice(null); }} />
      {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p role="status" className="text-sm font-semibold text-[var(--success)]">{notice}</p>}
      <div className="flex flex-wrap gap-2">
        <button type="submit" className="btn" disabled={busy || (done && !dirty)}>{busy ? 'Saving…' : done ? 'Save changes' : 'Save and continue'}</button>
        {!done && <button type="button" className="btn-ghost" disabled={busy} onClick={() => void save(false)}>Save and finish later</button>}
      </div>
    </form>
  );
}

/** Tax and bank details go straight to ADP. It can't tell us when they're done, so they press the button. */
function AdpSetup({ info, onSaved }: { info: EmployeeInfo; onSaved: (i: EmployeeInfo, moveOn: boolean) => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function got() {
    setBusy(true);
    setError(null);
    try {
      onSaved(await api.gotAdpEmail(), false);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save');
    } finally {
      setBusy(false);
    }
  }

  async function mark(done: boolean) {
    setBusy(true);
    setError(null);
    try {
      onSaved(await api.setMyAdpDone(done), done);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save');
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card mt-4 space-y-4 p-5">
      <h2 className="text-lg font-extrabold">{TITLES.ADP}</h2>
      <p className="text-sm">
        ADP runs our payroll. Give them your Social Security number, tax forms, and direct deposit on their site. Grove&apos;s site never asks for those.
      </p>
      {!info.adpDoneAt && (
        <p className="border-2 border-[var(--accent)] p-3 text-sm font-semibold">
          {info.adpGotAt ? 'You got the email from ADP. Follow the link in it to set up your payroll.'
            : info.adpSentAt ? `ADP sent an email to ${info.email} on ${formatDate(info.adpSentAt)}. Follow the link in it. Check your spam folder if you don't see it.`
            : info.personalDone ? `We've asked for your invite. ADP will email a link to ${info.email}. We'll let you know when it's sent.`
              : 'Finish your personal information first. Then we’ll have ADP email you a link.'}
        </p>
      )}
      {info.adpSentAt && !info.adpGotAt && !info.adpDoneAt && (
        <button className="btn" disabled={busy} onClick={() => void got()}>{busy ? 'Saving…' : 'I got the email'}</button>
      )}
      {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
      <div className="border-t-2 border-[var(--ink)] pt-4 text-sm">
        {!info.adpDoneAt && !info.adpSentAt ? <p>Once you&apos;ve done what ADP asks for, you&apos;ll mark it finished here.</p> : info.adpDoneAt ? (
          <>
            <p className="font-semibold">Marked finished on {formatDate(info.adpDoneAt)}.</p>
            {info.adpDoneBySelf && <button className="btn-ghost mt-3" disabled={busy} onClick={() => void mark(false)}>I&apos;m not finished yet</button>}
          </>
        ) : (
          <>
            <p>When you&apos;ve finished everything ADP asks for, come back here and let us know.</p>
            <button className="btn-ghost mt-3" disabled={busy} onClick={() => void mark(true)}>{busy ? 'Saving…' : 'I finished this'}</button>
          </>
        )}
      </div>
    </section>
  );
}

function Terms({ info, onSaved }: { info: EmployeeInfo; onSaved: (i: EmployeeInfo, moveOn: boolean) => void }) {
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function sign(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onSaved(await api.signTerms(name, info.termsVersion ?? ''), true);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not sign');
    } finally {
      setBusy(false);
    }
  }

  const waiting = info.termsWaiting;
  const terms = waiting ? info.terms : info.signature?.terms ?? info.terms;
  return (
    <section className="card mt-4 p-5">
      <h2 className="text-lg font-extrabold">{TITLES.TERMS}</h2>
      {terms && <div className="mt-2"><TermsList terms={terms} /></div>}
      {waiting ? (
        <form onSubmit={sign} className="mt-5 space-y-4 border-t-2 border-[var(--ink)] pt-4">
          <p className="text-sm">
            Read everything above. If something isn&apos;t right, talk to the owner before you sign. Typing your name here
            counts as your signature that you received these terms.
          </p>
          <label className="block text-sm sm:max-w-sm">
            <span className="mb-1 block font-semibold opacity-80">Your full name</span>
            <input className="input" value={name} onChange={(e) => setName(e.target.value)} required minLength={3} maxLength={200} autoComplete="name" />
          </label>
          {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
          <button type="submit" className="btn" disabled={busy}>{busy ? 'Signing…' : 'Sign'}</button>
        </form>
      ) : info.signature && (
        <p className="mt-4 text-sm font-semibold">Signed by {info.signature.name} on {formatDate(info.signature.signedAt)}.</p>
      )}
    </section>
  );
}
