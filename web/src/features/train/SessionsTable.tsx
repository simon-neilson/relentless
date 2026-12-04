import { useState } from 'react';
import { ArrowDown, ArrowUp } from 'lucide-react';
import type { WorkoutItem } from '../../api/types';
import { usePanel } from '../../shell/panel';
import { GlassCard } from '../../ui/GlassCard';
import { Segmented } from '../../ui/Segmented';
import { TableActions } from '../../ui/TableActions';
import { useWorkouts } from './data';
import { arrowPercent, longDay, minutesBetween, volume } from './format';
import { recordsWeight, useSessionCatalog, type SessionCategoriesResponse } from './sessionMenu';
import styles from './Train.module.css';
import { WorkoutDetails } from './WorkoutDetails';
import { symbol, useGymUnit, volumeIn, type WeightUnit } from './units';

type Column = 'date' | 'name' | 'minutes' | 'volume' | 'change';

const SPANS = [
  { value: '4', label: '4 weeks' },
  { value: '12', label: '12 weeks' },
  { value: '52', label: 'A year' },
] as const;

/**
 * Every session in the span, or only those of [typeIds] when given (a category's screen), as a table
 * to sort, copy or download; a row opens in the panel. Volume, in the gym default (FR-TRN-49), is for sessions that record
 * weight (FR-TRN-40): a table with none of them leaves it out.
 */
