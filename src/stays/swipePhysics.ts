/**
 * Tuning for the swipe card (issue #47). Pure numbers so they can be tested without React Native.
 */

/**
 * Return snap when a swipe is cancelled. Underdamped on purpose (damping ratio ≈ 0.6) so the card slightly
 * overshoots its rest position and settles: springy, not a flat rubber band. A higher ratio feels dead,
 * a lower one wobbles.
 */
export const RETURN_SPRING = {
  stiffness: 260,
  damping: 19,
  mass: 1,
  overshootClamping: false,
  restDisplacementThreshold: 0.5,
  restSpeedThreshold: 0.5,
} as const;

export function dampingRatio(s: { stiffness: number; damping: number; mass: number }): number {
  return s.damping / (2 * Math.sqrt(s.stiffness * s.mass));
}

/** Fraction of the screen width the card must travel to count as a decision. */
export const SWIPE_DISTANCE_RATIO = 0.3;
/** A quick flick (px/ms) decides with less distance… */
export const FLING_VELOCITY = 0.8;
/** …but never with less than this fraction of the screen width, so a twitch is not a vote. */
export const FLING_MIN_DISTANCE_RATIO = 0.12;

export type SwipeDecision = 'like' | 'pass' | 'cancel';

/** What a released drag means: dx in px (positive = right), vx in px/ms as reported by PanResponder. */
export function releaseDecision(dx: number, vx: number, screenWidth: number): SwipeDecision {
  const distance = screenWidth * SWIPE_DISTANCE_RATIO;
  const flingDistance = screenWidth * FLING_MIN_DISTANCE_RATIO;
  if (dx > distance || (dx > flingDistance && vx > FLING_VELOCITY)) return 'like';
  if (dx < -distance || (dx < -flingDistance && vx < -FLING_VELOCITY)) return 'pass';
  return 'cancel';
}

/** Fly-out duration: a fast flick leaves faster, a slow drag or a button tap uses the default. */
export function exitDuration(vx: number): number {
  const speed = Math.abs(vx);
  if (!Number.isFinite(speed) || speed <= FLING_VELOCITY) return 250;
  return Math.max(140, Math.round(250 - (speed - FLING_VELOCITY) * 80));
}
