// Motion helpers for the web (DESIGN.md §4): the same rules as the phone's lib/ui/motion.dart.
// Animate only when something happened, never overshoot, and honour prefers-reduced-motion.
import { useEffect, useRef, useState } from 'react';

const QUERY = '(prefers-reduced-motion: reduce)';

function prefersReduced(): boolean {
  return typeof window.matchMedia === 'function' && window.matchMedia(QUERY).matches;
}

/** Whether the browser asks for reduced motion, kept up to date as the setting changes. */
export function useReducedMotion(): boolean {
  const [reduced, setReduced] = useState(prefersReduced);
  useEffect(() => {
    if (typeof window.matchMedia !== 'function') return;
    const list = window.matchMedia(QUERY);
    const onChange = () => setReduced(list.matches);
    list.addEventListener('change', onChange);
    return () => list.removeEventListener('change', onChange);
  }, []);
  return reduced;
}

/** ease.emphasized, cubic-bezier(.16, 1, .3, 1): fast out, long settle, never past the end. */
export function emphasized(t: number): number {
  // A close fit to the curve that can't overshoot: ease-out at the fifth power.
  return 1 - Math.pow(1 - Math.min(Math.max(t, 0), 1), 5);
}

const played = new Set<string>();

/** True the first time it's asked about `key` in this page load, so an entrance or moment plays once. */
export function firstTime(key: string): boolean {
  if (played.has(key)) return false;
  played.add(key);
  return true;
}

/** For tests. */
export function resetEntrances(): void {
  played.clear();
}

/**
 * A figure that moves from the value it last showed to its new one over `durationMs`. The first
 * time it shows its value at once, unless `revealFrom` gives the share of the value to count from.
 * With reduced motion it always shows the value at once.
 */
export function useAnimatedFigure(
  value: number,
  { revealFrom, durationMs = 700 }: { revealFrom?: number; durationMs?: number } = {},
): number {
  const reduced = useReducedMotion();
  const [shown, setShown] = useState(() =>
    revealFrom === undefined || reduced ? value : value * revealFrom,
  );
  const from = useRef(shown);
  useEffect(() => {
    if (reduced) {
      from.current = value;
      return;
    }
    const start = from.current;
    if (start === value) return;
    let frame = 0;
    const began = performance.now();
    const step = (now: number) => {
      const t = Math.min(1, (now - began) / durationMs);
      const next = start + (value - start) * emphasized(t);
      from.current = next;
      setShown(t < 1 ? next : value);
      if (t < 1) frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);
    return () => cancelAnimationFrame(frame);
  }, [value, reduced, durationMs]);
  return reduced ? value : shown;
}
