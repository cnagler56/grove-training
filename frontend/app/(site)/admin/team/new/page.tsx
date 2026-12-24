'use client';

import { Suspense, useEffect, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { api, type NewEmployee, type TeamMember, type UserRole } from '@/src/lib/api';
import { displayPhone, employeeName, formatPhone } from '@/src/lib/format';
import InviteLink from '@/src/components/InviteLink';
import SectionFields from '@/src/components/InfoFields';
import { HIRING_DEFAULTS, type InfoValues, type Invite } from '@/src/lib/employeeInfo';
import { ROLES, roleLabel } from '@/src/lib/roles';

const today = () => new Date().toLocaleDateString('en-CA'); // "YYYY-MM-DD" in local time

/** Applicant's position → starting role when creating their account. */
const POSITION_ROLE: Record<string, UserRole> = {
  Stylist: 'STYLIST', Receptionist: 'RECEPTIONIST', Lead: 'LEAD', Manager: 'MANAGER',
};

export default function AddEmployeePage() {
  // useSearchParams needs a Suspense boundary in the app router.
  return (
    <Suspense fallback={<p className="opacity-60">Loading…</p>}>
      <AddEmployee />
    </Suspense>
  );
}

function AddEmployee() {
  const params = useSearchParams();
  const fromApplication = params.get('application');

  const blank = (): NewEmployee => ({
    firstName: '', lastName: '', email: '', phone: '', hireDate: today(), birthday: null, role: 'STYLIST',
  });
  const blankHiring = (): InfoValues => ({ ...HIRING_DEFAULTS, startDate: today(), position: `Grove Salons, ${roleLabel('STYLIST')}` });
  const [hiring, setHiring] = useState<InfoValues>(blankHiring);
  const [form, setForm] = useState<NewEmployee>(blank);
  const [created, setCreated] = useState<{ member: TeamMember; invite: Invite } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // "Create their account" from a hired applicant: prefill from the application.
  useEffect(() => {
    if (!fromApplication) return;
    api.application(Number(fromApplication)).then((a) => {
      const role = POSITION_ROLE[a.position] ?? 'STYLIST';
      setForm((f) => ({ ...f, firstName: a.firstName, lastName: a.lastName, email: a.email, phone: displayPhone(a.phone), role }));
      setHiring((h) => ({ ...h, position: `Grove Salons, ${roleLabel(role)}` }));
    }).catch(() => {});
  }, [fromApplication]);

  const set = (k: keyof NewEmployee) => (v: string) => setForm({ ...form, [k]: v === '' && k !== 'firstName' && k !== 'email' ? null : v });

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      setCreated(await api.hire({ ...form, hireDate: hiring.startDate || null }, hiring));
      window.scrollTo({ top: 0 });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Something went wrong');
    } finally {
      setBusy(false);
    }
  }

  if (created) {
    const { member, invite } = created;
    return (
      <div className="mx-auto max-w-xl">
        <div className="card p-6">
          <h1 className="text-2xl font-extrabold">{employeeName(member)} is added</h1>
          <p className="my-3 text-sm">Send them this private link. They&apos;ll pick a password, fill out their information, and sign their hiring terms. You&apos;ll get a notification when they finish.</p>
          <InviteLink userId={member.userId} email={member.email} invite={invite} onChange={(i) => setCreated({ member, invite: i })} />
          <div className="mt-4 flex flex-wrap gap-2">
            <Link href={`/employee-info/${member.userId}`} className="btn-ghost">View {member.firstName}</Link>
            <button className="btn-ghost" onClick={() => { setCreated(null); setForm(blank()); setHiring(blankHiring()); }}>Add another</button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-2xl">
      <Link href="/admin/team" className="text-sm opacity-70 hover:opacity-100">Back to team</Link>
      <h1 className="mt-3 text-3xl font-extrabold tracking-tight">Add employee</h1>
      <p className="mt-1 text-sm opacity-70">
        You fill in who they are and their hiring terms. They fill in the rest from a private link.
      </p>

      <form onSubmit={onSubmit} className="mt-6 space-y-4">
        <section className="card p-5">
        <h2 className="text-lg font-extrabold">Who they are</h2>
        <div className="mt-4 grid gap-4 sm:grid-cols-2">
          <Field label="First name" value={form.firstName} onChange={set('firstName')} required />
          <Field label="Last name" value={form.lastName} onChange={set('lastName')} />
          <Field label="Email" hint="What they'll sign in with" type="email" value={form.email} onChange={set('email')} required />
          <Field label="Phone" type="tel" value={form.phone} onChange={(v) => set('phone')(formatPhone(v))} />
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">Role</span>
            <select className="input" value={form.role} onChange={(e) => {
              const role = e.target.value as UserRole;
              // Keep the position in step, unless it's been typed over.
              if (hiring.position === `Grove Salons, ${roleLabel(form.role)}`) setHiring({ ...hiring, position: `Grove Salons, ${roleLabel(role)}` });
              setForm({ ...form, role });
            }}>
              {ROLES.filter((r) => r.value !== 'CUSTOMER').map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
            </select>
          </label>
        </div>
        </section>
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Hiring terms</h2>
          <p className="mb-4 mt-3 text-sm text-[var(--muted)]">They read and sign these online.</p>
          <SectionFields section="HIRING" values={hiring} strict set={(k, v) => setHiring((h) => ({ ...h, [k]: v }))} />
        </section>

        {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
        <button type="submit" className="btn" disabled={busy}>{busy ? 'Adding…' : 'Add and get their link'}</button>
      </form>
    </div>
  );
}

function Field({
  label, value, onChange, type = 'text', hint, required, max,
}: {
  label: string;
  value: string | null;
  onChange: (v: string) => void;
  type?: string;
  hint?: string;
  required?: boolean;
  max?: string;
}) {
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-semibold opacity-80">{label}</span>
      <input className="input" type={type} value={value ?? ''} onChange={(e) => onChange(e.target.value)} required={required} max={max} />
      {hint && <span className="mt-1 block text-xs opacity-60">{hint}</span>}
    </label>
  );
}
