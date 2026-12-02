'use client';

import { useEffect, useState, type ReactNode } from 'react';
import { api } from '@/src/lib/api';
import { useDialogs } from '@/src/components/Dialogs';
import HomeView from '@/src/components/HomeView';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { setHomeContent } from '@/src/lib/useHomeContent';
import { DAY_NAMES, timeLabel, type DayHours, type HomeContent } from '@/src/lib/homeContent';

// Editing copies: amounts stay text while typing, and each row has a key so inputs keep focus as rows move.
type DraftPrice = { key: number; label: string; amount: string };
type DraftItem = { key: number; name: string; detail: string; prices: DraftPrice[] };
type DraftSection = { key: number; section: string; note: string; items: DraftItem[] };
type Draft = Omit<HomeContent, 'address' | 'priceList'> & { address: string; priceList: DraftSection[] };

let lastKey = 0;
const nextKey = () => ++lastKey;

const newPrice = (): DraftPrice => ({ key: nextKey(), label: '', amount: '' });
const newItem = (): DraftItem => ({ key: nextKey(), name: '', detail: '', prices: [newPrice()] });

function toDraft(c: HomeContent): Draft {
  return {
    ...c,
    address: c.address.join('\n'),
    priceList: c.priceList.map((s) => ({
      key: nextKey(),
      section: s.section,
      note: s.note ?? '',
      items: s.items.map((i) => ({
        key: nextKey(),
        name: i.name,
        detail: i.detail ?? '',
        prices: i.prices.map((p) => ({ key: nextKey(), label: p.label ?? '', amount: String(p.amount) })),
      })),
    })),
  };
}

function toContent(d: Draft): HomeContent {
  return {
    ...d,
    address: d.address.split('\n').map((l) => l.trim()).filter(Boolean),
    priceList: d.priceList.map((s) => ({
      section: s.section,
      note: s.note,
      items: s.items.map((i) => ({
        name: i.name,
        detail: i.detail,
        prices: i.prices.map((p) => ({ label: p.label, amount: Number(p.amount) || 0 })),
      })),
    })),
  };
}

/** The first thing that would stop a save, in plain words, or null. The server checks everything again. */
function problem(d: Draft): string | null {
  for (const s of d.priceList) {
    const section = s.section.trim() || 'A section';
    if (!s.section.trim()) return 'Every section needs a name.';
    for (const i of s.items) {
      const where = `${section}, ${i.name.trim() || 'a service with no name'}`;
      if (!i.name.trim()) return `${section} has a service with no name. Type one or remove the service.`;
      if (i.prices.length === 0) return `${where} needs a price.`;
      for (const p of i.prices) {
        const n = Number(p.amount);
        if (p.amount.trim() === '' || !Number.isFinite(n) || n < 0) return `${where}: type a price, or remove that price.`;
      }
    }
  }
  for (let day = 0; day < 7; day++) {
    const h = d.hours[day];
    if (h && h.close <= h.open) return `${DAY_NAMES[day]} has to close after it opens.`;
  }
  return null;
}

/** Every half hour from 6am to 10pm, plus the day's current time if it's something else. */
function timeChoices(current: string) {
  const out: string[] = [];
  for (let m = 6 * 60; m <= 22 * 60; m += 30) {
    out.push(`${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`);
  }
  if (!out.includes(current)) out.push(current);
  return out.sort();
}

function move<T>(list: T[], from: number, to: number) {
  if (to < 0 || to >= list.length) return;
  const [x] = list.splice(from, 1);
  list.splice(to, 0, x);
}

function Field({ label, hint, children }: { label: string; hint?: ReactNode; children: ReactNode }) {
  return (
    <label className="block">
      <span className="text-sm font-bold">{label}</span>
      <div className="mt-1">{children}</div>
      {hint && <span className="mt-1 block text-xs opacity-60">{hint}</span>}
    </label>
  );
}

function Card({ title, hint, children }: { title: string; hint?: ReactNode; children: ReactNode }) {
  return (
    <section className="card space-y-4 p-5">
      <div>
        <h2 className="text-xl font-extrabold tracking-tight">{title}</h2>
        {hint && <p className="mt-1 text-sm opacity-70">{hint}</p>}
      </div>
      {children}
    </section>
  );
}

