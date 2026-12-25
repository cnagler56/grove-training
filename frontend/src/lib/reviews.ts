import type { ReviewLine } from './api';
import { money, moneyCents } from './format';

/** A review number in its own unit: "$1,390", "$42.77" or "27.5". */
export const showReviewNumber = (line: Pick<ReviewLine, 'unit'>, n: number) => {
  if (line.unit === 'MONEY') return money(n);
  if (line.unit === 'CENTS') return moneyCents(n);
  return (Math.round(n * 10) / 10).toLocaleString('en-US');
};
