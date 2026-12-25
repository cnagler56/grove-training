'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { api } from '@/src/lib/api';
import InviteLink from '@/src/components/InviteLink';
import TextButton from '@/src/components/TextButton';
import SectionFields, { SectionAnswers, TermsList } from '@/src/components/InfoFields';
import { HIRING_DEFAULTS, STATUS_LABEL, type EmployeeInfo, type InfoSection, type InfoValues, type Invite } from '@/src/lib/employeeInfo';
import { formatDate } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { canManageSite, roleLabel } from '@/src/lib/roles';
import { useUser } from '@/src/lib/UserContext';

/** One employee's information. Shows only what the viewer may see; owners can fill in or change any of it. */
export default function EmployeeInfoPersonPage() {
  const userId = Number(useParams<{ id: string }>().id);
  const { user } = useUser();
  const [info, setInfo] = useState<EmployeeInfo | null>(null);
  const [invite, setInvite] = useState<Invite | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  // Which sections have unsaved typing.
  const [dirty, setDirty] = useState<Partial<Record<InfoSection, boolean>>>({});
  useUnsavedChangesGuard(Object.values(dirty).some(Boolean));

  useEffect(() => { api.employeeInfo(userId).then(setInfo).catch((e) => setError(e.message)); }, [userId]);

  async function run(action: () => Promise<EmployeeInfo>, done: string) {
    setError(null);
    setNotice(null);
    try {
      setInfo(await action());
      setNotice(done);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
    }
  }

  if (!info) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const sections: { section: Exclude<InfoSection, 'HIRING'>; title: string; values: InfoValues | null; done: boolean }[] = [
    { section: 'PERSONAL', title: 'Personal information', values: info.personal, done: info.personalDone },
    { section: 'EMERGENCY', title: 'Emergency contact', values: info.emergency, done: info.emergencyDone },
    { section: 'FAVORITES', title: 'Favorite things', values: info.favorites, done: info.favoritesDone },
  ];
  const mark = (s: InfoSection) => (d: boolean) => setDirty((all) => ({ ...all, [s]: d }));

  return (
    <div className="mx-auto max-w-3xl">
      <Link href="/employee-info" className="text-sm opacity-70 hover:opacity-100">Back to employee info</Link>
      <h1 className="mt-2 text-3xl font-extrabold tracking-tight">{info.name}</h1>
      <p className="mt-1 text-sm opacity-70">
        {roleLabel(info.role)}. {STATUS_LABEL[info.status]}.{' '}
        {canManageSite(user?.roles) && <Link href={`/admin/team/${userId}`} className="underline underline-offset-4">Team profile</Link>}
      </p>
      {info.canEdit && info.active && info.status !== 'COMPLETE' && !info.invitePending && (
        <button className="btn-ghost mt-3" onClick={() => void run(() => api.askForInfo(userId), 'Asked. They have a notification and a card on their Home page.')}>
          {info.status === 'NOT_ASKED' ? 'Ask them to fill it out' : 'Remind them'}
        </button>
      )}
      {error && <p role="alert" className="mt-3 text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p role="status" className="mt-3 text-sm font-semibold text-[var(--success)]">{notice}</p>}

      {(info.canEdit || canManageSite(user?.roles)) && info.invitePending && (
        <section className="card mt-4 p-5">
          <h2 className="text-lg font-extrabold">Private link</h2>
          <div className="mt-3">
            {invite ? <InviteLink userId={userId} firstName={info.personal?.firstName} phone={info.personal?.phone} email={info.email} invite={invite} onChange={setInvite} /> : (
              <div className="text-sm">
                <p>They haven&apos;t opened their link yet. It works until {formatDate(info.inviteExpiresAt)}. A new link turns the old one off.</p>
                <button className="btn-ghost mt-3" onClick={() => api.newInvite(userId, false).then(setInvite).catch((e) => setError(e.message))}>Make a new link</button>
              </div>
            )}
          </div>
        </section>
      )}

      {info.canEdit && info.adpStep && <AdpSetup info={info} run={run} />}

      {sections.filter((s) => s.values).map((s) => (
        <section key={s.section} className="card mt-4 p-5">
          <h2 className="text-lg font-extrabold">{s.title}</h2>
          <div className="mt-4">
            {info.canEdit
              ? <Editor section={s.section} info={info} start={s.values ?? {}} onSaved={setInfo} onDirty={mark(s.section)} />
              : <SectionAnswers section={s.section} values={s.values ?? {}} />}
          </div>
        </section>
      ))}

      {info.hiring && info.terms && (
        <section className="card mt-4 p-5">
          <h2 className="text-lg font-extrabold">Pay and hiring terms</h2>
          <div className="mt-4">
            {info.canEdit
              ? <Editor section="HIRING" info={info} start={info.hiring.payRate ? info.hiring : { ...HIRING_DEFAULTS, position: `Grove Salons, ${roleLabel(info.role)}`, ...info.hiring }} onSaved={setInfo} onDirty={mark('HIRING')} />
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
                onClick={() => void run(() => api.sendTerms(userId), 'Sent to them to sign.')}>
                {info.signature ? 'Send the new terms to sign' : 'Send to sign'}
              </button>
            )}
            {dirty.HIRING && <p className="mt-2 text-[var(--muted)]">Save your changes before sending.</p>}
            {info.canEdit && <p className="mt-3 text-[var(--muted)]">This pay rate is only for the hiring terms. What payroll uses is on Settings, under How everyone is paid.</p>}
          </div>
        </section>
      )}
    </div>
  );
}