const small = 'btn-ghost !px-3 !py-1 text-xs';

/**
 * The owner's editor for the public home page, shown in place of the page.
 * Calls onDone with the saved content, or null when cancelled.
 */
export default function HomeEditor({ onDone }: { onDone: (saved: HomeContent | null) => void }) {
  const dialogs = useDialogs();
  const [draft, setDraft] = useState<Draft | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const [preview, setPreview] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useUnsavedChangesGuard(dirty, { message: 'Your changes to the home page aren’t saved yet.' });

  // Always edit what's saved right now, not the copy the page was built with.
  useEffect(() => {
    api.homeContent().then((c) => setDraft(toDraft(c))).catch((e: Error) => setLoadError(e.message));
  }, []);

  function update(change: (d: Draft) => void) {
    setDraft((d) => {
      if (!d) return d;
      const next = structuredClone(d);
      change(next);
      return next;
    });
    setDirty(true);
    setError(null);
  }

  async function cancel() {
    if (dirty && !(await dialogs.confirm({
      title: 'Throw away your changes?',
      message: 'Nothing you changed here has been saved.',
      confirmLabel: 'Throw away',
      cancelLabel: 'Keep editing',
      danger: true,
    }))) return;
    onDone(null);
  }

  async function save() {
    if (!draft) return;
    const why = problem(draft);
    if (why) { setError(why); return; }
    setSaving(true);
    setError(null);
    try {
      const saved = await api.saveHomeContent(toContent(draft));
      setHomeContent(saved);
      // Rebuild the public page now, so customers don't wait for its next refresh.
      await fetch('/refresh-home', { method: 'POST', credentials: 'include' }).catch(() => {});
      setDirty(false);
      onDone(saved);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setSaving(false);
    }
  }

  if (loadError) {
    return (
      <div className="mx-auto max-w-3xl space-y-4 px-4 py-16">
        <p className="font-semibold text-[var(--danger,#b91c1c)]">The editor couldn&apos;t load: {loadError}</p>
        <button className="btn-ghost" onClick={() => onDone(null)}>Back to the page</button>
      </div>
    );
  }
  if (!draft) return <p className="mx-auto max-w-3xl px-4 py-16 opacity-70">Loading what&apos;s on the page...</p>;

  const bar = (
    <div className="sticky bottom-0 z-10 border-t border-[var(--border)] bg-[var(--surface)]/95 backdrop-blur">
      <div className="mx-auto flex max-w-3xl flex-wrap items-center justify-end gap-2 px-4 py-3">
        {error && <p className="mr-auto basis-full text-sm font-semibold text-red-700 sm:basis-auto">{error}</p>}
        {!error && preview && <p className="mr-auto text-sm font-semibold">Preview: not saved yet.</p>}
        <button className="btn-ghost" onClick={cancel} disabled={saving}>Cancel</button>
        <button className="btn-ghost" onClick={() => { setPreview(!preview); window.scrollTo(0, 0); }} disabled={saving}>
          {preview ? 'Keep editing' : 'Preview'}
        </button>
        <button className="btn" onClick={save} disabled={saving || !dirty}>{saving ? 'Saving...' : 'Save changes'}</button>
      </div>
    </div>
  );

  if (preview) {
    return (
      <>
        <HomeView content={toContent(draft)} />
        {bar}
      </>
    );
  }

  const d = draft;
  const text = (key: keyof Draft) => ({
    value: d[key] as string,
    onChange: (e: { target: { value: string } }) => {
      const v = e.target.value;
      update((x) => { (x[key] as string) = v; });
    },
  });

  return (
    <>
      <div className="mx-auto max-w-3xl space-y-6 px-4 py-8">
        <div>
          <h1 className="text-3xl font-extrabold tracking-tight">Edit the home page</h1>
          <p className="mt-1 opacity-70">
            Everything is in the same order as the page. Customers see your changes as soon as you save.
            Blank boxes are hidden on the page.
          </p>
        </div>

        <Card title="Announcement" hint="A bar across the very top of the page, for things like holiday hours. Leave it blank to hide it.">
          <input className="input" {...text('announcement')} placeholder="Closed Thanksgiving Day" maxLength={300} />
        </Card>

        <Card title="Top of the page">
          <Field label="Tagline"><input className="input" {...text('tagline')} maxLength={150} /></Field>
          <Field label="Intro"><textarea className="input" rows={3} {...text('intro')} maxLength={1000} /></Field>
          <Field label="Phone number"><input className="input" {...text('phone')} maxLength={30} /></Field>
          <Field label="Online booking link" hint="The Book now and Book an appointment buttons open this. Leave it blank to hide them.">
            <input className="input" {...text('bookingUrl')} placeholder="https://" maxLength={500} />
          </Field>
        </Card>

        <Card title="Services & prices">
          <Field label="Line under the heading"><input className="input" {...text('pricesIntro')} maxLength={300} /></Field>

          {d.priceList.map((s, si) => (
            <div key={s.key} className="space-y-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-2)] p-4">
              <div className="grid gap-3 sm:grid-cols-2">
                <Field label="Section">
                  <input className="input font-bold" value={s.section} maxLength={60}
                    onChange={(e) => { const v = e.target.value; update((x) => { x.priceList[si].section = v; }); }} />
                </Field>
                <Field label="Note under it">
                  <input className="input" value={s.note} maxLength={200}
                    onChange={(e) => { const v = e.target.value; update((x) => { x.priceList[si].note = v; }); }} />
                </Field>
              </div>

              <ul className="space-y-3">
                {s.items.map((item, ii) => (
                  <li key={item.key} className="space-y-2 rounded-xl border border-[var(--border)] bg-[var(--surface)] p-3">
                    <div className="grid gap-2 sm:grid-cols-2">
                      <Field label="Service">
                        <input className="input" value={item.name} maxLength={120}
                          onChange={(e) => { const v = e.target.value; update((x) => { x.priceList[si].items[ii].name = v; }); }} />
                      </Field>
                      <Field label="Detail">
                        <input className="input" value={item.detail} maxLength={200}
                          onChange={(e) => { const v = e.target.value; update((x) => { x.priceList[si].items[ii].detail = v; }); }} />
                      </Field>
                    </div>
                    <div className="space-y-2">
                      <span className="text-sm font-bold">Price</span>
                      {item.prices.map((p, pi) => (
                        <div key={p.key} className="flex flex-wrap items-center gap-2">
                          <input className="input !w-44" value={p.label} maxLength={40} placeholder="Label (optional)"
                            aria-label="Price label"
                            onChange={(e) => { const v = e.target.value; update((x) => { x.priceList[si].items[ii].prices[pi].label = v; }); }} />
                          <span className="font-bold">$</span>
                          <input className="input !w-24" type="number" inputMode="decimal" min={0} step="0.01" value={p.amount}
                            aria-label="Amount in dollars"
                            onChange={(e) => { const v = e.target.value; update((x) => { x.priceList[si].items[ii].prices[pi].amount = v; }); }} />
                          {item.prices.length > 1 && (
                            <button type="button" className={small}
                              onClick={() => update((x) => { x.priceList[si].items[ii].prices.splice(pi, 1); })}>
                              Remove price
                            </button>
                          )}
                        </div>
                      ))}
                      {item.prices.length < 4 && (
                        <button type="button" className={small}
                          onClick={() => update((x) => { x.priceList[si].items[ii].prices.push(newPrice()); })}>
                          Add another price
                        </button>
                      )}
                    </div>
                    <div className="flex flex-wrap gap-2 border-t border-[var(--border)] pt-2">
                      <button type="button" className={small} disabled={ii === 0}
                        onClick={() => update((x) => move(x.priceList[si].items, ii, ii - 1))}>Move up</button>
                      <button type="button" className={small} disabled={ii === s.items.length - 1}
                        onClick={() => update((x) => move(x.priceList[si].items, ii, ii + 1))}>Move down</button>
                      <button type="button" className={`${small} ml-auto text-red-700`}
                        onClick={() => update((x) => { x.priceList[si].items.splice(ii, 1); })}>Remove service</button>
                    </div>
                  </li>
                ))}
              </ul>

              <div className="flex flex-wrap gap-2">
                <button type="button" className="btn-ghost"
                  onClick={() => update((x) => { x.priceList[si].items.push(newItem()); })}>Add a service to {s.section || 'this section'}</button>
                <button type="button" className={small} disabled={si === 0}
                  onClick={() => update((x) => move(x.priceList, si, si - 1))}>Move section up</button>
                <button type="button" className={small} disabled={si === d.priceList.length - 1}
                  onClick={() => update((x) => move(x.priceList, si, si + 1))}>Move section down</button>
                <button type="button" className={`${small} ml-auto text-red-700`}
                  onClick={async () => {
                    if (s.items.length > 0 && !(await dialogs.confirm({
                      title: `Remove ${s.section || 'this section'}?`,
                      message: `Its ${s.items.length} service${s.items.length === 1 ? '' : 's'} will come off the page when you save.`,
                      confirmLabel: 'Remove section',
                      danger: true,
                    }))) return;
                    update((x) => { x.priceList.splice(si, 1); });
                  }}>Remove section</button>
              </div>
            </div>
          ))}

          <button type="button" className="btn-ghost"
            onClick={() => update((x) => { x.priceList.push({ key: nextKey(), section: '', note: '', items: [newItem()] }); })}>
            Add a section
          </button>

          <div className="grid gap-3 sm:grid-cols-[12rem_1fr]">
            <Field label="Prices as of"><input className="input" {...text('pricesAsOf')} placeholder="June 2025" maxLength={60} /></Field>
            <Field label="Note after it"><input className="input" {...text('pricesFootnote')} maxLength={300} /></Field>
          </div>
        </Card>

        <Card title="Come see us">
          <Field label="Line under the heading"><input className="input" {...text('visitText')} maxLength={300} /></Field>
          <Field label="Address" hint="One line per row. The Get directions link uses it.">
            <textarea className="input" rows={2} {...text('address')} />
          </Field>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Instagram link"><input className="input" {...text('instagram')} placeholder="https://" maxLength={500} /></Field>
            <Field label="Facebook link"><input className="input" {...text('facebook')} placeholder="https://" maxLength={500} /></Field>
          </div>
        </Card>

        <Card title="Hours"
          hint="These hours are used across the site: the Hours on this page, today's hours on staff Home, the times you can pick in the schedule editor, and when each day's sales are pulled (30 minutes after closing).">
          <div className="divide-y divide-[var(--border)]">
            {[1, 2, 3, 4, 5, 6, 0].map((day) => {
              const h: DayHours = d.hours[day];
              const setDay = (v: DayHours) => update((x) => { x.hours[day] = v; });
              return (
                <div key={day} className="flex flex-wrap items-center gap-x-3 gap-y-2 py-2.5">
                  <span className="w-24 font-bold">{DAY_NAMES[day]}</span>
                  <label className="flex items-center gap-1.5 text-sm">
                    <input type="checkbox" checked={!h}
                      onChange={(e) => setDay(e.target.checked ? null : { open: '10:00', close: '18:00' })} />
                    Closed
                  </label>
                  {h && (
                    <span className="flex items-center gap-2">
                      <select className="input !w-auto !py-1.5" value={h.open} aria-label={`${DAY_NAMES[day]} opens`}
                        onChange={(e) => setDay({ ...h, open: e.target.value })}>
                        {timeChoices(h.open).map((t) => <option key={t} value={t}>{timeLabel(t)}</option>)}
                      </select>
                      <span className="text-sm">to</span>
                      <select className="input !w-auto !py-1.5" value={h.close} aria-label={`${DAY_NAMES[day]} closes`}
                        onChange={(e) => setDay({ ...h, close: e.target.value })}>
                        {timeChoices(h.close).map((t) => <option key={t} value={t}>{timeLabel(t)}</option>)}
                      </select>
                      {h.close <= h.open && <span className="text-sm font-semibold text-red-700">Closes before it opens</span>}
                    </span>
                  )}
                </div>
              );
            })}
          </div>
        </Card>

        <Card title="Hiring banner" hint="Leave both blank to hide the banner, for when you're not hiring.">
          <Field label="Title"><input className="input" {...text('careersTitle')} maxLength={120} /></Field>
          <Field label="Text"><input className="input" {...text('careersText')} maxLength={300} /></Field>
        </Card>
      </div>
      {bar}
    </>
  );
}
