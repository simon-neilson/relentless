import { useState, type FormEvent, type ReactNode } from 'react';
import { useNavigate } from 'react-router';
import { EyeOff, Pencil, Plus, RotateCcw, Trash2 } from 'lucide-react';
import { failure } from '../../api/client';
import type { Entry } from '../../api/types';
import { formatTime, isoDate, today } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { SOURCE_LABEL } from '../entries/entryClass';
import { bodyUnit, bodyValue, readingIn, useBodyUnit } from '../settings/bodyUnits';
import type { WeightUnit } from '../train/units';
import { RESTING_BURN, workingFigure } from './catalog';
import { useExplanation, useMeasurementTypes, useTrends } from './data';
import {
  isFoodMetric,
  isSynced,
  measurementKey,
  overrideMetric,
  parseNumber,
  useAddReading,
  useChangeReading,
  useCorrect,
  useDayEntries,
  useDayOverrides,
  useDeleteEntry,
  useEffective,
  useLeaveOut,
  useRemoveCorrection,
  useUndo,
  type OverrideMetric,
  type OverrideView,
  type ReadingInput,
} from './edits';
import { ExplanationView } from './ExplanationView';
import { pointsOf } from './series';
import { TrendWorking } from './TrendWorking';
import styles from './Trends.module.css';

const longFormat = new Intl.DateTimeFormat('en-AU', {
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
});

export interface DayMetric {
  metric: string;
  label: string;
}

/**
 * A pinned day in the panel: each metric's figure that day, where its data can be added, changed or
 * deleted, and Show the working where it has one. It loads its own figures, so it stays right after
 * a change.
 */
export function DayWorking({
  iso,
  date,
  metrics,
  focus,
}: {
  iso: string;
  date: Date;
  metrics: DayMetric[];
  focus?: string;
}) {
  const ordered = focus
    ? [...metrics.filter((m) => m.metric === focus), ...metrics.filter((m) => m.metric !== focus)]
    : metrics;
  const trends = useTrends(
    ordered.map((m) => m.metric),
    `range:${iso}..${iso}`,
  );
  return (
    <div className={styles.working}>
      <p className="label">{longFormat.format(date)}</p>
      {ordered.map((m, index) => {
        const trend = trends[index]?.data;
        const point = pointsOf(trend).find((p) => p.iso === iso);
        const unit = trend?.unit ?? null;
        const key = measurementKey(m.metric);
        const device = overrideMetric(m.metric);
        const resting = m.metric === RESTING_BURN;
        return (
          <GlassCard key={m.metric} className={styles.workingCard}>
            <p className="muted">{key ? `${m.label} reading` : m.label}</p>
            {trends[index]?.isPending ? (
              <p className="muted">Loading…</p>
            ) : point?.value != null ? (
              <p className={styles.workingFigure}>
                {figureText(m.metric, point.value, unit)}
                {resting && ' a day'}
              </p>
            ) : (
              // Today isn't "that day", and what it's missing may still come.
              <p>
                No {key ? 'reading' : resting ? 'figure' : 'data'}{' '}
                {iso === isoDate(today()) ? 'yet' : 'that day'}
              </p>
            )}
            {key && point?.trend != null && (
              <p className="muted">
                Trend {figureText(m.metric, point.trend, unit)}, worked out from your readings
              </p>
            )}
            {key ? (
              <Readings iso={iso} typeKey={key} label={m.label} dayValue={point?.value ?? null} />
            ) : device ? (
              <DeviceFigure iso={iso} metric={device} label={m.label} />
            ) : isFoodMetric(m.metric) ? (
              <FoodEntries iso={iso} />
            ) : null}
            {key ? (
              <details className={styles.explanation}>
                <summary>How the trend is worked out</summary>
                <TrendWorking metric={m.metric} figure={workingFigure(m.metric)!} date={iso} unit={unit} />
              </details>
            ) : (
              <Working
                figure={workingFigure(m.metric)}
                date={iso}
                caption={
                  device || isFoodMetric(m.metric) || resting ? null : (
                    <p className="muted caption">
                      Worked out from your other data, so it changes when they do. It can’t be changed here.
                    </p>
                  )
                }
              />
            )}
          </GlassCard>
        );
      })}
    </div>
  );
}

/**
 * A figure's working, under the line that says where the figure comes from. How sure the figure is,
 * where its working says, goes above that line, next to the figure.
 */
