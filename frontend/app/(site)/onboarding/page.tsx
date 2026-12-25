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

/** Short enough to fit the steps bar on one line. */
const TABS: Record<Step, string> = {
  PERSONAL: 'Personal', EMERGENCY: 'Emergency', FAVORITES: 'Favorites', TERMS: 'Hiring terms', ADP: 'Payroll',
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
            className={`flex items-center gap-2 px-3 py-2.5 text-left text-sm font-semibold last:odd:col-span-2 sm:last:odd:col-span-1 ${s === step ? 'bg-[var(--accent)] text-white' : 'bg-[var(--surface)] hover:bg-[var(--surface-2)]'}`}>
            <StepCircle done={isDone(info, s)} />
            {TABS[s]}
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

/** An open circle, or a green checkmark in the circle once the step is finished. */
function StepCircle({ done }: { done: boolean }) {
  return (
    <svg viewBox="0 0 20 20" className="h-5 w-5 shrink-0" fill="none" strokeWidth="2" role="img" aria-label={done ? 'Done:' : 'To do:'}>
      <circle cx="10" cy="10" r="8.5" className={done ? 'fill-white stroke-[var(--success)]' : 'stroke-current opacity-60'} />
      {done && <path d="M6 10.4l2.8 2.8L14.2 7.4" className="stroke-[var(--success)]" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />}
    </svg>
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
      {section === 'FAVORITES' && (
        <p className="text-sm text-[var(--muted)]">So we know how to treat you. Skip anything you&apos;d rather not answer.</p>
      )}
      <SectionFields section={section} values={values} strict
        set={(k, v) => { setValues((all) => ({ ...all, [k]: v })); setDirty(true); setNotice(null); }} />
      {section === 'PERSONAL' && !!values.email && values.email.trim().toLowerCase() !== info.email && (
        <p className="text-sm font-semibold">Once you save, you&apos;ll sign in with {values.email.trim()}.</p>
      )}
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
          {info.adpLink ? 'Your ADP link is ready. It opens in a new tab.'
            : info.adpGotAt ? 'You got the email from ADP. Follow the link in it to set up your payroll.'
            : info.adpSentAt ? `ADP sent an email to ${info.email} on ${formatDate(info.adpSentAt)}. Follow the link in it. Check your spam folder if you don't see it.`
            : `ADP will email a link to ${info.email}. We'll let you know when it's sent.`}
        </p>
      )}
      {info.adpLink && !info.adpDoneAt && (
        <a className="btn inline-block" href={info.adpLink} target="_blank" rel="noopener noreferrer"
          onClick={() => { if (!info.adpGotAt) void got(); }}>Open ADP</a>
      )}
      {info.adpSentAt && !info.adpLink && !info.adpGotAt && !info.adpDoneAt && (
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