function Editor({ section, info, start, onSaved, onDirty }: {
  section: InfoSection; info: EmployeeInfo; start: InfoValues; onSaved: (i: EmployeeInfo) => void; onDirty: (d: boolean) => void;
}) {
  const [values, setValues] = useState<InfoValues>(start);
  const [changed, setChanged] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null);

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setMessage(null);
    try {
      const next = await api.saveEmployeeInfo(info.userId, section, values);
      setChanged(false);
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
      <SectionFields section={section} values={values}
        set={(k, v) => { setValues((all) => ({ ...all, [k]: v })); setChanged(true); onDirty(true); setMessage(null); }} />
      {message && <p role={message.ok ? 'status' : 'alert'} className={`text-sm font-semibold ${message.ok ? 'text-[var(--success)]' : 'text-[var(--danger)]'}`}>{message.text}</p>}
      <button type="submit" className="btn" disabled={busy || !changed}>{busy ? 'Saving…' : 'Save'}</button>
    </form>
  );
}

/** Owners: send a new hire's invite from ADP, then keep track of whether they finished there. */
function AdpSetup({ info, run }: { info: EmployeeInfo; run: (a: () => Promise<EmployeeInfo>, done: string) => Promise<void> }) {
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
          <p className="font-semibold">Invite sent on {formatDate(info.adpSentAt)}. {info.adpGotAt ? `They got the email on ${formatDate(info.adpGotAt)}, and haven't finished yet.` : "They haven't said they got the email yet."}</p>
          <div className="flex flex-wrap gap-2">
            {!info.adpGotAt && (
              <TextButton phone={info.personal?.phone} message={`Hi${info.personal?.firstName ? ` ${info.personal.firstName}` : ''}, ADP emailed a link to ${info.email} to set up your payroll. Check your spam folder if you don't see it. When you find it, let us know here: ${window.location.origin}/onboarding`}>Text them to look for it</TextButton>
            )}
            <button className="btn-ghost" onClick={() => finished(true)}>Mark finished</button>
            <button className="btn-ghost" onClick={() => sent(false)}>I didn&apos;t send it</button>
          </div>
        </>
      ) : (
        <>
          <p className="font-semibold">They need their ADP invite.</p>
          <p>In ADP, send the invite to {info.name} at <span className="break-all font-semibold">{info.email}</span>. ADP emails them the link. Then come back and mark it sent.</p>
          <button className="btn" onClick={() => sent(true)}>I sent it from ADP, tell them</button>
        </>
      )}
    </section>
  );
}