function Working({ figure, date, caption }: { figure: string | null; date: string; caption: ReactNode }) {
  const explanation = useExplanation(figure, date);
  if (!figure) return caption;
  if (explanation.isPending) {
    return (
      <>
        {caption}
        <p className="muted">Working it out…</p>
      </>
    );
  }
  if (explanation.isError) {
    return (
      <>
        {caption}
        <p className="muted">The working couldn’t be loaded.</p>
      </>
    );
  }
  return <ExplanationView explanation={explanation.data} caption={caption} />;
}

/** The last change made here, with Undo, as the phone's toast (FR-HIST-02). */
function useLastChange() {
  const [last, setLast] = useState<{ text: string; changesetId: string } | null>(null);
  const [undone, setUndone] = useState(false);
  const undo = useUndo();
  const done = (text: string) => (changesetId: string) => {
    setUndone(false);
    setLast({ text, changesetId });
  };
  const view = last && (
    <p className={styles.changeLine} aria-live="polite">
      <span className="muted">{undone ? 'Undone.' : last.text}</span>
      {!undone && (
        <Button
          icon={<RotateCcw aria-hidden />}
          disabled={undo.isPending}
          onClick={() => undo.mutate(last.changesetId, { onSuccess: () => setUndone(true) })}
        >
          Undo
        </Button>
      )}
      {undo.isError && <span className="muted">That couldn’t be undone. Try from History.</span>}
    </p>
  );
  return { done, view };
}

/** A measurement's readings on a day: change, delete or leave out each, and add one. */
function Readings({
  iso,
  typeKey,
  label,
  dayValue,
}: {
  iso: string;
  typeKey: string;
  label: string;
  dayValue: number | null;
}) {
  const entries = useDayEntries(iso);
  const overrides = useDayOverrides(iso, true);
  const types = useMeasurementTypes();
  const type = types.data?.types?.find((t) => t.key === typeKey);
  const pair = type?.valueKind === 'PAIR';
  // A weight is typed in the body-weight unit (FR-MEAS-02).
  const body = useBodyUnit();
  const unit = bodyUnit(type?.unit ?? null, body);
  const add = useAddReading(iso, typeKey);
  const [adding, setAdding] = useState(false);
  const change = useLastChange();

  const readings = (entries.data ?? []).filter(
    (e) => e.kind === 'MEASUREMENT' && e.measurement?.typeKey === typeKey,
  );
  // The reading the day's figure came from: the first that matches it (SPEC §5.2).
  // The day's figure is in the body-weight unit, so the reading is compared in it too.
  const counted = readings.find(
    (r) =>
      !r.excluded &&
      r.measurement?.value != null &&
      dayValue != null &&
      Math.abs(bodyValue(r.measurement.value, r.measurement.unit, body) - dayValue) < 1e-6,
  )?.id;

  return (
    <div className={styles.readings}>
      {entries.isPending && <p className="muted">Loading the readings…</p>}
      {entries.isError && <p className="muted">The readings couldn’t be loaded.</p>}
      {readings.length > 0 && (
        <ul className={styles.readingList} aria-label={`${label} readings`}>
          {readings.map((entry) => (
            <Reading
              key={entry.id}
              entry={entry}
              iso={iso}
              pair={pair}
              counted={entry.id === counted && readings.length > 1}
              exclusion={overrides.data?.find((o) => o.targetEntryId === entry.id && o.mode === 'EXCLUDE')}
              body={body}
              onChange={change.done}
            />
          ))}
        </ul>
      )}
      {adding ? (
        <ReadingForm
          title={`Add a ${label.toLowerCase()} reading`}
          pair={pair}
          unit={unit}
          pending={add.isPending}
          failed={add.error}
          onCancel={() => setAdding(false)}
          onSubmit={(input) =>
            add.mutate(unit === type?.unit ? input : { ...input, unit }, {
              onSuccess: (id) => {
                setAdding(false);
                change.done('Reading added.')(id);
              },
            })
          }
        />
      ) : (
        <Button icon={<Plus aria-hidden />} onClick={() => setAdding(true)} disabled={!type}>
          Add a reading
        </Button>
      )}
      {change.view}
    </div>
  );
}

