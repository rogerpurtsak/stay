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
    // with several guests show what each one pays, the same figure the budget filter uses
    const perPerson = stay.guests && stay.guests > 1 && stay.pricePerPersonNight != null
      ? `≈ ${formatMoney(stay.pricePerPersonNight, stay.currency)} / person / night`
      : null;
    const nightly = perPerson ?? (stay.priceFrom != null ? `≈ ${formatMoney(stay.priceFrom, stay.currency)} / night` : null);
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

const MAX_GALLERY = 8;

/** Photos to show, most relevant first: the offered room's own photos, then the property's. */
export function galleryUrls(stay: Pick<Stay, 'imageUrls'> & Partial<Pick<Stay, 'roomImageUrls'>>): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const u of [...(stay.roomImageUrls ?? []), ...(stay.imageUrls ?? [])]) {
    if (u && !seen.has(u)) { seen.add(u); out.push(u); }
  }
  return out.slice(0, MAX_GALLERY);
}

export type RoomSummary = {
  /** e.g. "Double Room" */
  title: string;
  /** e.g. "Breakfast Included · Free cancellation · for 2 guests" */
  details: string;
  /** e.g. "2 × Twin bed · 22 m²" */
  facts: string | null;
};

/** The room this price buys, or null when the provider didn't name one (never invented). */
export function roomSummary(stay: Stay): RoomSummary | null {
  if (stay.quoteStatus !== 'CURRENT' || !stay.roomName) return null;
  const parts: string[] = [];
  if (stay.boardName) parts.push(stay.boardName);
  if (stay.refundable === true) parts.push('Free cancellation');
  if (stay.refundable === false) parts.push('Non-refundable');
  if (stay.guests) parts.push(`for ${stay.guests} guest${stay.guests === 1 ? '' : 's'}`);
  const facts = [
    stay.beds && stay.beds.length > 0 ? stay.beds.join(' · ') : null,
    stay.roomSizeSqm ? `${stay.roomSizeSqm} m²` : null,
  ].filter(Boolean).join(' · ');
  return { title: stay.roomName, details: parts.join(' · '), facts: facts || null };
}
