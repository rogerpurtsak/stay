import { galleryUrls } from './format';
import { Stay } from './types';

/** Cards ahead of the current one whose images are warmed (issue #47: next 2–3 cards). */
export const PREFETCH_AHEAD = 3;

export type Prefetcher = {
  /**
   * Warms the first photo of the cards after `current` (and the second photo of the very next card, which is one
   * tap away in the carousel). Each URL is requested at most once per deck; failures are swallowed.
   * Returns the URLs newly requested by this call.
   */
  ahead: (stays: Stay[], current: number) => string[];
  /** Warms the given stays' first photos, e.g. after a card's room photos were loaded. */
  stays: (stays: Stay[]) => string[];
  reset: () => void;
};

export function createPrefetcher(prefetch: (url: string) => Promise<unknown>, ahead = PREFETCH_AHEAD): Prefetcher {
  const requested = new Set<string>();

  const warm = (urls: (string | undefined)[]) => {
    const fresh: string[] = [];
    for (const url of urls) {
      if (!url || requested.has(url)) continue;
      requested.add(url);
      fresh.push(url);
      try {
        // a failed prefetch must never surface; forget it so a later attempt can retry
        prefetch(url).catch(() => { requested.delete(url); });
      } catch {
        requested.delete(url);
      }
    }
    return fresh;
  };

  return {
    ahead(stays, current) {
      const next = stays.slice(current + 1, current + 1 + ahead);
      const urls = next.map(s => galleryUrls(s)[0]);
      if (next[0]) urls.push(galleryUrls(next[0])[1]);
      return warm(urls);
    },
    stays(list) {
      return warm(list.map(s => galleryUrls(s)[0]));
    },
    reset() {
      requested.clear();
    },
  };
}
