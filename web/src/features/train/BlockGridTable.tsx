import { useState, type CSSProperties, type ReactNode } from 'react';
import { ArrowDown, ChevronDown, ChevronRight } from 'lucide-react';
import type { BlockGrid, GridExercise } from '../../api/types';
import { useNavigate } from 'react-router';
import { usePanel } from '../../shell/panel';
import { exercisePath } from './exercisePath';
import { arrowPercent, percent, set, volume, volumeText } from './format';
import { exerciseCell, gridRows, initiallyOpen, sessionCell, shadeOf, weekNumbers } from './grid';
import styles from './Train.module.css';
import { symbol, typedOf, useGymUnit, volumeIn, type WeightUnit } from './units';
import { WorkoutDetails } from './WorkoutDetails';

interface Props {
  grid: BlockGrid;
}

/**
 * The whole block on one screen (FR-TRN-16, FR-WEB-09): weeks across, sessions down with their
 * exercises under them, each cell's volume and change on the week before. The headers and the first
 * column stay put while the table scrolls. A session's cell opens that session in the panel, and an
 * exercise's name opens its history. Volumes show in the gym default, and sets as typed, with their
 * unit when it isn't the default's (FR-TRN-49).
 */
export function BlockGridTable({ grid }: Props) {
  const panel = usePanel();
  const navigate = useNavigate();
  const [open, setOpen] = useState(() => initiallyOpen(grid));
  const [sortWeek, setSortWeek] = useState<number | null>(null);
  const weeks = weekNumbers(grid);
  const unit = useGymUnit();

  const toggle = (id: string) =>
    setOpen((current) => {
      const next = new Set(current);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  const sorted = (exercises: GridExercise[]) =>
    sortWeek == null
      ? exercises
      : [...exercises].sort(
          (a, b) => (exerciseCell(b, sortWeek)?.volume ?? -1) - (exerciseCell(a, sortWeek)?.volume ?? -1),
        );
  const rows = gridRows(
    { ...grid, sessions: grid.sessions?.map((s) => ({ ...s, exercises: sorted(s.exercises ?? []) })) },
    open,
  );

  const openWorkout = (workoutId: string, title: string) =>
    panel.showDetails({
      key: `workout:${workoutId}`,
      label: title,
      content: <WorkoutDetails id={workoutId} />,
    });
  // An exercise opens its page, where every set can be changed (FR-TRN-47, D61).
  const openExercise = (exercise: GridExercise) => {
    if (exercise.exerciseId) void navigate(exercisePath(exercise.exerciseId));
  };

  return (
    <div className={styles.gridScroll}>
      <table className={styles.grid}>
        <caption className="visually-hidden">
          {grid.name}: volume in kilograms by week, with the change on the week before
        </caption>
        <thead>
          <tr>
            <th scope="col" className={styles.gridCorner}>
              Session
            </th>
            {weeks.map((week) => (
              <th key={week} scope="col" aria-sort={sortWeek === week ? 'descending' : undefined}>
                <button
                  type="button"
                  className={styles.headButton}
                  title={sortWeek === week ? 'Back to the block’s order' : `Sort exercises by week ${week}`}
                  onClick={() => setSortWeek(sortWeek === week ? null : week)}
                >
                  Week {week}
                  {sortWeek === week && <ArrowDown aria-hidden />}
                </button>
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => {
            if (row.kind === 'session') {
              const { session } = row;
              const id = session.sessionTemplateId ?? '';
              return (
                <tr key={`s-${id}`} className={styles.sessionRow}>
                  <th scope="row" className={styles.rowHead}>
                    <button
                      type="button"
                      className={styles.rowToggle}
                      aria-expanded={row.open}
                      onClick={() => toggle(id)}
                    >
                      {row.open ? <ChevronDown aria-hidden /> : <ChevronRight aria-hidden />}
                      {session.name}
                    </button>
                  </th>
                  {weeks.map((week) => {
                    const cell = sessionCell(session, week);
                    const live = cell?.status === 'LIVE';
                    const note = live
                      ? `live · ${Math.round((cell?.progress ?? 0) * 100)}%`
                      : cell?.volume == null
                        ? 'not done'
                        : undefined;
                    const content = (
                      <Value
                        unit={unit}
                        volume={cell?.volume}
                        change={live ? null : cell?.percentChange}
                        note={note}
                        strong
                      />
                    );
                    return (
                      <Cell key={week} change={live ? null : cell?.percentChange}>
                        {cell?.workoutId ? (
                          <button
                            type="button"
                            className={styles.cellButton}
                            aria-label={`${session.name}, week ${week}: ${volumeText(cell.volume, unit)}, ${percent(cell.percentChange)}. Open the session`}
                            onClick={() => openWorkout(cell.workoutId!, `${session.name} · week ${week}`)}
                          >
                            {content}
                          </button>
                        ) : (
                          content
                        )}
                      </Cell>
                    );
                  })}
                </tr>
              );
            }
            const { exercise } = row;
            return (
              <tr key={`e-${row.session.sessionTemplateId}-${exercise.exerciseId}`}>
                <th scope="row" className={`${styles.rowHead} ${styles.exerciseHead}`}>
                  <button type="button" className={styles.linkButton} onClick={() => openExercise(exercise)}>
                    {exercise.name}
                  </button>
                </th>
                {weeks.map((week) => {
                  const cell = exerciseCell(exercise, week);
                  const sets = (cell?.sets ?? [])
                    .map((s) => {
                      const typed = typedOf(s);
                      return set(typed.amount, s.reps, typed.unit === unit ? undefined : symbol(typed.unit));
                    })
                    .join(', ');
                  return (
                    <Cell key={week} change={cell?.percentChange}>
                      <Value
                        unit={unit}
                        volume={cell?.volume}
                        change={cell?.percentChange}
                        note={sets || undefined}
                        sets
                      />
                    </Cell>
                  );
                })}
              </tr>
            );
          })}
        </tbody>
        <tfoot>
          <tr>
            <th scope="row" className={styles.rowHead}>
              <span className={styles.totalName}>Week total</span>
              <span className="caption muted">
                {grid.sessionsDone ?? 0} of {grid.sessionsPlanned ?? 0} sessions
              </span>
            </th>
            {weeks.map((week) => {
              const total = grid.weekTotals?.find((t) => t.week === week);
              return (
                <Cell key={week} change={total?.percentChange}>
                  <Value
                    unit={unit}
                    volume={total?.volume}
                    change={total?.percentChange}
                    note={`${total?.sessionsDone ?? 0} of ${total?.sessionsPlanned ?? 0}`}
                    strong
                  />
                </Cell>
              );
            })}
          </tr>
        </tfoot>
      </table>
    </div>
  );
}

function Cell({ change, children }: { change: number | null | undefined; children: ReactNode }) {
  const shade = shadeOf(change);
  const style = shade ? ({ '--shade': `${Math.round(shade.strength * 100)}%` } as CSSProperties) : undefined;
  return (
    <td className={`${styles.cell} ${shade ? styles[shade.tone] : ''}`} style={style}>
      {children}
    </td>
  );
}

function Value({
  unit,
  volume: kg,
  change,
  note,
  strong,
  sets,
}: {
  unit: WeightUnit;
  /** In kg, shown in [unit]. */
  volume: number | null | undefined;
  change: number | null | undefined;
  note?: string;
  strong?: boolean;
  sets?: boolean;
}) {
  const tone = change == null || change === 0 ? '' : change > 0 ? styles.upText : styles.downText;
  return (
    <span className={styles.value}>
      <span className={strong ? styles.strong : undefined}>{volume(volumeIn(kg, unit))}</span>
      {change != null && <span className={`${styles.change} ${tone}`}>{arrowPercent(change)}</span>}
      {note && (change == null || sets) && (
        <span className={styles.note} title={note}>
          {note}
        </span>
      )}
    </span>
  );
}
