import { act, renderHook } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { SENT_THANKS_MS, useSentThanks } from './SomethingOff';

// After a note is sent, the thanks shows briefly and then the button reads Something's off? again
// (FR-ADM-16), so it's clear another note can be sent.
afterEach(() => vi.useRealTimers());

describe('the thanks after a note is sent', () => {
  it('goes back to the button after a few seconds', () => {
    vi.useFakeTimers();
    const { result } = renderHook(() => useSentThanks());
    expect(result.current[0]).toBe(false);
    act(() => result.current[1](true));
    expect(result.current[0]).toBe(true);
    act(() => vi.advanceTimersByTime(SENT_THANKS_MS - 1));
    expect(result.current[0]).toBe(true);
    act(() => vi.advanceTimersByTime(1));
    expect(result.current[0]).toBe(false);
  });

  it('stays off when nothing was sent', () => {
    vi.useFakeTimers();
    const { result } = renderHook(() => useSentThanks());
    act(() => result.current[1](false));
    act(() => vi.advanceTimersByTime(SENT_THANKS_MS * 2));
    expect(result.current[0]).toBe(false);
  });
});