function Reading({
  entry,
  iso,
  pair,
  counted,
  exclusion,
  body,
  onChange,
}: {
  entry: Entry;
  iso: string;
  pair: boolean;
  counted: boolean;
  exclusion: OverrideView | undefined;
  body: WeightUnit;
  onChange: (text: string) => (changesetId: string) => void;
}) {
  const [mode, setMode] = useState<'view' | 'edit' | 'leaveOut'>('view');
  const update = useChangeReading();
  const remove = useDeleteEntry();
  const leaveOut = useLeaveOut(iso);
  const bringBack = useRemoveCorrection();
  const m = entry.measurement!;
  const synced = isSynced(entry);
  // A weight as typed, or in the body-weight unit (FR-MEAS-02).
  const reading = readingIn(m, body);
  const value = pair
    ? `${m.value ?? '–'}/${m.value2 ?? '–'} ${m.unit}`
    : `${reading.value ?? '–'} ${reading.unit ?? ''}`.trim();
  const about = [formatTime(entry.time), SOURCE_LABEL[entry.source ?? ''] ?? null]
    .filter(Boolean)
    .join(' · ');

  if (mode === 'edit') {
    return (
      <li>
        <ReadingForm
          title="Change this reading"
          pair={pair}
          unit={reading.unit}
          initial={{
            value: (pair ? m.value : reading.value) ?? 0,
            value2: m.value2,
            time: entry.time?.slice(0, 5) ?? null,
            note: m.note,
          }}
          pending={update.isPending}
          failed={update.error}
          onCancel={() => setMode('view')}
          onSubmit={(input) =>
            update.mutate(
              { entry, input: reading.unit === m.unit ? input : { ...input, unit: reading.unit } },
              {
                onSuccess: (id) => {
                  setMode('view');
                  onChange('Reading changed.')(id);
                },
              },
            )
          }
        />
      </li>
    );
  }
  if (mode === 'leaveOut') {
    return (
      <li>
        <ReasonForm
          title="Leave this reading out of your figures"
          action="Leave out"
          pending={leaveOut.isPending}
          failed={leaveOut.isError}
          onCancel={() => setMode('view')}
          onSubmit={(reason) =>
            leaveOut.mutate(
              { entryId: entry.id!, reason },
              {
                onSuccess: (id) => {
                  setMode('view');
                  onChange('Reading left out.')(id);
                },
              },
            )
          }
        />
      </li>
    );
  }
  return (
    <li className={styles.readingRow}>
      <div className={styles.grow}>
        <p className={entry.excluded ? styles.excluded : undefined}>
          <strong>{value}</strong>
          {counted && <span className={styles.countsBadge}>Counts for the day</span>}
        </p>
        <p className="muted caption">
          {about}
          {entry.excluded && ' · left out of your figures'}
        </p>
        {m.note && <p className="muted caption">{m.note}</p>}
      </div>
      {synced ? (
        entry.excluded && exclusion ? (
          <Button
            icon={<RotateCcw aria-hidden />}
            disabled={bringBack.isPending}
            onClick={() => bringBack.mutate(exclusion, { onSuccess: onChange('Reading brought back.') })}
          >
            Bring back
          </Button>
        ) : (
          <Button
            icon={<EyeOff aria-hidden />}
            onClick={() => setMode('leaveOut')}
            title="From your phone or watch, so it can be left out but not changed"
          >
            Leave out
          </Button>
        )
      ) : (
        <>
          <Button
            icon={<Pencil aria-hidden />}
            onClick={() => setMode('edit')}
            aria-label={`Change ${value}`}
          >
            Change
          </Button>
          <Button
            icon={<Trash2 aria-hidden />}
            disabled={remove.isPending}
            onClick={() => remove.mutate(entry, { onSuccess: onChange('Reading deleted.') })}
            aria-label={`Delete ${value}`}
          >
            Delete
          </Button>
        </>
      )}
      {(remove.isError || bringBack.isError) && <span className="muted">That didn’t work. Try again.</span>}
    </li>
  );
}

