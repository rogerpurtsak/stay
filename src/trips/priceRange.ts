/**
 * The budget range slider (issue #57): a price range per person per night, i.e. the whole-stay price divided by
 * the nights and the trip's guests. The slider spans the trip's own prices; a handle at either end means
 * "no bound", so the full range sends no budget at all.
 */

/** GET /api/trips/{id}/stays/prices */
export type PriceList = { currency: string; guests: number; prices: number[] };

export type SliderScale = { min: number; max: number; step: number };

export type BudgetFilter = { minPricePerPerson: number | null; maxPricePerPerson: number | null };

export const HISTOGRAM_BINS = 24;

function niceStep(span: number): number {
  if (span <= 100) return 5;
  if (span <= 400) return 10;
  if (span <= 1500) return 25;
  return 50;
}

/** Slider bounds rounded outwards to a readable step; null when nothing is priced. */
export function sliderScale(prices: number[]): SliderScale | null {
  if (prices.length === 0) return null;
  const lo = Math.min(...prices);
  const hi = Math.max(...prices);
  const step = niceStep(hi - lo);
  const min = Math.max(0, Math.floor(lo / step) * step);
  let max = Math.ceil(hi / step) * step;
  if (max <= min) max = min + step;
  return { min, max, step };
}

/** Stays per bin across the scale (the bars above the slider). */
export function histogram(prices: number[], scale: SliderScale, bins = HISTOGRAM_BINS): number[] {
  const counts = new Array(bins).fill(0);
  const width = (scale.max - scale.min) / bins;
  for (const p of prices) {
    const i = Math.min(bins - 1, Math.max(0, Math.floor((p - scale.min) / width)));
    counts[i] += 1;
  }
  return counts;
}

/** The start price of a histogram bin (to tell whether it is inside the selected range). */
export function binStart(index: number, scale: SliderScale, bins = HISTOGRAM_BINS): number {
  return scale.min + ((scale.max - scale.min) / bins) * index;
}

export function snap(value: number, scale: SliderScale): number {
  const v = Math.round((value - scale.min) / scale.step) * scale.step + scale.min;
  return Math.min(scale.max, Math.max(scale.min, v));
}

/** Price at a handle position `x` along a track of `trackWidth` pixels. */
export function valueAt(x: number, trackWidth: number, scale: SliderScale): number {
  const ratio = trackWidth > 0 ? Math.min(1, Math.max(0, x / trackWidth)) : 0;
  return snap(scale.min + ratio * (scale.max - scale.min), scale);
}

export function positionOf(value: number, trackWidth: number, scale: SliderScale): number {
  return ((Math.min(scale.max, Math.max(scale.min, value)) - scale.min) / (scale.max - scale.min)) * trackWidth;
}

/** Handles at the ends of the slider mean "no bound". */
export function selectionToFilter(low: number, high: number, scale: SliderScale): BudgetFilter {
  return {
    minPricePerPerson: low <= scale.min ? null : low,
    maxPricePerPerson: high >= scale.max ? null : high,
  };
}

/** Where to put the handles for a saved budget (clamped to today's prices). */
export function filterToSelection(f: BudgetFilter, scale: SliderScale): [number, number] {
  const low = f.minPricePerPerson == null ? scale.min : Math.min(scale.max, Math.max(scale.min, f.minPricePerPerson));
  const high = f.maxPricePerPerson == null ? scale.max : Math.min(scale.max, Math.max(scale.min, f.maxPricePerPerson));
  return [Math.min(low, high), Math.max(low, high)];
}

/** How many priced stays a budget keeps (inclusive bounds, as on the server). */
export function countInBudget(prices: number[], f: BudgetFilter): number {
  return prices.filter(p =>
    (f.minPricePerPerson == null || p >= f.minPricePerPerson) && (f.maxPricePerPerson == null || p <= f.maxPricePerPerson),
  ).length;
}

export function currencySymbol(currency: string): string {
  return ({ EUR: '€', USD: '$', GBP: '£' } as Record<string, string>)[currency] ?? `${currency} `;
}

function money(v: number, currency: string): string {
  return `${currencySymbol(currency)}${Number.isInteger(v) ? v : v.toFixed(2)}`;
}

/** "Any price", "€40 – €120", "From €40", "Up to €120". */
export function budgetRangeLabel(f: BudgetFilter, currency: string): string {
  const lo = f.minPricePerPerson;
  const hi = f.maxPricePerPerson;
  if (lo == null && hi == null) return 'Any price';
  if (lo != null && hi != null) return `${money(lo, currency)} – ${money(hi, currency)}`;
  if (lo != null) return `From ${money(lo, currency)}`;
  return `Up to ${money(hi as number, currency)}`;
}
