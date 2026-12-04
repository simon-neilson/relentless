import { useState } from 'react';
import type { MuscleReport, SessionReport } from '../../api/types';
import { Link } from 'react-router';
import { GlassCard } from '../../ui/GlassCard';
import { Segmented } from '../../ui/Segmented';
import { TableActions } from '../../ui/TableActions';
import { BodyMap } from './BodyMap';
import { useMuscleReport, useSessionReport, type MuscleBy } from './data';
import { exercisePath } from './exercisePath';
import { useSetEditor } from './SetEditor';
import editorStyles from './SetEditor.module.css';
import { arrowPercent, longDay, oneDecimal, percent, shortDay, typedSet, volume, volumeText } from './format';
import { symbol, useGymUnit, volumeIn, type WeightUnit } from './units';
import styles from './Train.module.css';

/**
 * The reports (FR-TRN-17 to FR-TRN-19): sessions across the block, and muscles with the body map.
 * Volumes show in the gym default; a stall's sets as typed, with their unit (FR-TRN-49).
 */
export function Reports({ blockId }: { blockId: string | null }) {
  return (
    <div className={styles.stack}>
      <SessionsReport blockId={blockId} />
      <MusclesReport />
    </div>
  );
}

function SessionsReport({ blockId }: { blockId: string | null }) {
  const report = useSessionReport(blockId);
  const editor = useSetEditor();
  const unit = useGymUnit();
  if (report.isPending) return <GlassCard aria-busy="true">Loading the sessions report…</GlassCard>;
  if (report.isError) return <GlassCard>The sessions report couldn’t load.</GlassCard>;
  const data = report.data;
  const weeks = Array.from(
    new Set((data.sessions ?? []).flatMap((s) => (s.weeks ?? []).map((w) => w.week ?? 0))),
  ).sort((a, b) => a - b);

  return (
    <GlassCard className={styles.card} aria-labelledby="sessions-report">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="sessions-report">Sessions across {data.blockName}</h2>
          <p className="muted">{blockLine(data, unit)}</p>
        </div>
        <TableActions
          text={(separator) => sessionsText(data, weeks, separator, unit)}
          fileName="relentless-sessions"
        />
      </header>
      <div className={styles.tableScroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col">Session</th>
              {weeks.map((week) => (
                <th key={week} scope="col" className={styles.num}>
                  Week {week}, {symbol(unit)}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {(data.sessions ?? []).map((session) => (
              <tr key={session.name}>
                <th scope="row">{session.name}</th>
                {weeks.map((week) => {
                  const cell = session.weeks?.find((w) => w.week === week);
                  const change = cell?.percentChange;
                  return (
                    <td key={week} className={styles.num}>
                      {volume(volumeIn(cell?.volume, unit))}
                      {change != null && (
                        <span
                          className={`${styles.inlineChange} ${change >= 0 ? styles.upText : styles.downText}`}
                        >
                          {arrowPercent(change)}
                        </span>
                      )}
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <section aria-labelledby="stalls">
        <h3 id="stalls" className="label">
          Stalled · no gain in {data.stallWeeks} weeks
        </h3>
        {(data.stalls ?? []).length === 0 ? (
          <p className="muted">
            Nothing has stalled. Every exercise has gained in the last {data.stallWeeks} weeks.
          </p>
        ) : (
          <ul className={styles.stalls}>
            {(data.stalls ?? []).map((stall) => (
              <li key={stall.exerciseId}>
                <Link to={exercisePath(stall.exerciseId!)} className={styles.linkButton}>
                  {stall.name}
                </Link>
                <span className="muted">
                  {stall.weeks} weeks
                  {(['best', 'latest'] as const).map((which) => {
                    const done = stall[which];
                    if (!done) return null;
                    return (
                      <span key={which}>
                        {` · ${which} `}
                        {done.setId && done.workoutId ? (
                          <button
                            type="button"
                            className={editorStyles.setButton}
                            aria-label={`${which === 'best' ? 'Best' : 'Latest'} set of ${stall.name}, ${typedSet(done)}. Edit`}
                            onClick={() =>
                              editor.edit(
                                {
                                  id: done.setId!,
                                  workoutId: done.workoutId!,
                                  loadEntered: done.loadEntered,
                                  enteredAmount: done.enteredAmount,
                                  enteredUnit: done.enteredUnit,
                                  reps: done.reps,
                                },
                                { exerciseName: stall.name ?? 'Exercise', where: longDay(done.occurredOn) },
                              )
                            }
                          >
                            {typedSet(done)}
                          </button>
                        ) : (
                          typedSet(done)
                        )}
                      </span>
                    );
                  })}
                </span>
                {stall.target && <span className={styles.target}>Aim for {typedSet(stall.target)}</span>}
              </li>
            ))}
          </ul>
        )}
      </section>
      {editor.ui}
    </GlassCard>
  );
}

function blockLine(data: SessionReport, unit: WeightUnit): string {
  const done = `${data.sessionsDone ?? 0} of ${data.sessionsPlanned ?? 0} sessions done`;
  if (data.previousBlockVolume == null) return `${volumeText(data.blockVolume, unit)} so far · ${done}`;
  return `${volumeText(data.blockVolume, unit)} against ${volumeText(data.previousBlockVolume, unit)} in ${
    data.previousBlockName ?? 'the last block'
  } (${percent(data.blockPercentChange)}) · ${done}`;
}

function sessionsText(data: SessionReport, weeks: number[], separator: '\t' | ',', unit: WeightUnit): string {
  const lines = [['Session', ...weeks.map((w) => `Week ${w} (${symbol(unit)})`)].join(separator)];
  for (const session of data.sessions ?? []) {
    const cells = weeks.map((week) => {
      const value = session.weeks?.find((w) => w.week === week)?.volume;
      return value == null ? '' : String(Math.round(volumeIn(value, unit)!));
    });
    lines.push([quote(session.name ?? '', separator), ...cells].join(separator));
  }
  return lines.join('\n');
}

const RANGES = [
  { value: '4', label: '4 weeks' },
  { value: '8', label: '8 weeks' },
  { value: '12', label: '12 weeks' },
] as const;

function MusclesReport() {
  const [by, setBy] = useState<MuscleBy>('muscle');
  const [weeks, setWeeks] = useState<'4' | '8' | '12'>('4');
  const [hovered, setHovered] = useState<string | null>(null);
  const report = useMuscleReport(by, Number(weeks));
  const unit = useGymUnit();
  const data = report.data;
  const intensity = new Map(
    (data?.bodyMap ?? []).map((shade) => [shade.muscleKey ?? '', shade.intensity ?? 0]),
  );
  const rows = [...(data?.rows ?? [])].sort(
    (a, b) => (b.averageWeeklySets ?? 0) - (a.averageWeeklySets ?? 0),
  );

  return (
    <GlassCard className={styles.card} aria-labelledby="muscles-report">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="muscles-report">Muscles</h2>
          <p className="muted">
            Working sets a week, with secondary muscles counted at {oneDecimal(data?.secondaryWeight)} of a
            set
          </p>
        </div>
        <Segmented
          label="Rows"
          size="small"
          segments={[
            { value: 'muscle', label: 'Muscles' },
            { value: 'group', label: 'Groups' },
          ]}
          value={by}
          onChange={setBy}
        />
        <Segmented label="Weeks" size="small" segments={[...RANGES]} value={weeks} onChange={setWeeks} />
        {data && (
          <TableActions
            text={(separator) => musclesText(data, separator, unit)}
            fileName="relentless-muscles"
          />
        )}
      </header>
      {report.isError ? (
        <p className="muted">The muscles report couldn’t load.</p>
      ) : (
        <div className={styles.muscles}>
          <BodyMap
            intensity={intensity}
            highlight={by === 'muscle' ? hovered : null}
            label={`Body map of the last ${weeks} weeks: ${rows
              .slice(0, 3)
              .map((r) => r.name)
              .join(', ')} worked most`}
          />
          <div className={styles.tableScroll}>
            <table className={styles.table}>
              <thead>
                <tr>
                  <th scope="col">{by === 'muscle' ? 'Muscle' : 'Group'}</th>
                  <th scope="col" className={styles.num}>
                    Sets a week
                  </th>
                  <th scope="col" className={styles.num}>
                    Volume a week, {symbol(unit)}
                  </th>
                  {(data?.weeks ?? []).map((week) => (
                    <th key={week} scope="col" className={styles.num} title={`Week of ${shortDay(week)}`}>
                      {shortDay(week)}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr
                    key={row.key}
                    onPointerEnter={() => setHovered(row.key ?? null)}
                    onPointerLeave={() => setHovered(null)}
                  >
                    <th scope="row">{row.name}</th>
                    <td className={styles.num}>{oneDecimal(row.averageWeeklySets)}</td>
                    <td className={styles.num}>{volume(volumeIn(row.averageWeeklyVolume, unit))}</td>
                    {(row.sets ?? []).map((sets, index) => (
                      <td key={index} className={styles.num}>
                        {oneDecimal(sets)}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
            {rows.length === 0 && !report.isPending && (
              <p className="muted">No sets logged in the last {weeks} weeks.</p>
            )}
          </div>
        </div>
      )}
    </GlassCard>
  );
}

function musclesText(data: MuscleReport, separator: '\t' | ',', unit: WeightUnit): string {
  const lines = [
    ['Name', 'Sets a week', `Volume a week (${symbol(unit)})`, ...(data.weeks ?? [])].join(separator),
  ];
  for (const row of data.rows ?? []) {
    lines.push(
      [
        quote(row.name ?? '', separator),
        oneDecimal(row.averageWeeklySets),
        String(Math.round(volumeIn(row.averageWeeklyVolume ?? 0, unit)!)),
        ...(row.sets ?? []).map((s) => oneDecimal(s)),
      ].join(separator),
    );
  }
  return lines.join('\n');
}

function quote(text: string, separator: '\t' | ','): string {
  return separator === ',' && /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
}