/** A reading's value (two for a pair, such as blood pressure), time and note. */
function ReadingForm({
  title,
  pair,
  unit,
  initial,
  pending,
  failed,
  onSubmit,
  onCancel,
}: {
  title: string;
  pair: boolean;
  unit: string | null;
  initial?: ReadingInput;
  pending: boolean;
  failed: Error | null;
  onSubmit: (input: ReadingInput) => void;
  onCancel: () => void;
}) {
  const [value, setValue] = useState(initial ? String(initial.value) : '');
  const [value2, setValue2] = useState(initial?.value2 != null ? String(initial.value2) : '');
  const [time, setTime] = useState(initial?.time ?? '');
  const [note, setNote] = useState(initial?.note ?? '');
  const [tried, setTried] = useState(false);
  const first = parseNumber(value);
  const second = pair ? parseNumber(value2) : null;
  const valid = first != null && (!pair || second != null);

  function submit(event: FormEvent) {
    event.preventDefault();
    setTried(true);
    if (!valid) return;
    onSubmit({ value: first, value2: second, time: time || null, note: note.trim() || null });
  }

  return (
    <form className={styles.readingForm} onSubmit={submit} aria-label={title}>
      <p className="label">{title}</p>
      <div className={styles.formRow}>
        <label className={styles.field}>
          <span className="muted caption">{pair ? 'First value' : 'Value'}</span>
          <span className={styles.withUnit}>
            <input
              className={styles.input}
              inputMode="decimal"
              value={value}
              autoFocus
              aria-invalid={tried && first == null}
              onChange={(event) => setValue(event.target.value)}
            />
            {unit && !pair && <span className="muted">{unit}</span>}
          </span>
        </label>
        {pair && (
          <label className={styles.field}>
            <span className="muted caption">Second value</span>
            <span className={styles.withUnit}>
              <input
                className={styles.input}
                inputMode="decimal"
                value={value2}
                aria-invalid={tried && second == null}
                onChange={(event) => setValue2(event.target.value)}
              />
              {unit && <span className="muted">{unit}</span>}
            </span>
          </label>
        )}
        <label className={styles.field}>
          <span className="muted caption">Time (optional)</span>
          <input
            className={styles.input}
            type="time"
            value={time}
            onChange={(event) => setTime(event.target.value)}
          />
        </label>
      </div>
      <label className={styles.field}>
        <span className="muted caption">Note (optional)</span>
        <input className={styles.input} value={note} onChange={(event) => setNote(event.target.value)} />
      </label>
      {tried && !valid && <p className={styles.formError}>Enter a number.</p>}
      {failed && <p className={styles.formError}>{failure(failed, 'That didn’t save. Try again.')}</p>}
      <div className={styles.formButtons}>
        <Button onClick={onCancel}>Cancel</Button>
        <Button type="submit" variant="primary" disabled={pending}>
          {pending ? 'Saving…' : 'Save'}
        </Button>
      </div>
    </form>
  );
}

function ReasonForm({
  title,
  action,
  value: withValue,
  unit,
  pending,
  failed,
  onSubmit,
  onCancel,
}: {
  title: string;
  action: string;
  value?: boolean;
  unit?: string;
  pending: boolean;
  failed: boolean;
  onSubmit: (reason: string, value: number | null) => void;
  onCancel: () => void;
}) {
  const [reason, setReason] = useState('');
  const [value, setValue] = useState('');
  const [tried, setTried] = useState(false);
  const number = parseNumber(value);
  const valid = reason.trim().length > 0 && (!withValue || (number != null && number >= 0));
  return (
    <form
      className={styles.readingForm}
      aria-label={title}
      onSubmit={(event) => {
        event.preventDefault();
        setTried(true);
        if (valid) onSubmit(reason.trim(), number);
      }}
    >
      <p className="label">{title}</p>
      {withValue && (
        <label className={styles.field}>
          <span className="muted caption">What it should be</span>
          <span className={styles.withUnit}>
            <input
              className={styles.input}
              inputMode="numeric"
              value={value}
              autoFocus
              aria-invalid={tried && number == null}
              onChange={(event) => setValue(event.target.value)}
            />
            {unit && <span className="muted">{unit}</span>}
          </span>
        </label>
      )}
      <label className={styles.field}>
        <span className="muted caption">Why</span>
        <input
          className={styles.input}
          value={reason}
          maxLength={300}
          autoFocus={!withValue}
          aria-invalid={tried && reason.trim().length === 0}
          placeholder={withValue ? 'The watch was in a bag' : 'Taken straight after a workout'}
          onChange={(event) => setReason(event.target.value)}
        />
      </label>
      {tried && !valid && (
        <p className={styles.formError}>{withValue ? 'Enter the figure and a reason.' : 'Give a reason.'}</p>
      )}
      {failed && <p className={styles.formError}>That didn’t save. Try again.</p>}
      <div className={styles.formButtons}>
        <Button onClick={onCancel}>Cancel</Button>
        <Button type="submit" variant="primary" disabled={pending}>
          {pending ? 'Saving…' : action}
        </Button>
      </div>
    </form>
  );
}

