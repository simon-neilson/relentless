import { useState } from 'react';
import type { Entry } from '../../api/types';
import { formatTime } from '../../lib/dates';
import { usePanel } from '../../shell/panel';
import { GlassCard } from '../../ui/GlassCard';
import { Segmented } from '../../ui/Segmented';
import { EntryBadge } from '../entries/EntryBadge';
import { EntryDetails } from '../entries/EntryDetails';
import { useBodyUnit } from '../settings/bodyUnits';
import {
  classOf,
  entryAmount,
  kindOf,
  MEAL_SLOT,
  SOURCE_LABEL,
  type EntryClass,
} from '../entries/entryClass';
import styles from './Today.module.css';

type Filter = 'all' | EntryClass;

/**
 * The day's timeline (WEB.md §4): its own column, filtered by class, read left to right after the
 * cards. An entry opens in the panel's Details tab.
 */
export function Timeline({
  entries,
  failed,
  loading,
}: {
  entries: Entry[];
  failed: boolean;
  loading: boolean;
}) {
  const panel = usePanel();
  const body = useBodyUnit();
  const [filter, setFilter] = useState<Filter>('all');
  // By time, with all-day entries (a day's steps) last.
  const live = entries
    .filter((entry) => !entry.deleted)
    .sort((a, b) => (a.time ?? '99').localeCompare(b.time ?? '99'));
  const count = (c: EntryClass) => live.filter((entry) => classOf(entry) === c).length;
  const segments: { value: Filter; label: string }[] = [{ value: 'all', label: `All ${live.length}` }];
  for (const [value, name] of [
    ['in', 'In'],
    ['out', 'Out'],
    ['estimated', 'Estimated'],
    ['other', 'Other'],
  ] as const) {
    const n = count(value);
    if (n > 0) segments.push({ value, label: `${name} ${n}` });
  }
  const current = segments.some((s) => s.value === filter) ? filter : 'all';
  const shown = current === 'all' ? live : live.filter((entry) => classOf(entry) === current);
  const selected = panel.tab === 'details' && panel.open ? panel.details?.key : undefined;

  return (
    <GlassCard className={`${styles.card} ${styles.timeline}`} aria-labelledby="timeline-title">
      <header className={styles.cardHead}>
        <h2 id="timeline-title">Timeline</h2>
        <span className="muted">By time</span>
      </header>
      {segments.length > 2 && (
        <Segmented label="Show" size="small" segments={segments} value={current} onChange={setFilter} />
      )}
      {failed ? (
        <p className="muted">The day’s entries couldn’t be loaded.</p>
      ) : loading ? (
        <p className="muted">Loading…</p>
      ) : shown.length === 0 ? (
        <p className="muted">Nothing logged yet.</p>
      ) : (
        <ul className={styles.entries}>
          {shown.map((entry) => (
            <li key={entry.id}>
              <button
                type="button"
                className={styles.entry}
                aria-current={selected === entry.id ? 'true' : undefined}
                onClick={() =>
                  panel.showDetails({
                    key: entry.id!,
                    label: entry.description ?? 'Entry',
                    content: <EntryDetails entry={entry} />,
                  })
                }
              >
                <EntryBadge entry={entry} />
                <span className={styles.entryText}>
                  <span className={styles.entryTitle}>{entry.description}</span>
                  <span className="muted caption">{subline(entry)}</span>
                </span>
                <span className={`${styles.entryAmount} ${classOf(entry) === 'estimated' ? 'muted' : ''}`}>
                  {entryAmount(entry, body)}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </GlassCard>
  );
}

function subline(entry: Entry): string {
  const time = entry.time ? formatTime(entry.time) : 'all day';
  const what = entry.food?.mealSlot
    ? MEAL_SLOT[entry.food.mealSlot]
    : (entry.activity?.sourceDevice ?? (entry.source === 'HEALTH_CONNECT' ? null : kindOf(entry).name));
  const provenance =
    entry.provenance === 'ESTIMATED'
      ? 'estimated'
      : entry.provenance === 'RECONSTRUCTED'
        ? 'filled in later'
        : null;
  const source =
    entry.source === 'HEALTH_CONNECT' && !entry.activity?.sourceDevice ? SOURCE_LABEL.HEALTH_CONNECT : null;
  return [time, what, provenance, source].filter(Boolean).join(' · ');
}
