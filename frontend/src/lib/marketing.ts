import type { MarketingColor, MarketingItem } from './api';
import { longDayLabel } from './schedule';

/** Solid strip colors, with text that reads on them. Listed in the order the form offers them. */
export const MARKETING_COLORS: { key: MarketingColor; label: string; strip: string }[] = [
  { key: 'amber', label: 'Gold', strip: 'bg-amber-400 text-amber-950' },
  { key: 'emerald', label: 'Green', strip: 'bg-emerald-600 text-white' },
  { key: 'violet', label: 'Purple', strip: 'bg-violet-600 text-white' },
  { key: 'sky', label: 'Blue', strip: 'bg-sky-600 text-white' },
  { key: 'orange', label: 'Orange', strip: 'bg-orange-500 text-white' },
  { key: 'teal', label: 'Teal', strip: 'bg-teal-600 text-white' },
];

export const stripClass = (color: MarketingColor) =>
  (MARKETING_COLORS.find((c) => c.key === color) ?? MARKETING_COLORS[0]).strip;

/** "Wed, Dec 3 to Sat, Dec 20", or one day. */
export const marketingRange = (m: Pick<MarketingItem, 'startDate' | 'endDate'>) =>
  m.startDate === m.endDate ? longDayLabel(m.startDate) : `${longDayLabel(m.startDate)} to ${longDayLabel(m.endDate)}`;

/**
 * Gives each ad a row ("lane") so ads running at the same time stack instead of
 * overlapping, and each strip stays at the same height across the days it runs.
 */
export function marketingLanes(items: MarketingItem[]) {
  const laneEnds: string[] = [];
  const lane = new Map<number, number>();
  for (const m of [...items].sort((a, b) => a.startDate.localeCompare(b.startDate) || a.id - b.id)) {
    let i = laneEnds.findIndex((end) => end < m.startDate);
    if (i === -1) i = laneEnds.length;
    laneEnds[i] = m.endDate;
    lane.set(m.id, i);
  }
  return { lane, count: laneEnds.length };
}