/** Steps or active burn from devices: correct the day with a reason, or remove a correction. */
function DeviceFigure({ iso, metric, label }: { iso: string; metric: OverrideMetric; label: string }) {
  const effective = useEffective(iso, true);
  const overrides = useDayOverrides(iso, true);
  const correct = useCorrect(iso, metric);
  const remove = useRemoveCorrection();
  const [editing, setEditing] = useState(false);
  const change = useLastChange();
  const day = effective.data?.[metric === 'STEPS' ? 'steps' : 'activeKcal'];
  const current = overrides.data?.find((o) => o.metric === metric && o.mode !== 'EXCLUDE');
  const unit = metric === 'STEPS' ? 'steps' : 'kcal';
  const number = (value: number | null | undefined) => figureText(`activity.${unit}`, value, unit);

  return (
    <div className={styles.readings}>
      {day?.device != null && (
        <p className="muted caption">
          {day.overridden ? 'Your devices said ' : 'From your devices: '}
          {number(day.device)}
          {day.logged != null && day.logged > 0 && `, with ${number(day.logged)} logged`}
        </p>
      )}
      {current ? (
        <div className={styles.readingRow}>
          <p className={styles.grow}>
            {current.mode === 'ADD' ? 'Topped up by ' : 'Corrected to '}
            <strong>{number(current.value)}</strong>
            <span className="muted caption"> · {current.reason}</span>
          </p>
          <Button
            icon={<RotateCcw aria-hidden />}
            disabled={remove.isPending}
            onClick={() => remove.mutate(current, { onSuccess: change.done('Correction removed.') })}
          >
            Remove correction
          </Button>
        </div>
      ) : editing ? (
        <ReasonForm
          title={`Correct the day’s ${label.toLowerCase()}`}
          action="Correct"
          value
          unit={unit}
          pending={correct.isPending}
          failed={correct.isError}
          onCancel={() => setEditing(false)}
          onSubmit={(reason, value) =>
            correct.mutate(
              { value: value!, reason },
              {
                onSuccess: (id) => {
                  setEditing(false);
                  change.done('Corrected.')(id);
                },
              },
            )
          }
        />
      ) : (
        <Button icon={<Pencil aria-hidden />} onClick={() => setEditing(true)}>
          Correct this day
        </Button>
      )}
      {remove.isError && <p className={styles.formError}>That didn’t work. Try again.</p>}
      {change.view}
    </div>
  );
}

/** The day's food and drink: delete an entry, or log more with the coach. */
function FoodEntries({ iso }: { iso: string }) {
  const entries = useDayEntries(iso);
  const remove = useDeleteEntry();
  const navigate = useNavigate();
  const change = useLastChange();
  const food = (entries.data ?? []).filter((e) => e.kind === 'FOOD');
  return (
    <div className={styles.readings}>
      {entries.isPending && <p className="muted">Loading the day’s food…</p>}
      {food.length > 0 && (
        <ul className={styles.readingList} aria-label="Food and drink that day">
          {food.map((entry) => (
            <li key={entry.id} className={styles.readingRow}>
              <div className={styles.grow}>
                <p>{entry.description}</p>
                <p className="muted caption">
                  {[
                    entry.food?.kcal != null ? `${Math.round(entry.food.kcal)} kcal` : null,
                    formatTime(entry.time),
                  ]
                    .filter(Boolean)
                    .join(' · ')}
                </p>
              </div>
              <Button
                icon={<Trash2 aria-hidden />}
                disabled={remove.isPending}
                aria-label={`Delete ${entry.description}`}
                onClick={() => remove.mutate(entry, { onSuccess: change.done('Entry deleted.') })}
              >
                Delete
              </Button>
            </li>
          ))}
        </ul>
      )}
      {remove.isError && (
        <p className={styles.formError}>{failure(remove.error, 'That didn’t work. Try again.')}</p>
      )}
      {/* The Log page for that day, so what's logged goes to it (FR-NLI-04). */}
      <Button icon={<Plus aria-hidden />} onClick={() => void navigate(`/log?day=${iso}`)}>
        Log food with the coach
      </Button>
      {change.view}
    </div>
  );
}
