'use client';

import DateField from '@/src/components/DateField';
import { ALLERGY_FIELD, ABOUT_FIELDS, EMERGENCY_FIELDS, FAVORITE_FIELDS, HIRING_FIELDS, HIRING_PRIVATE_FIELDS, LIKE_FIELDS,
  PERSONAL_FIELDS, TERM_LABELS, type FieldDef, type InfoSection, type InfoValues } from '@/src/lib/employeeInfo';
import { displayPhone, formatDate, formatPhone } from '@/src/lib/format';

type Props = {
  values: InfoValues;
  set: (name: string, value: string) => void;
  /** Mark needed answers as required. Off when an owner is typing in what they have. */
  strict?: boolean;
};

const today = () => new Date().toLocaleDateString('en-CA');

function Fields({ defs, values, set, strict, columns = 'sm:grid-cols-2' }: Props & { defs: FieldDef[]; columns?: string }) {
  return (
    <div className={`grid gap-4 ${columns}`}>
      {defs.map((f) => (
        <div key={f.name} className={f.wide ? 'sm:col-span-full' : ''}>
          <InfoField def={f} value={values[f.name] ?? ''} onChange={(v) => set(f.name, v)}
            required={!!strict && !!f.required} />
        </div>
      ))}
    </div>
  );
}

function InfoField({ def, value, onChange, required }: {
  def: FieldDef; value: string; onChange: (v: string) => void; required: boolean;
}) {
  if (def.kind === 'date') {
    return <DateField label={def.label} value={value || null} onChange={(v) => onChange(v ?? '')} hint={def.hint}
      max={def.name === 'birthday' ? today() : undefined} />;
  }
  if (def.kind === 'yesno') {
    return (
      <div className="flex items-center justify-between gap-3 border-b border-[var(--rule)] py-2 text-sm" role="group" aria-label={def.label}>
        <span className="font-semibold">{def.label}</span>
        <span className="flex gap-2">
          {['Yes', 'No'].map((v) => (
            <button key={v} type="button" aria-pressed={value === v} onClick={() => onChange(value === v ? '' : v)}
              className={`min-w-14 border px-3 py-2 font-semibold ${value === v
                ? 'border-[var(--accent)] bg-[var(--accent)] text-white' : 'border-[var(--border)] bg-[var(--surface)]'}`}>
              {v}
            </button>
          ))}
        </span>
      </div>
    );
  }
  const type = (v: string) => (def.kind === 'phone' ? formatPhone(v) : v);
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-semibold opacity-80">{def.label}</span>
      {def.kind === 'long' ? (
        <textarea className="input min-h-20" value={value} maxLength={1000} required={required} onChange={(e) => onChange(e.target.value)} />
      ) : (
        <input className="input" value={value} required={required} maxLength={200}
          type={def.kind === 'phone' ? 'tel' : def.kind === 'email' ? 'email' : 'text'}
          inputMode={def.kind === 'money' ? 'decimal' : undefined}
          placeholder={def.kind === 'money' ? '16.00' : def.kind === 'phone' ? '555-555-0100' : undefined}
          autoComplete={def.autoComplete ?? 'off'}
          onChange={(e) => onChange(type(e.target.value))} />
      )}
      {def.hint && <span className="mt-1 block text-xs text-[var(--muted)]">{def.hint}</span>}
    </label>
  );
}

/** Every question in one section. The same form for employees and for an owner filling it in. */
export default function SectionFields({ section, only, ...p }: Props & { section: InfoSection; only?: string[] }) {
  if (section === 'PERSONAL') return <Fields defs={PERSONAL_FIELDS.filter((f) => !only || only.includes(f.name))} {...p} />;
  if (section === 'EMERGENCY') return <Fields defs={EMERGENCY_FIELDS} {...p} />;
  if (section === 'HIRING') {
    return (
      <div className="space-y-6">
        <Fields defs={HIRING_FIELDS} {...p} />
        <div>
          <h3 className="text-base">For you only</h3>
          <p className="mb-3 mt-1 text-sm text-[var(--muted)]">The employee never sees these.</p>
          <Fields defs={HIRING_PRIVATE_FIELDS} {...p} />
        </div>
      </div>
    );
  }
  return (
    <div className="space-y-6">
      <div>
        <h3 className="mb-3 text-base">My favorite</h3>
        <Fields defs={FAVORITE_FIELDS} columns="sm:grid-cols-2 lg:grid-cols-3" {...p} />
      </div>
      <div>
        <h3 className="mb-1 text-base">Yes or no</h3>
        <div className="grid gap-x-8 sm:grid-cols-2">
          {LIKE_FIELDS.map((f) => (
            <InfoField key={f.name} def={f} value={p.values[f.name] ?? ''} onChange={(v) => p.set(f.name, v)} required={false} />
          ))}
        </div>
        {p.values.allergies === 'Yes' && <div className="mt-4"><Fields defs={[ALLERGY_FIELD]} {...p} /></div>}
      </div>
      <div>
        <h3 className="mb-3 text-base">More about me</h3>
        <Fields defs={ABOUT_FIELDS} {...p} />
      </div>
    </div>
  );
}

/** Hiring terms, read only, the way they're signed. */
export function TermsList({ terms }: { terms: InfoValues }) {
  return (
    <dl className="divide-y divide-[var(--rule)] text-sm">
      {TERM_LABELS.filter(([k]) => terms[k]).map(([k, label]) => (
        <div key={k} className="grid gap-x-4 py-2.5 sm:grid-cols-[13rem_1fr]">
          <dt className="font-semibold">{label}</dt>
          <dd className="whitespace-pre-line">{termValue(k, terms[k])}</dd>
        </div>
      ))}
    </dl>
  );
}

function termValue(key: string, v: string): string {
  if (key === 'startDate' || key === 'firstCheckDate') return formatDate(v);
  return key === 'payRate' ? `$${v} an hour` : v;
}

/** A section's answers, read only, for people who can look but not change. Blank answers are left out. */
export function SectionAnswers({ section, values, only }: { section: Exclude<InfoSection, 'HIRING'>; values: InfoValues; only?: string[] }) {
  const defs = section === 'PERSONAL' ? PERSONAL_FIELDS : section === 'EMERGENCY' ? EMERGENCY_FIELDS
    : [...FAVORITE_FIELDS, ...LIKE_FIELDS, ALLERGY_FIELD, ...ABOUT_FIELDS];
  const filled = defs.filter((f) => values[f.name] && (!only || only.includes(f.name)));
  if (filled.length === 0) return <p className="text-sm text-[var(--muted)]">Nothing filled in yet.</p>;
  return (
    <dl className="grid gap-x-8 text-sm sm:grid-cols-2">
      {filled.map((f) => (
        <div key={f.name} className={`border-b border-[var(--rule)] py-2 ${f.wide ? 'sm:col-span-2' : ''}`}>
          <dt className="text-xs font-semibold text-[var(--muted)]">{f.label.replace(' (optional)', '')}</dt>
          <dd>{f.kind === 'date' ? formatDate(values[f.name]) : f.kind === 'phone' ? displayPhone(values[f.name]) : values[f.name]}</dd>
        </div>
      ))}
    </dl>
  );
}
