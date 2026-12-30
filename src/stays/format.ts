import { Stay } from './types';

export function formatMoney(amount: number, currency: string | null | undefined): string {
  const cur = currency || 'EUR';
  const whole = Number.isInteger(amount);
  try {
    return new Intl.NumberFormat('en', {
      style: 'currency',
      currency: cur,
      minimumFractionDigits: whole ? 0 : 2,
      maximumFractionDigits: 2,
    }).format(amount);
  } catch {
    return `${amount} ${cur}`;
  }
}

export type PriceSummary = {
  status: Stay['quoteStatus'];
  /** Main line, e.g. "€600 total". Null never happens: there is always a truthful statement to show. */
  primary: string;
  /** e.g. "≈ €100 / night · 6 nights" */
  secondary: string | null;
  /** Fees caveat. Never claims "all-in" unless the provider said so. */
  note: string | null;
  /** True when `primary` is a real current price. */
  hasPrice: boolean;
};

export function priceSummary(stay: Stay): PriceSummary {
  const status = stay.quoteStatus ?? 'NONE';

  if (status === 'CURRENT' && stay.priceTotal != null) {
    const nights = stay.nights && stay.nights > 0 ? stay.nights : null;
    const nightly = stay.priceFrom != null ? `≈ ${formatMoney(stay.priceFrom, stay.currency)} / night` : null;
    const secondary = [nightly, nights ? `${nights} night${nights === 1 ? '' : 's'}` : null]
      .filter(Boolean)
      .join(' · ');

    let note: string | null = null;
    if (stay.taxStatus === 'EXTRA_DUE_AT_PROPERTY') {
      note = stay.extraFeesTotal != null
        ? `+ ${formatMoney(stay.extraFeesTotal, stay.currency)} fees payable at the property`
        : '+ extra fees payable at the property';
    } else if (stay.taxStatus === 'UNKNOWN' && stay.source !== 'MOCK') {
      note = 'Taxes & fees may not be included';
    }
    return {
      status,
      primary: `${formatMoney(stay.priceTotal, stay.currency)} total`,
      secondary: secondary || null,
      note,
      hasPrice: true,
    };
  }

  if (status === 'CURRENT' && stay.priceFrom != null) {
    // legacy shape: a nightly figure only
    return { status, primary: `${formatMoney(stay.priceFrom, stay.currency)} / night`, secondary: null, note: null, hasPrice: true };
  }
  if (status === 'EXPIRED') {
    return { status, primary: 'Price expired', secondary: 'Refresh to see the current price', note: null, hasPrice: false };
  }
  if (status === 'UNAVAILABLE') {
    return { status, primary: 'Not available', secondary: 'No offer for these dates right now', note: null, hasPrice: false };
  }
  return { status: 'NONE', primary: 'Price unavailable', secondary: null, note: null, hasPrice: false };
}

/** Sandbox quotes are test values and sandbox cards cannot be booked. */
export function isSandbox(stay: Pick<Stay, 'source'>): boolean {
  return stay.source === 'LITEAPI_SANDBOX';
}

export const SANDBOX_LABEL = 'Sandbox • booking not available';

export function canBook(stay: Stay): boolean {
  return !isSandbox(stay) && stay.bookingAvailable === true && !!stay.bookingUrl;
}

/** LiteAPI guest ratings are out of 10 (observed in the sandbox); the seeded demo data is out of 5. */
export function ratingLabel(stay: Pick<Stay, 'rating' | 'reviewCount'> & Partial<Pick<Stay, 'source'>>): string | null {
  if (stay.rating == null) return null;
  const reviews = stay.reviewCount != null && stay.reviewCount > 0 ? ` (${stay.reviewCount})` : '';
  return stay.source === 'LITEAPI_SANDBOX' ? `★ ${stay.rating}/10${reviews}` : `★ ${stay.rating}${reviews}`;
}

export function hasExpiredQuotes(stays: Stay[]): boolean {
  return stays.some(s => s.quoteStatus === 'EXPIRED');
}
