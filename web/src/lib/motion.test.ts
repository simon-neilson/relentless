import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { emphasized, firstTime, resetEntrances, useAnimatedFigure } from './motion';

describe('firstTime', () => {
  beforeEach(resetEntrances);

  it('is true once per key', () => {
    expect(firstTime('today-2026-12-03')).toBe(true);
    expect(firstTime('today-2026-12-03')).toBe(false);
    expect(firstTime('today-2026-12-04')).toBe(true);
  });
});

describe('emphasized', () => {
  it('runs from 0 to 1 without passing the end', () => {
    expect(emphasized(0)).toBe(0);
    expect(emphasized(1)).toBe(1);
    for (let t = 0; t <= 1; t += 0.05) expect(emphasized(t)).toBeLessThanOrEqual(1);
  });
});

describe('useAnimatedFigure', () => {
  beforeEach(() =>
    vi.useFakeTimers({ toFake: ['requestAnimationFrame', 'cancelAnimationFrame', 'performance'] }),
  );
  afterEach(() => vi.useRealTimers());

  it('shows the value at once the first time', () => {
    const { result } = renderHook(() => useAnimatedFigure(6420));
    expect(result.current).toBe(6420);
  });

  it('counts from where it was to the new value', () => {
    const { result, rerender } = renderHook(({ v }) => useAnimatedFigure(v), { initialProps: { v: 100 } });
    rerender({ v: 200 });
    act(() => {
      vi.advanceTimersByTime(100);
    });
    expect(result.current).toBeGreaterThan(100);
    expect(result.current).toBeLessThan(200);
    act(() => {
      vi.advanceTimersByTime(1000);
    });
    expect(result.current).toBe(200);
  });

  it('reveals from a share of its value when asked', () => {
    const { result } = renderHook(() => useAnimatedFigure(1000, { revealFrom: 0.9 }));
    expect(result.current).toBe(900);
  });
});
