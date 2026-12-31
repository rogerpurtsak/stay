import { openBooking } from './booking';
import { stay } from '../test/fixtures';

function deps() {
  return {
    openURL: jest.fn().mockResolvedValue(undefined),
    report: jest.fn().mockResolvedValue(undefined),
  };
}

const bookable = stay({ id: 'm1', source: 'MOCK', bookingAvailable: true, bookingUrl: 'https://www.booking.com/x' });

describe('openBooking', () => {
  it('opens the link of a bookable demo stay and reports the click once for the trip', () => {
    const d = deps();
    expect(openBooking(bookable, 'trip-1', d)).toBe(true);
    expect(d.openURL).toHaveBeenCalledWith('https://www.booking.com/x');
    expect(d.report).toHaveBeenCalledTimes(1);
    expect(d.report).toHaveBeenCalledWith('trip-1', 'm1');
  });

  it('never opens a link or reports a booking event for a sandbox property, even if it carries a URL', () => {
    const d = deps();
    const sandbox = stay({ source: 'LITEAPI_SANDBOX', bookingAvailable: true, bookingUrl: 'https://example.test/book' });
    expect(openBooking(sandbox, 'trip-1', d)).toBe(false);
    expect(d.openURL).not.toHaveBeenCalled();
    expect(d.report).not.toHaveBeenCalled();
  });

  it('does nothing for a demo stay without a usable link', () => {
    const d = deps();
    expect(openBooking(stay({ bookingAvailable: true, bookingUrl: null }), 'trip-1', d)).toBe(false);
    expect(openBooking(stay({ bookingAvailable: false, bookingUrl: 'https://www.booking.com/x' }), 'trip-1', d)).toBe(false);
    expect(d.openURL).not.toHaveBeenCalled();
    expect(d.report).not.toHaveBeenCalled();
  });

  it('a failing or throwing analytics report never blocks opening the link', async () => {
    const d = deps();
    d.report.mockRejectedValue(new Error('offline'));
    expect(openBooking(bookable, 'trip-1', d)).toBe(true);
    const t = deps();
    t.report.mockImplementation(() => { throw new Error('boom'); });
    expect(openBooking(bookable, 'trip-1', t)).toBe(true);
    expect(t.openURL).toHaveBeenCalled();
    await Promise.resolve();
  });

  it('without a trip context the link opens but nothing is reported', () => {
    const d = deps();
    expect(openBooking(bookable, undefined, d)).toBe(true);
    expect(d.report).not.toHaveBeenCalled();
  });
});
