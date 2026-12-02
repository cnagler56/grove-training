'use client';

import { useState } from 'react';
import { api, type MarketingColor, type MarketingItem } from '@/src/lib/api';
import { useDialogs } from '@/src/components/Dialogs';
import DateField from '@/src/components/DateField';
import { MARKETING_COLORS, marketingRange, stripClass } from '@/src/lib/marketing';
import { longDayLabel } from '@/src/lib/schedule';

/**
 * The Marketing part of a calendar day's panel: the ads running that day with
 * their offers, and (for people allowed on Settings) add, change, and remove.
 */
export default function MarketingPanel({ date, items, canManage, onSaved }: {
  date: string;
  items: MarketingItem[];
  canManage: boolean;
  onSaved: (message: string) => void;
}) {
  const dialogs = useDialogs();
  // null = just the list; 'new' = adding; otherwise the ad being changed.
  const [editing, setEditing] = useState<'new' | MarketingItem | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function remove(m: MarketingItem) {
    if (!(await dialogs.confirm({
      title: `Remove ${m.medium}?`,
      message: 'It comes off the calendar for everyone.',
      confirmLabel: 'Remove',
      danger: true,
    }))) return;
    try {
      await api.deleteMarketing(m.id);
      onSaved(`Removed ${m.medium} from the calendar.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
    }
  }

  if (editing) {
    return (
      <MarketingForm
        date={date}
        item={editing === 'new' ? null : editing}
        onCancel={() => setEditing(null)}
        onSaved={onSaved}
      />
    );
  }

  return (
    <section className="space-y-2">
      <h3 className="text-xs font-bold uppercase tracking-wide opacity-60">Marketing</h3>
      {items.length === 0 ? (
        <p className="text-sm opacity-70">No ads running this day.</p>
      ) : (
        <ul className="space-y-3 text-sm">
          {items.map((m) => (
            <li key={m.id} className="space-y-1">
              <div className={`inline-block rounded px-2 py-0.5 text-xs font-bold ${stripClass(m.color)}`}>{m.medium}</div>
              <div className="text-xs opacity-70">{marketingRange(m)}{m.startDate === date ? ' (goes out today)' : ''}</div>
              {m.offers && <div className="whitespace-pre-line">{m.offers}</div>}
              {canManage && (
                <div className="flex gap-2 pt-0.5">
                  <button className="btn-ghost px-3 py-1 text-xs" onClick={() => setEditing(m)}>Change</button>
                  <button className="btn-ghost px-3 py-1 text-xs text-[var(--danger)]" onClick={() => void remove(m)}>Remove</button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
      {canManage && (
        <button className="btn" onClick={() => setEditing('new')}>Add marketing starting {longDayLabel(date)}</button>
      )}
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
    </section>
  );
}

function MarketingForm({ date, item, onCancel, onSaved }: {
  date: string;
  item: MarketingItem | null;
  onCancel: () => void;
  onSaved: (message: string) => void;
}) {
  const [medium, setMedium] = useState(item?.medium ?? '');
  const [start, setStart] = useState<string | null>(item?.startDate ?? date);
  const [end, setEnd] = useState<string | null>(item?.endDate ?? null);
  const [offers, setOffers] = useState(item?.offers ?? '');
  const [color, setColor] = useState<MarketingColor>(item?.color ?? 'amber');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function save() {
    if (!medium.trim()) return setError('Say where the ad ran, like "Valpak mailer".');
    if (!start || !end) return setError('Pick the day it goes out and the day the offers expire.');
    if (end < start) return setError("The offers can't expire before the ad goes out.");
    setBusy(true);
    setError(null);
    const input = { medium: medium.trim(), startDate: start, endDate: end, offers: offers.trim() || null, color };
    try {
      if (item) await api.updateMarketing(item.id, input);
      else await api.addMarketing(input);
      onSaved(item ? `Saved ${input.medium}.` : `Added ${input.medium} to the calendar.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
      setBusy(false);
    }
  }

  return (
    <section className="space-y-3">
      <h3 className="text-xs font-bold uppercase tracking-wide opacity-60">{item ? 'Change marketing' : 'Add marketing'}</h3>
      <label className="block">
        <span className="text-sm font-bold">Where it ran</span>
        <input className="input mt-1" maxLength={100} autoFocus value={medium}
          placeholder="Valpak mailer, Facebook ad, radio..." onChange={(e) => setMedium(e.target.value)} />
      </label>
      <div className="grid grid-cols-2 gap-3">
        <DateField label="Goes out" value={start} onChange={setStart} />
        <DateField label="Offers expire" value={end} onChange={setEnd} hint="The last day the offers are good." />
      </div>
      <label className="block">
        <span className="text-sm font-bold">Offers</span>
        <textarea className="input mt-1 min-h-20" maxLength={2000} value={offers}
          placeholder="One per line, like $5 off any haircut" onChange={(e) => setOffers(e.target.value)} />
        <span className="mt-1 block text-xs opacity-60">Shown when someone points at the strip on the calendar.</span>
      </label>
      <div>
        <span className="text-sm font-bold">Strip color</span>
        <div className="mt-1 flex flex-wrap gap-1.5">
          {MARKETING_COLORS.map((c) => (
            <button key={c.key} type="button" onClick={() => setColor(c.key)} aria-pressed={color === c.key}
              className={`rounded px-2.5 py-1 text-xs font-bold ${c.strip} ${color === c.key ? 'ring-2 ring-offset-2 ring-[var(--accent-strong)]' : 'opacity-80'}`}>
              {c.label}
            </button>
          ))}
        </div>
      </div>
      <div className="flex gap-2">
        <button className="btn" disabled={busy} onClick={() => void save()}>{busy ? 'Saving...' : item ? 'Save' : 'Add to calendar'}</button>
        <button className="btn-ghost" disabled={busy} onClick={onCancel}>Cancel</button>
      </div>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
    </section>
  );
}
