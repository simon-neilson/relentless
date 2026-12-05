import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { SlowLoadNote } from './SlowLoadNote';

describe('SlowLoadNote', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('says nothing for a quick load, then what is happening', () => {
    render(<SlowLoadNote />);
    expect(screen.queryByRole('status')).toBeNull();
    act(() => vi.advanceTimersByTime(2000));
    expect(screen.getByRole('status').textContent).toMatch(/Waking up the server/);
    act(() => vi.advanceTimersByTime(6000));
    expect(screen.getByRole('status').textContent).toMatch(/Still loading/);
  });
});
