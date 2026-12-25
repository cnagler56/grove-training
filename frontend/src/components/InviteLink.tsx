'use client';

import { useState } from 'react';
import { api } from '@/src/lib/api';
import TextButton from '@/src/components/TextButton';
import type { Invite } from '@/src/lib/employeeInfo';
import { formatDate } from '@/src/lib/format';

/** A new hire's private link, to copy, text, or email. Making another one turns off the one before. */
export default function InviteLink({ userId, firstName, phone, email, invite, onChange }: {
  userId: number; firstName: string | null | undefined; phone: string | null | undefined; email: string; invite: Invite; onChange: (i: Invite) => void;
}) {
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const link = `${window.location.origin}${invite.path}`;

  async function copy() {
    try {
      await navigator.clipboard.writeText(link);
      setNotice('Copied. Text or email it to them.');
    } catch {
      setNotice('Your browser blocked copying. Select the link and copy it yourself.');
    }
  }

  async function emailIt() {
    setBusy(true);
    try {
      onChange(await api.newInvite(userId, true));
      setNotice(`Emailed to ${email}. The link above is the one in the email.`);
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not send it');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="text-sm">
      <p className="break-all bg-[var(--surface-2)] p-3">{link}</p>
      <p className="mt-2 text-[var(--muted)]">
        Works once, until {formatDate(invite.expiresAt)}. Only give it to them: whoever opens it can set the password. You won&apos;t see it again after you leave this page.
      </p>
      <div className="mt-3 flex flex-wrap gap-2">
        <button type="button" className="btn" onClick={() => void copy()}>Copy link</button>
        <TextButton phone={phone} message={`Hi${firstName ? ` ${firstName}` : ''}, welcome to Grove Salons! Use this private link to set your password and fill out your new hire information. It works once, until ${formatDate(invite.expiresAt)}, so please don't share it. ${link}`}>Text it to them</TextButton>
        {invite.canEmail && <button type="button" className="btn-ghost" disabled={busy} onClick={() => void emailIt()}>Email it to them</button>}
      </div>
      <p className="mt-2 text-[var(--muted)]">Texting works best on your phone. It opens your messages app with the text written, and you press send.</p>
      {notice && <p role="status" className="mt-2 font-semibold">{notice}</p>}
    </div>
  );
}
