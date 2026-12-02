import { SALON, type PriceSection } from './salon';

export type { PriceSection };

/** One day's opening hours as 24-hour "HH:mm"; null = closed. */
export type DayHours = { open: string; close: string } | null;

/**
 * What the public home page shows. The owner edits it on the home page and the
 * backend stores it; blank text is hidden. The hours are also the ones the
 * schedule editor and staff Home use.
 */
export interface HomeContent {
  announcement: string;
  tagline: string;
  intro: string;
  phone: string;
  address: string[];
  bookingUrl: string;
  instagram: string;
  facebook: string;
  /** Seven days, Sunday first. */
  hours: DayHours[];
  pricesIntro: string;
  priceList: PriceSection[];
  pricesAsOf: string;
  pricesFootnote: string;
  visitText: string;
  careersTitle: string;
  careersText: string;
}

/** salon.ts, for when the backend can't be reached. */
export const FALLBACK_HOME: HomeContent = {
  announcement: SALON.announcement,
  tagline: SALON.tagline,
  intro: SALON.intro,
  phone: SALON.phone,
  address: SALON.address,
  bookingUrl: SALON.bookingUrl,
  instagram: SALON.instagram,
  facebook: SALON.facebook,
  hours: SALON.openClose.map(([open, close]) => ({ open, close })),
  pricesIntro: SALON.pricesIntro,
  priceList: SALON.priceList,
  pricesAsOf: SALON.pricesAsOf,
  pricesFootnote: SALON.pricesFootnote,
  visitText: SALON.visitText,
  careersTitle: SALON.careersTitle,
  careersText: SALON.careersText,
};

/** Fills anything missing (an older backend) from the built-in details. */
export function withDefaults(raw: Partial<HomeContent> | null | undefined): HomeContent {
  const c = { ...FALLBACK_HOME };
  if (!raw) return c;
  for (const k of Object.keys(c) as (keyof HomeContent)[]) {
    if (raw[k] !== undefined && raw[k] !== null) (c as Record<string, unknown>)[k] = raw[k];
  }
  if (!Array.isArray(c.hours) || c.hours.length !== 7) c.hours = FALLBACK_HOME.hours;
  return c;
}

export const DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

/** "10:00" as "10am", "17:30" as "5:30pm". */
export function timeLabel(t: string) {
  const [h, m] = t.split(':').map(Number);
  const suffix = h < 12 ? 'am' : 'pm';
  const hour = h % 12 || 12;
  return m ? `${hour}:${String(m).padStart(2, '0')}${suffix}` : `${hour}${suffix}`;
}

/** "10am – 8pm", or '' when closed. */
export function dayHoursLabel(h: DayHours | undefined) {
  return h ? `${timeLabel(h.open)} – ${timeLabel(h.close)}` : '';
}

/**
 * The Hours card: Monday first, with days in a row that keep the same hours on
 * one line, e.g. ["Monday – Thursday", "10am – 8pm"].
 */
export function hoursRows(hours: DayHours[]): [string, string][] {
  const rows: { from: number; to: number; label: string }[] = [];
  for (const d of [1, 2, 3, 4, 5, 6, 0]) {
    const label = dayHoursLabel(hours[d]) || 'Closed';
    const last = rows[rows.length - 1];
    if (last && last.label === label) last.to = d;
    else rows.push({ from: d, to: d, label });
  }
  return rows.map((r) => [r.from === r.to ? DAY_NAMES[r.from] : `${DAY_NAMES[r.from]} – ${DAY_NAMES[r.to]}`, r.label]);
}

/**
 * [open, close] for each day, Sunday first, for the schedule editor. A closed
 * day gets the week's earliest opening and latest closing, so a shift can
 * still be added if someone works that day.
 */
export function openCloseList(hours: DayHours[]): [string, string][] {
  const open = hours.filter((h): h is NonNullable<DayHours> => !!h);
  const widest: [string, string] = open.length
    ? [open.map((h) => h.open).sort()[0], open.map((h) => h.close).sort().reverse()[0]]
    : ['09:00', '17:00'];
  return hours.map((h) => (h ? [h.open, h.close] : widest));
}

/** $29, or $29.50 when there are cents. */
export function money(amount: number) {
  return Number.isInteger(amount) ? `$${amount}` : `$${amount.toFixed(2)}`;
}
