'use client';

import { useState } from 'react';
import { api } from '@/src/lib/api';
import InviteLink from '@/src/components/InviteLink';
import TextButton from '@/src/components/TextButton';
import SectionFields, { SectionAnswers, TermsList } from '@/src/components/InfoFields';
import { HIRING_DEFAULTS, type EmployeeInfo, type InfoSection, type InfoValues, type Invite } from '@/src/lib/employeeInfo';
import { formatDate } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { roleLabel } from '@/src/lib/roles';

type Run = (action: () => Promise<EmployeeInfo>, done: string) => Promise<void>;

/** A new hire's private link and ADP steps, for as long as they're needed. */
export function SetupSteps({ info, canInvite, run }: { info: EmployeeInfo; canInvite: boolean; run: Run }) {
  const [invite, setInvite] = useState<Invite | null>(null);
  const [error, setError] = useState<string | null>(null);
  const showLink = (info.canEdit || canInvite) && info.invitePending;
  const showAdp = info.canEdit && info.adpStep;
  if (!showLink && !showAdp) return null;
  return (
    <>
      {showLink && (
        <section className="card mt-4 p-5">
          <h2 className="text-lg font-extrabold">Private link</h2>
          <div className="mt-3">
            {invite ? <InviteLink userId={info.userId} firstName={info.personal?.firstName} phone={info.personal?.phone} email={info.email} invite={invite} onChange={setInvite} /> : (
              <div className="text-sm">
                <p>They haven&apos;t opened their link yet. It works until {formatDate(info.inviteExpiresAt)}. A new link turns the old one off.</p>
                <button className="btn-ghost mt-3" onClick={() => api.newInvite(info.userId, false).then(setInvite).catch((e) => setError(e.message))}>Make a new link</button>
              </div>
            )}
            {error && <p role="alert" className="mt-2 text-sm text-[var(--danger)]">{error}</p>}
          </div>
        </section>
      )}
      {showAdp && <AdpSetup info={info} run={run} />}
    </>
  );
}

/**
 * What someone filled out about themselves, and their hiring terms. Shows only the parts the viewer may
 * see; owners can fill in or change any of it. `hasDetails`: the Details card is on the page too, so
 * name, email, phone, and birthday aren't repeated here.
 */
