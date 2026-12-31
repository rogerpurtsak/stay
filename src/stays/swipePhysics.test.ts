import { dampingRatio, exitDuration, releaseDecision, RETURN_SPRING } from './swipePhysics';

const W = 400; // distance threshold 120 px, fling minimum 48 px

describe('return spring', () => {
  it('is underdamped enough to overshoot slightly, but not wobbly', () => {
    const r = dampingRatio(RETURN_SPRING);
    expect(r).toBeGreaterThan(0.5);
    expect(r).toBeLessThan(0.75);
    expect(RETURN_SPRING.overshootClamping).toBe(false);
  });
});

describe('releaseDecision', () => {
  it('decides by distance past 30% of the width', () => {
    expect(releaseDecision(121, 0, W)).toBe('like');
    expect(releaseDecision(-121, 0, W)).toBe('pass');
    expect(releaseDecision(119, 0, W)).toBe('cancel');
    expect(releaseDecision(-119, 0, W)).toBe('cancel');
  });

  it('accepts a quick flick with less distance, in the flick direction only', () => {
    expect(releaseDecision(60, 1.2, W)).toBe('like');
    expect(releaseDecision(-60, -1.2, W)).toBe('pass');
    expect(releaseDecision(60, -1.2, W)).toBe('cancel');   // dragged right, flicked back left
    expect(releaseDecision(-60, 1.2, W)).toBe('cancel');
  });

  it('never counts a tiny twitch as a vote, however fast', () => {
    expect(releaseDecision(20, 5, W)).toBe('cancel');
    expect(releaseDecision(-20, -5, W)).toBe('cancel');
    expect(releaseDecision(0, 0, W)).toBe('cancel');
  });
});

describe('exitDuration', () => {
  it('uses the default for taps and slow drags and shortens, bounded, for fast flicks', () => {
    expect(exitDuration(0)).toBe(250);
    expect(exitDuration(0.5)).toBe(250);
    expect(exitDuration(2)).toBeLessThan(250);
    expect(exitDuration(-2)).toBe(exitDuration(2));
    expect(exitDuration(50)).toBe(140);
    expect(exitDuration(NaN)).toBe(250);
  });
});
