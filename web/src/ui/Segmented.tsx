import { useId, type KeyboardEvent } from 'react';
import styles from './Segmented.module.css';

export interface Segment<T extends string> {
  value: T;
  label: string;
}

interface Props<T extends string> {
  label: string;
  segments: Segment<T>[];
  value: T;
  onChange: (value: T) => void;
  size?: 'small' | 'medium';
}

/** A row of mutually exclusive choices, as radio buttons, moved with the arrow keys. */
export function Segmented<T extends string>({ label, segments, value, onChange, size = 'medium' }: Props<T>) {
  const name = useId();
  function onKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    const index = segments.findIndex((s) => s.value === value);
    const delta = event.key === 'ArrowRight' ? 1 : event.key === 'ArrowLeft' ? -1 : 0;
    if (!delta) return;
    event.preventDefault();
    const next = segments[(index + delta + segments.length) % segments.length];
    if (next) onChange(next.value);
    const buttons = event.currentTarget.querySelectorAll('button');
    buttons[(index + delta + segments.length) % segments.length]?.focus();
  }
  return (
    <div
      role="radiogroup"
      aria-label={label}
      className={`${styles.group} ${styles[size]}`}
      onKeyDown={onKeyDown}
    >
      {segments.map((segment) => {
        const checked = segment.value === value;
        return (
          <button
            key={segment.value}
            type="button"
            role="radio"
            name={name}
            aria-checked={checked}
            tabIndex={checked ? 0 : -1}
            className={styles.segment}
            onClick={() => onChange(segment.value)}
          >
            {segment.label}
          </button>
        );
      })}
    </div>
  );
}