export function SessionsTable({ typeIds }: { typeIds?: ReadonlySet<string> } = {}) {
  const [span, setSpan] = useState<'4' | '12' | '52'>('12');
  const [sort, setSort] = useState<{ column: Column; descending: boolean }>({
    column: 'date',
    descending: true,
  });
  const workouts = useWorkouts(Number(span));
  const catalog = useSessionCatalog();
  const panel = usePanel();
  const unit = useGymUnit();
  const all = workouts.data?.workouts ?? [];
  const rows = sortWorkouts(
    typeIds ? all.filter((w) => w.sessionTypeId != null && typeIds.has(w.sessionTypeId)) : all,
    sort.column,
    sort.descending,
    catalog.data,
  );
  const weighed = (w: WorkoutItem) => isWeighed(w, catalog.data);
  const anyWeights = rows.length === 0 || rows.some(weighed);

  const header = (column: Column, label: string, numeric = false) => {
    const active = sort.column === column;
    return (
      <th
        scope="col"
        className={numeric ? styles.num : undefined}
        aria-sort={active ? (sort.descending ? 'descending' : 'ascending') : undefined}
      >
        <button
          type="button"
          className={styles.headButton}
          onClick={() => setSort({ column, descending: active ? !sort.descending : column !== 'name' })}
        >
          {label}
          {active && (sort.descending ? <ArrowDown aria-hidden /> : <ArrowUp aria-hidden />)}
        </button>
      </th>
    );
  };

  return (
    <GlassCard className={styles.card} aria-labelledby="sessions-title">
      <header className={styles.cardHead}>
        <h2 id="sessions-title" className={styles.grow}>
          Sessions
        </h2>
        <Segmented label="Span" size="small" segments={[...SPANS]} value={span} onChange={setSpan} />
        <TableActions
          text={(separator) => workoutsText(rows, separator, catalog.data, unit)}
          fileName="relentless-sessions"
        />
      </header>
      {workouts.isError ? (
        <p className="muted">The sessions couldn’t load.</p>
      ) : rows.length === 0 && !workouts.isPending ? (
        <p className="muted">No sessions in this span.</p>
      ) : (
        <div className={styles.tableScroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                {header('date', 'Date')}
                {header('name', 'Session')}
                <th scope="col" className={styles.num}>
                  Week
                </th>
                {header('minutes', 'Minutes', true)}
                {anyWeights && header('volume', `Volume (${symbol(unit)})`, true)}
                {anyWeights && header('change', 'Against last time', true)}
                <th scope="col" className={styles.num}>
                  Active kcal
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.map((workout) => {
                const change = changeOf(workout, catalog.data);
                const minutes =
                  workout.status === 'ACTIVE' ? null : minutesBetween(workout.startedAt, workout.endedAt);
                const open = () =>
                  panel.showDetails({
                    key: `workout:${workout.id}`,
                    label: workout.name ?? 'Session',
                    content: <WorkoutDetails id={workout.id!} />,
                  });
                const selected = panel.details?.key === `workout:${workout.id}`;
                return (
                  // The whole row opens the session; the date's button is its keyboard way in.
                  <tr
                    key={workout.id}
                    className={`${styles.clickableRow} ${selected ? styles.selectedRow : ''}`}
                    aria-current={selected ? 'true' : undefined}
                    onClick={(event) => {
                      if ((event.target as HTMLElement).closest('button, a')) return;
                      open();
                    }}
                  >
                    <td>
                      <button type="button" className={styles.linkButton} onClick={open}>
                        {longDay(workout.occurredOn)}
                      </button>
                    </td>
                    <td>
                      {workout.name}
                      {workout.status === 'ACTIVE' && <span className="caption muted"> · under way</span>}
                    </td>
                    <td className={styles.num}>{workout.weekNo ?? '–'}</td>
                    <td className={styles.num}>{minutes ?? '–'}</td>
                    {anyWeights && (
                      <td className={styles.num}>
                        {weighed(workout) ? volume(volumeIn(workout.volume, unit)) : '–'}
                      </td>
                    )}
                    {anyWeights && (
                      <td
                        className={`${styles.num} ${change == null ? '' : change >= 0 ? styles.upText : styles.downText}`}
                      >
                        {arrowPercent(change)}
                      </td>
                    )}
                    <td className={styles.num}>{workout.activeKcal ?? '–'}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </GlassCard>
  );
}

/** Whether a session is counted in kg: its type records weight, or it has some volume. */
function isWeighed(workout: WorkoutItem, catalog: SessionCategoriesResponse | undefined): boolean {
  return (workout.volume ?? 0) > 0 || recordsWeight(catalog, workout.sessionTypeId);
}

export function changeOf(workout: WorkoutItem, catalog?: SessionCategoriesResponse): number | null {
  if (!isWeighed(workout, catalog)) return null;
  const before = workout.previousVolume;
  if (before == null || before <= 0 || workout.volume == null) return null;
  // Half away from zero, as the phone rounds.
  const tenths = (workout.volume / before - 1) * 1000;
  return (Math.sign(tenths) * Math.round(Math.abs(tenths))) / 10;
}

export function sortWorkouts(
  rows: WorkoutItem[],
  column: Column,
  descending: boolean,
  catalog?: SessionCategoriesResponse,
): WorkoutItem[] {
  const value = (w: WorkoutItem): string | number | null => {
    switch (column) {
      case 'date':
        return w.startedAt ?? w.occurredOn ?? null;
      case 'name':
        return w.name?.toLowerCase() ?? null;
      case 'minutes':
        return minutesBetween(w.startedAt, w.endedAt);
      case 'volume':
        return isWeighed(w, catalog) ? (w.volume ?? null) : null;
      case 'change':
        return changeOf(w, catalog);
    }
  };
  const sign = descending ? -1 : 1;
  return [...rows].sort((a, b) => {
    const x = value(a);
    const y = value(b);
    if (x == null && y == null) return 0;
    if (x == null) return 1; // gaps last either way
    if (y == null) return -1;
    return x < y ? -sign : x > y ? sign : 0;
  });
}

function workoutsText(
  rows: WorkoutItem[],
  separator: '\t' | ',',
  catalog: SessionCategoriesResponse | undefined,
  unit: WeightUnit,
): string {
  const u = symbol(unit);
  const lines = [
    ['Date', 'Session', 'Week', 'Minutes', `Volume (${u})`, `Previous (${u})`, 'Active kcal'].join(separator),
  ];
  for (const w of rows) {
    const name =
      separator === ',' && /[",\n]/.test(w.name ?? '')
        ? `"${(w.name ?? '').replace(/"/g, '""')}"`
        : (w.name ?? '');
    lines.push(
      [
        w.occurredOn ?? '',
        name,
        w.weekNo ?? '',
        minutesBetween(w.startedAt, w.endedAt) ?? '',
        w.volume == null || !isWeighed(w, catalog) ? '' : Math.round(volumeIn(w.volume, unit)!),
        w.previousVolume == null || !isWeighed(w, catalog)
          ? ''
          : Math.round(volumeIn(w.previousVolume, unit)!),
        w.activeKcal ?? '',
      ].join(separator),
    );
  }
  return lines.join('\n');
}