export default function EmployeeInfoSections({ info, hasDetails, onSaved, run }: {
  info: EmployeeInfo; hasDetails: boolean; onSaved: (i: EmployeeInfo) => void; run: Run;
}) {
  // Which sections have unsaved typing.
  const [dirty, setDirty] = useState<Partial<Record<InfoSection, boolean>>>({});
  useUnsavedChangesGuard(Object.values(dirty).some(Boolean));
  const mark = (s: InfoSection) => (d: boolean) => setDirty((all) => ({ ...all, [s]: d }));

  const sections: { section: Exclude<InfoSection, 'HIRING'>; title: string; values: InfoValues | null; only?: string[]; wide?: boolean }[] = [
    hasDetails ? { section: 'PERSONAL', title: 'License', values: info.personal, only: ['licenseExpires'] }
      : { section: 'PERSONAL', title: 'Personal information', values: info.personal },
    { section: 'EMERGENCY', title: 'Emergency contact', values: info.emergency },
    { section: 'FAVORITES', title: 'Favorite things', values: info.favorites, wide: true },
  ];

  return (
    <>
      {sections.filter((s) => s.values).map((s) => (
        <section key={s.section} className={`card p-5 ${s.wide ? 'lg:col-span-2' : ''}`}>
          <h2 className="text-lg font-extrabold">{s.title}</h2>
          <div className="mt-4">
            {info.canEdit
              ? <Editor section={s.section} only={s.only} info={info} stored={s.values ?? {}} onSaved={onSaved} onDirty={mark(s.section)} />
              : <SectionAnswers section={s.section} only={s.only} values={s.values ?? {}} />}
          </div>
        </section>
      ))}

      {info.hiring && info.terms && (
        <section className="card p-5 lg:col-span-2">
          <h2 className="text-lg font-extrabold">Pay and hiring terms</h2>
          <div className="mt-4">
            {info.canEdit
              ? <Editor section="HIRING" info={info} stored={info.hiring}
                  defaults={info.hiring.payRate ? undefined : { ...HIRING_DEFAULTS, position: `Grove Salons, ${roleLabel(info.role)}` }} onSaved={onSaved} onDirty={mark('HIRING')} />
              : <TermsList terms={info.terms} />}
          </div>
          <div className="mt-5 border-t-2 border-[var(--ink)] pt-4 text-sm">
            {info.termsWaiting ? <p className="font-semibold">Sent to them. Not signed yet.</p>
              : info.signature ? <p className="font-semibold">Signed by {info.signature.name} on {formatDate(info.signature.signedAt)}.{info.termsChanged && ' The terms have changed since then.'}</p>
                : <p>Not sent to sign.</p>}
            {info.signature && (info.termsChanged || info.termsWaiting) && (
              <details className="mt-2"><summary className="cursor-pointer list-none font-semibold underline underline-offset-4 [&::-webkit-details-marker]:hidden">What they signed</summary><TermsList terms={info.signature.terms} /></details>
            )}
            {info.canEdit && info.active && !info.termsWaiting && (!info.signature || info.termsChanged) && (
              <button className="btn-ghost mt-3" disabled={!!dirty.HIRING}
                onClick={() => void run(() => api.sendTerms(info.userId), 'Sent to them to sign.')}>
                {info.signature ? 'Send the new terms to sign' : 'Send to sign'}
              </button>
            )}
            {dirty.HIRING && <p className="mt-2 text-[var(--muted)]">Save your changes before sending.</p>}
            {info.canEdit && <p className="mt-3 text-[var(--muted)]">This pay rate is only for the hiring terms. What payroll uses is on Settings, under How everyone is paid.</p>}
          </div>
        </section>
      )}
    </>
  );
}

/** One section to fill in. Only what was typed here is sent, so it can't undo a change made elsewhere on the page. */
function Editor({ section, only, info, stored, defaults, onSaved, onDirty }: {
  section: InfoSection; only?: string[]; info: EmployeeInfo; stored: InfoValues;
  /** Suggested answers for a section that's never been saved. They're saved along with it. */
  defaults?: InfoValues;
  onSaved: (i: EmployeeInfo) => void; onDirty: (d: boolean) => void;
}) {
  const [edits, setEdits] = useState<InfoValues>({});
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null);
  const suggested = Object.fromEntries(Object.entries(defaults ?? {}).filter(([k]) => !(k in stored)));
  const changed = Object.keys(edits).length > 0;

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setMessage(null);
    try {
      const next = await api.saveEmployeeInfo(info.userId, section, { ...suggested, ...edits });
      setEdits({});
      onDirty(false);
      onSaved(next);
      setMessage({ ok: true, text: 'Saved.' });
    } catch (err) {
      setMessage({ ok: false, text: err instanceof Error ? err.message : 'Could not save' });
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={save} className="space-y-4">
      <SectionFields section={section} only={only} values={{ ...suggested, ...stored, ...edits }}
        set={(k, v) => { setEdits((all) => ({ ...all, [k]: v })); onDirty(true); setMessage(null); }} />
      {message && <p role={message.ok ? 'status' : 'alert'} className={`text-sm font-semibold ${message.ok ? 'text-[var(--success)]' : 'text-[var(--danger)]'}`}>{message.text}</p>}
      <button type="submit" className="btn" disabled={busy || !changed}>{busy ? 'Saving…' : 'Save'}</button>
    </form>
  );
}

