import { createPrefetcher } from './prefetch';
import { stay } from '../test/fixtures';

const deck = [0, 1, 2, 3, 4, 5].map(i =>
  stay({ id: `s${i}`, imageUrls: [`https://img/${i}-a.jpg`, `https://img/${i}-b.jpg`] }),
);

describe('createPrefetcher', () => {
  it('warms the first photo of the next three cards plus the next card’s second photo', () => {
    const fetch = jest.fn().mockResolvedValue(true);
    const p = createPrefetcher(fetch);
    expect(p.ahead(deck, 0)).toEqual(['https://img/1-a.jpg', 'https://img/2-a.jpg', 'https://img/3-a.jpg', 'https://img/1-b.jpg']);
    expect(fetch).toHaveBeenCalledTimes(4);
  });

  it('after a swipe only the newly reachable card is requested; nothing is fetched twice', () => {
    const fetch = jest.fn().mockResolvedValue(true);
    const p = createPrefetcher(fetch);
    p.ahead(deck, 0);
    fetch.mockClear();
    expect(p.ahead(deck, 1)).toEqual(['https://img/4-a.jpg', 'https://img/2-b.jpg']);
    expect(p.ahead(deck, 1)).toEqual([]);
    expect(fetch).toHaveBeenCalledTimes(2);
  });

  it('prefers room photos (gallery order) and skips cards without photos', () => {
    const fetch = jest.fn().mockResolvedValue(true);
    const p = createPrefetcher(fetch);
    const list = [stay({ id: 'a' }), stay({ id: 'b', roomImageUrls: ['https://room/b.jpg'], imageUrls: ['https://facade/b.jpg'] }), stay({ id: 'c' })];
    expect(p.ahead(list, 0)).toEqual(['https://room/b.jpg', 'https://facade/b.jpg']);
  });

  it('stops at the end of the deck', () => {
    const p = createPrefetcher(jest.fn().mockResolvedValue(true));
    expect(p.ahead(deck, 5)).toEqual([]);
    expect(p.ahead(deck, 4)).toEqual(['https://img/5-a.jpg', 'https://img/5-b.jpg']);
  });

  it('a failed prefetch is swallowed and may be retried later; reset starts a fresh deck', async () => {
    const fetch = jest.fn().mockRejectedValueOnce(new Error('404')).mockResolvedValue(true);
    const p = createPrefetcher(fetch, 1);
    expect(p.stays([deck[0]])).toEqual(['https://img/0-a.jpg']);
    await new Promise<void>(r => setImmediate(() => r()));
    expect(p.stays([deck[0]])).toEqual(['https://img/0-a.jpg']);   // retried after the failure
    expect(p.stays([deck[0]])).toEqual([]);
    p.reset();
    expect(p.stays([deck[0]])).toEqual(['https://img/0-a.jpg']);

    const throwing = createPrefetcher(() => { throw new Error('sync'); });
    expect(() => throwing.ahead(deck, 0)).not.toThrow();
  });
});
