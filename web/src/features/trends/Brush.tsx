import { useRef, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { scaleLinear, scaleTime } from 'd3-scale';
import { area } from 'd3-shape';
import { addDays } from '../../lib/dates';
import { extentOf, type Point } from './series';
import { useWidth } from './useWidth';
import styles from './Trends.module.css';

const HEIGHT = 56;
const DAY = 86_400_000;

interface Props {
  history: Point[];
  from: Date;
  to: Date;
  onChange: (from: Date, to: Date) => void;
}

type Drag = { mode: 'move' | 'start' | 'end'; x0: number; from: Date; to: Date };

/**
 * The range brush (WEB.md §4): the whole history in miniature, with the chart's window on it.
 * Drag the window to move it, or its edges to resize it; with the keyboard, the arrows move it and
 * Shift with the arrows widens it.
 */
export function Brush({ history, from, to, onChange }: Props) {
  const { ref, width } = useWidth<HTMLDivElement>();
  const [draft, setDraft] = useState<{ from: Date; to: Date } | null>(null);
  const drag = useRef<Drag | null>(null);
  const first = history[0]?.date;
  const last = history[history.length - 1]?.date;
  if (!first || !last || history.length < 2) return null;

  const x = scaleTime().domain([first, last]).range([0, width]).clamp(true);
  const y = scaleLinear()
    .domain(extentOf({ metric: '', label: '', unit: null, slot: 0, points: history }))
    .range([HEIGHT - 4, 4]);
  const shape = area<Point>()
    .defined((p) => (p.trend ?? p.value) != null)
    .x((p) => x(p.date))
    .y0(HEIGHT)
    .y1((p) => y((p.trend ?? p.value)!));

  const shown = draft ?? { from, to };
  const left = x(shown.from < first ? first : shown.from);
  const right = x(shown.to > last ? last : shown.to);
  const span = Math.max(1, Math.round((shown.to.getTime() - shown.from.getTime()) / DAY));

  function clampWindow(start: Date, end: Date): { from: Date; to: Date } {
    let s = start;
    let e = end;
    if (s < first!) {
      e = new Date(e.getTime() + (first!.getTime() - s.getTime()));
      s = first!;
    }
    if (e > last!) {
      s = new Date(Math.max(first!.getTime(), s.getTime() - (e.getTime() - last!.getTime())));
      e = last!;
    }
    return { from: dayOf(s), to: dayOf(e) };
  }

  function onPointerDown(event: PointerEvent<HTMLDivElement>, mode: Drag['mode']) {
    event.stopPropagation();
    event.currentTarget.setPointerCapture(event.pointerId);
    drag.current = { mode, x0: event.clientX, from: shown.from, to: shown.to };
  }

  function onPointerMove(event: PointerEvent<HTMLDivElement>) {
    const d = drag.current;
    if (!d) return;
    const days = Math.round(((event.clientX - d.x0) / width) * ((last!.getTime() - first!.getTime()) / DAY));
    if (d.mode === 'move') setDraft(clampWindow(addDays(d.from, days), addDays(d.to, days)));
    if (d.mode === 'start') {
      const next = addDays(d.from, days);
      setDraft({ from: dayOf(next < first! ? first! : next >= d.to ? addDays(d.to, -1) : next), to: d.to });
    }
    if (d.mode === 'end') {
      const next = addDays(d.to, days);
      setDraft({
        from: d.from,
        to: dayOf(next > last! ? last! : next <= d.from ? addDays(d.from, 1) : next),
      });
    }
  }

  function onPointerUp() {
    if (drag.current && draft) onChange(draft.from, draft.to);
    drag.current = null;
    setDraft(null);
  }

  function onKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    const step = event.key === 'ArrowLeft' ? -1 : event.key === 'ArrowRight' ? 1 : 0;
    if (!step) return;
    event.preventDefault();
    event.stopPropagation();
    const days = Math.max(1, Math.round(span / 10)) * step;
    const next = event.shiftKey
      ? { from: addDays(from, -days), to: to }
      : clampWindow(addDays(from, days), addDays(to, days));
    onChange(next.from < first! ? first! : next.from, next.to);
  }

  return (
    <div
      ref={ref}
      className={styles.brush}
      onPointerMove={onPointerMove}
      onPointerUp={onPointerUp}
      onPointerCancel={onPointerUp}
    >
      <svg width={width} height={HEIGHT} aria-hidden>
        <path d={shape(history) ?? ''} className={styles.brushArea} />
      </svg>
      <div
        className={styles.brushWindow}
        style={{ left, width: Math.max(6, right - left) }}
        role="slider"
        tabIndex={0}
        aria-label="Chart window"
        aria-valuetext={`${span + 1} days`}
        aria-valuenow={span + 1}
        onPointerDown={(event) => onPointerDown(event, 'move')}
        onKeyDown={onKeyDown}
      >
        <div
          className={`${styles.brushEdge} ${styles.brushStart}`}
          onPointerDown={(e) => onPointerDown(e, 'start')}
        />
        <div
          className={`${styles.brushEdge} ${styles.brushEnd}`}
          onPointerDown={(e) => onPointerDown(e, 'end')}
        />
      </div>
    </div>
  );
}

function dayOf(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}