/** Owners: send a new hire's invite from ADP, then keep track of whether they finished there. */
function AdpSetup({ info, run }: { info: EmployeeInfo; run: Run }) {
  const sent = (done: boolean) => void run(() => api.setEmployeeAdpSent(info.userId, done),
    done ? 'Marked sent. They have a notification to look for ADP’s email.' : 'Marked not sent.');
  const finished = (done: boolean) => void run(() => api.setEmployeeAdpDone(info.userId, done),
    done ? 'Marked finished.' : 'Marked not finished. It’s back on their list.');
  return (
    <section className="card mt-4 space-y-3 p-5 text-sm">
      <h2 className="text-lg font-extrabold">ADP setup</h2>
      {info.adpDoneAt ? (
        <>
          <p className="font-semibold">{info.adpDoneBySelf ? 'They say they finished' : 'Marked finished'} on {formatDate(info.adpDoneAt)}.</p>
          {info.adpDoneBySelf && <p className="text-[var(--muted)]">ADP doesn&apos;t tell this site, so check there to be sure.</p>}
          <button className="btn-ghost" onClick={() => finished(false)}>Mark not finished</button>
        </>
      ) : info.adpSentAt ? (
        <>
          <p className="font-semibold">{info.adpLink ? 'They have their ADP link.' : `Invite sent on ${formatDate(info.adpSentAt)}.`}{' '}
            {info.adpGotAt ? `They ${info.adpLink ? 'opened it' : 'got the email'} on ${formatDate(info.adpGotAt)}, and haven't finished yet.` : info.adpLink ? "They haven't opened it yet." : "They haven't said they got the email yet."}</p>
          <div className="flex flex-wrap gap-2">
            {!info.adpGotAt && (
              <TextButton phone={info.personal?.phone} message={`Hi${info.personal?.firstName ? ` ${info.personal.firstName}` : ''}, ${info.adpLink ? 'your ADP link is ready so you can set up your payroll. Open it here' : `ADP emailed a link to ${info.email} to set up your payroll. Check your spam folder if you don't see it. When you find it, let us know here`}: ${window.location.origin}/onboarding`}>{info.adpLink ? 'Text them that it’s ready' : 'Text them to look for it'}</TextButton>
            )}
            <button className="btn-ghost" onClick={() => finished(true)}>Mark finished</button>
            {!info.adpLink && <button className="btn-ghost" onClick={() => sent(false)}>I didn&apos;t send it</button>}
          </div>
          <AdpLink key={info.adpLink ?? ''} info={info} run={run} />
        </>
      ) : (
        <>
          <p className="font-semibold">They need their ADP invite.</p>
          <p>In ADP, send the invite to {info.name} at <span className="break-all font-semibold">{info.email}</span>. ADP emails them the link. Then come back and mark it sent.</p>
          <button className="btn" onClick={() => sent(true)}>I sent it from ADP, tell them</button>
          <AdpLink key={info.adpLink ?? ''} info={info} run={run} />
        </>
      )}
    </section>
  );
}

/** Where the owner pastes the link ADP gave them. With one saved, the new hire gets a button to it. */
function AdpLink({ info, run }: { info: EmployeeInfo; run: Run }) {
  const [link, setLink] = useState(info.adpLink ?? '');
  const [busy, setBusy] = useState(false);
  const changed = link.trim() !== (info.adpLink ?? '');
  async function save(next: string) {
    setBusy(true);
    await run(() => api.setEmployeeAdpLink(info.userId, next), next ? 'Link saved. They have a notification and a button to open it.' : 'Link removed. Their button is gone.');
    setBusy(false);
  }
  return (
    <form className="border-t border-[var(--border)] pt-3" onSubmit={(e) => { e.preventDefault(); if (link.trim() && changed) void save(link.trim()); }}>
      <label className="block">
        <span className="font-semibold">Their ADP link</span>
        <input className="input mt-1 w-full" type="url" inputMode="url" autoComplete="off" placeholder="https://" maxLength={2000} value={link} onChange={(e) => setLink(e.target.value)} />
      </label>
      <p className="mt-1 text-[var(--muted)]">If ADP lets you copy {info.name}&apos;s link, paste it here. They get a button that opens it. Without a link, there&apos;s no button.</p>
      <div className="mt-2 flex flex-wrap gap-2">
        <button className="btn-ghost" disabled={busy || !link.trim() || !changed}>{busy ? 'Saving…' : 'Save link'}</button>
        {info.adpLink && <button type="button" className="btn-ghost" disabled={busy} onClick={() => void save('')}>Remove link</button>}
      </div>
    </form>
  );
}
