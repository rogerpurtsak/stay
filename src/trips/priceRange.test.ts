import {
  budgetRangeLabel, countInBudget, filterToSelection, histogram, positionOf, selectionToFilter, sliderScale, snap, valueAt,
} from './priceRange';

const prices = [30, 35, 45, 75, 118];

describe('sliderScale', () => {
  it('spans the trip prices rounded outwards to a readable step', () => {
    expect(sliderScale(prices)).toEqual({ min: 30, max: 120, step: 5 });
    expect(sliderScale([42, 380])).toEqual({ min: 40, max: 380, step: 10 });
    expect(sliderScale([1200, 2600])).toEqual({ min: 1200, max: 2600, step: 25 });
  });

  it('has a usable span for one price and none for no prices', () => {
    expect(sliderScale([50])).toEqual({ min: 50, max: 55, step: 5 });
    expect(sliderScale([])).toBeNull();
  });
});

describe('histogram', () => {
  it('counts every price once, the maximum in the last bin', () => {
    const scale = sliderScale(prices)!;
    const bars = histogram(prices, scale, 9);       // 10 per bin
    expect(bars).toEqual([2, 1, 0, 0, 1, 0, 0, 0, 1]);
    expect(bars.reduce((a, b) => a + b, 0)).toBe(prices.length);
  });
});

describe('handles', () => {
  const scale = { min: 30, max: 120, step: 5 };

  it('snap to the step and stay inside the scale', () => {
    expect(snap(47, scale)).toBe(45);
    expect(snap(48, scale)).toBe(50);
    expect(snap(10, scale)).toBe(30);
    expect(snap(500, scale)).toBe(120);
  });

  it('map between pixels and prices', () => {
    expect(valueAt(0, 300, scale)).toBe(30);
    expect(valueAt(150, 300, scale)).toBe(75);
    expect(valueAt(999, 300, scale)).toBe(120);
    expect(valueAt(-20, 300, scale)).toBe(30);
    expect(positionOf(75, 300, scale)).toBe(150);
    expect(valueAt(positionOf(65, 300, scale), 300, scale)).toBe(65);
  });

  it('at the ends mean no bound, so the full range sends no budget', () => {
    expect(selectionToFilter(30, 120, scale)).toEqual({ minPricePerPerson: null, maxPricePerPerson: null });
    expect(selectionToFilter(40, 120, scale)).toEqual({ minPricePerPerson: 40, maxPricePerPerson: null });
    expect(selectionToFilter(30, 80, scale)).toEqual({ minPricePerPerson: null, maxPricePerPerson: 80 });
  });

  it('start at a saved budget, clamped to today’s prices', () => {
    expect(filterToSelection({ minPricePerPerson: null, maxPricePerPerson: null }, scale)).toEqual([30, 120]);
    expect(filterToSelection({ minPricePerPerson: 40, maxPricePerPerson: 80 }, scale)).toEqual([40, 80]);
    expect(filterToSelection({ minPricePerPerson: 10, maxPricePerPerson: 900 }, scale)).toEqual([30, 120]);
  });
});

describe('budget', () => {
  it('counts the stays it keeps with inclusive bounds', () => {
    expect(countInBudget(prices, { minPricePerPerson: 35, maxPricePerPerson: 75 })).toBe(3);
    expect(countInBudget(prices, { minPricePerPerson: null, maxPricePerPerson: null })).toBe(5);
  });

  it('is labelled like a booking site', () => {
    expect(budgetRangeLabel({ minPricePerPerson: null, maxPricePerPerson: null }, 'EUR')).toBe('Any price');
    expect(budgetRangeLabel({ minPricePerPerson: 40, maxPricePerPerson: 120 }, 'EUR')).toBe('€40 – €120');
    expect(budgetRangeLabel({ minPricePerPerson: 40, maxPricePerPerson: null }, 'USD')).toBe('From $40');
    expect(budgetRangeLabel({ minPricePerPerson: null, maxPricePerPerson: 62.5 }, 'EUR')).toBe('Up to €62.50');
  });
});
