import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router';
import { Info, Minus, Plus } from 'lucide-react';
import { api, ApiError, data } from '../../api/client';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { IconButton } from '../../ui/IconButton';
import { Page } from '../../ui/Page';
import { StatusChip } from '../../ui/StatusChip';
import { useLeaveGuard } from '../../ui/useLeaveGuard';
import { typeKey, typeLabel } from '../library/data';
import { problemText } from '../photos/data';
import {
  costText,
  IMPORT_STATUS,
  importKey,
  importKeys,
  modeFor,
  modesFor,
  progressText,
  PROVENANCE_CHOICES,
  useImport,
  useMeasurementTypes,
  useRequestProgress,
  type ImportMapping,
  type ImportMode,
  type ImportView,
} from './data';
import styles from './Imports.module.css';

const MAPPING_SOURCE: Record<string, string> = {
  DETECTED: 'Recognised as your old Diet sheet.',
  AI: 'Proposed by Claude. Check it against the first rows before you run it.',
  USER: 'Mapped by you.',
};

/**
 * One import (FR-BACK-06): which column is which, beside the file's first rows; how its days come
 * in, daily totals at no cost or itemised by Claude at the cost shown first; the run; then its draft.
 */
export default function ImportPage() {
  const { importId = '' } = useParams();
  const job = useImport(importId);
  const client = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [token, setToken] = useState<string | null>(null);
  const progress = useRequestProgress(token);

  const put = (next: ImportView) => {
    client.setQueryData(importKey(importId), next);
    void client.invalidateQueries({ queryKey: importKeys.imports, exact: true });
    void client.invalidateQueries({ queryKey: importKeys.drafts, exact: true });
  };

  const propose = useMutation({
    mutationFn: async () =>
      data(await api.POST('/api/v1/imports/{id}/propose-mapping', { params: { path: { id: importId } } })),
    onSuccess: put,
  });
  const map = useMutation({
    mutationFn: async (body: { mapping: ImportMapping; mode: ImportMode }) =>
      data(await api.POST('/api/v1/imports/{id}/mapping', { params: { path: { id: importId } }, body })),
    onSuccess: (next) => {
      put(next);
      setEditing(false);
    },
  });
  const run = useMutation({
    mutationFn: async (follow: boolean) => {
      const token = follow ? crypto.randomUUID() : null;
      setToken(token);
      try {
        return data(
          await api.POST('/api/v1/imports/{id}/run', {
            params: { path: { id: importId }, query: token ? { progress: token } : {} },
          }),
        );
      } finally {
        setToken(null);
      }
    },
    onSuccess: put,
  });
  const gym = useMutation({
    mutationFn: async (sheet: string) =>
      data(
        await api.POST('/api/v1/imports/{id}/gym-grid', {
          params: { path: { id: importId } },
          body: { sheet },
        }),
      ),
  });

  const view = job.data;
  if (job.isError) {
    return (
      <Page title="Import">
        <GlassCard>
          {job.error instanceof ApiError && job.error.status === 404
            ? 'That import couldn’t be found.'
            : 'The import couldn’t load.'}{' '}
          <Link to="/you/imports">Back to Imports</Link>
        </GlassCard>
      </Page>
    );
  }
  if (!view) {
    return (
      <Page title="Import">
        <p className="muted">Loading…</p>
      </Page>
    );
  }

  const status = view.status;
  const canMap = status === 'NEEDS_MAPPING' || status === 'MAPPED' || status === 'FAILED';
  const busy = propose.isPending || map.isPending || run.isPending;
  const mapping = view.mapping;
  const error = propose.error ?? map.error ?? run.error;
  const cost = costText(view.estimate);

  return (
    <Page
      title={view.fileName ?? 'Import'}
      context={
        <span className="muted">
          {view.kind} · {view.rows} {view.rows === 1 ? 'row' : 'rows'}
        </span>
      }
    >
      <div className={styles.importLayout}>
        <div className={styles.importSide}>
          <GlassCard className={styles.listCard} aria-label="Where it’s up to">
            <div className={styles.statusLine}>
              <StatusChip tone={status === 'FAILED' ? 'warn' : status === 'READY' ? 'good' : 'muted'}>
                {IMPORT_STATUS[status ?? ''] ?? ''}
              </StatusChip>
            </div>
            {(view.notes ?? []).map((note) => (
              <p key={note} className={`caption muted ${styles.note}`}>
                <Info aria-hidden /> {note}
              </p>
            ))}
            {status === 'FAILED' && view.error && (
              <p className={styles.error} role="alert">
                {view.error}
              </p>
            )}
            {(status === 'QUEUED' || status === 'RUNNING') && (
              <div role="status" className={styles.progress}>
                <progress
                  max={view.progress?.daysTotal || undefined}
                  value={view.progress?.daysTotal ? (view.progress.daysDone ?? 0) : undefined}
                  aria-label="Itemising"
                />
                <span className="muted">
                  {view.progress?.daysTotal
                    ? `${view.progress.daysDone ?? 0} of ${view.progress.daysTotal} days`
                    : 'Starting…'}
                </span>
                <p className="caption muted">
                  You can leave this page. The import carries on, and its draft waits under Drafts to review.
                </p>
              </div>
            )}
            {status === 'READY' &&
              (view.draftId ? (
                <>
                  <p className="muted">The draft is ready. Check each day before it’s saved.</p>
                  <Link className={styles.primaryLink} to={`/you/imports/drafts/${view.draftId}`}>
                    Review the draft
                  </Link>
                </>
              ) : (
                <p className="muted">
                  Nothing new to import: every day in this file is already saved or waiting in a draft.
                </p>
              ))}
          </GlassCard>

          {(view.sheets ?? [])
            .filter((sheet) => sheet.gymGrid && (sheet.sessions ?? []).length > 0)
            .map((sheet) => {
              const count = new Set((sheet.sessions ?? []).flatMap((s) => s.exercises ?? [])).size;
              return (
                <GlassCard
                  key={sheet.name}
                  className={styles.listCard}
                  aria-label={`Gym grid: ${sheet.name}`}
                >
                  <span className="label">Gym grid: {sheet.name}</span>
                  <p className="caption muted">
                    It isn’t logged as days, but its exercises can start Train’s exercise library.
                  </p>
                  {gym.isSuccess && gym.variables === sheet.name ? (
                    <p className="muted" role="status">
                      {gym.data.created?.length
                        ? `Added ${gym.data.created.length} to Train’s library. ${
                            gym.data.proposedByCoach
                              ? 'The coach proposed muscles, equipment and weight steps for them: check them in Train.'
                              : 'Add their muscles and equipment in Train.'
                          }`
                        : 'Nothing new: every exercise was already in Train’s library.'}
                    </p>
                  ) : (
                    <div>
                      <Button disabled={gym.isPending} onClick={() => gym.mutate(sheet.name!)}>
                        {count === 1 ? 'Add its exercise to Train' : `Add its ${count} exercises to Train`}
                      </Button>
                    </div>
                  )}
                  {gym.isError && gym.variables === sheet.name && (
                    <p className={styles.error} role="alert">
                      {problemText(gym.error, 'They couldn’t be added.')}
                    </p>
                  )}
                </GlassCard>
              );
            })}

          {canMap && (
            <GlassCard className={styles.listCard} aria-labelledby="mapping-title">
              <h2 id="mapping-title" className={styles.cardTitle}>
                Which column is which
              </h2>
              {editing ? (
                <MappingForm
                  job={view}
                  pending={map.isPending}
                  onSave={(next) => map.mutate({ mapping: next, mode: modeFor(view.mode, next) })}
                  onCancel={() => setEditing(false)}
                />
              ) : mapping ? (
                <>
                  <p className="caption muted">{MAPPING_SOURCE[view.mappingSource ?? ''] ?? ''}</p>
                  <MappingSummary mapping={mapping} />
                  <div>
                    <Button variant="ghost" disabled={busy} onClick={() => setEditing(true)}>
                      Change the mapping
                    </Button>
                  </div>
                </>
              ) : (
                <>
                  <p className="muted">
                    Claude can propose it from the headers and a few rows, or you can map it yourself.
                  </p>
                  <div className={styles.buttons}>
                    <Button variant="primary" disabled={busy} onClick={() => propose.mutate()}>
                      {propose.isPending ? 'Asking Claude…' : 'Ask Claude to map it'}
                    </Button>
                    <Button variant="ghost" disabled={busy} onClick={() => setEditing(true)}>
                      Map it myself
                    </Button>
                  </div>
                </>
              )}
            </GlassCard>
          )}

          {canMap && mapping && !editing && (
            <GlassCard className={styles.listCard} aria-labelledby="mode-title">
              <h2 id="mode-title" className={styles.cardTitle}>
                How the days come in
              </h2>
              <ModeChoice
                mode={view.mode ?? null}
                mapping={mapping}
                cost={cost}
                days={view.estimate?.days ?? 0}
                disabled={busy}
                onChange={(mode) => map.mutate({ mapping, mode })}
              />
              <div className={styles.buttons}>
                <Button
                  variant="primary"
                  disabled={busy || view.mode == null}
                  onClick={() => run.mutate(view.mode === 'DAILY_TOTALS')}
                >
                  {run.isPending
                    ? 'Running…'
                    : view.mode === 'ITEMISED' && cost
                      ? `Run it, about ${cost}`
                      : 'Run the import'}
                </Button>
              </div>
              {run.isPending && token && (
                <p className="muted" role="status">
                  {progressText(progress.data, 'Reading the rows…')}
                </p>
              )}
            </GlassCard>
          )}
          {error && (
            <p className={styles.error} role="alert">
              {problemText(error, 'That didn’t work this time.')}
            </p>
          )}
        </div>

        {(view.headers ?? []).length > 0 && (
          <GlassCard className={styles.filePane} aria-label="The first rows">
            <header className={styles.paneHead}>
              <span className="label">The first rows</span>
              {view.sheet && <span className="muted">{view.sheet}</span>}
            </header>
            <div className={styles.tableScroll}>
              <table className={`${styles.table} ${styles.fileTable}`}>
                <thead>
                  <tr>
                    {(view.headers ?? []).map((h, i) => (
                      <th key={`${h}-${i}`} scope="col">
                        {h}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {(view.preview ?? []).map((row, r) => (
                    <tr key={r}>
                      {row.map((cell, i) => (
                        <td key={i}>{cell}</td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </GlassCard>
        )}
      </div>
    </Page>
  );
}

function ModeChoice({
  mode,
  mapping,
  cost,
  days,
  disabled,
  onChange,
}: {
  mode: ImportMode | null;
  mapping: ImportMapping;
  cost: string | null;
  days: number;
  disabled: boolean;
  onChange: (mode: ImportMode) => void;
}) {
  const allowed = modesFor(mapping);
  const options: { value: ImportMode; title: string; body: string; ok: boolean }[] = [
    {
      value: 'DAILY_TOTALS',
      title: 'Daily totals, notes kept',
      body: allowed.totals
        ? 'One entry a day from the sheet’s numbers. No AI, so no cost.'
        : 'Needs a calories, measurement or activity column.',
      ok: allowed.totals,
    },
    {
      value: 'ITEMISED',
      title: 'Itemised by Claude',
      body: !allowed.itemised
        ? 'Needs a notes column for Claude to read.'
        : cost
          ? `Claude reads each day’s notes and lists what was eaten and done. About ${cost} for ${days} ${days === 1 ? 'day' : 'days'}.`
          : 'Claude reads each day’s notes and lists what was eaten and done.',
      ok: allowed.itemised,
    },
  ];
  return (
    <div role="radiogroup" aria-label="How the days come in" className={styles.modes}>
      {options.map((o) => (
        <label key={o.value} className={styles.mode} data-disabled={!o.ok || undefined}>
          <input
            type="radio"
            name="import-mode"
            checked={mode === o.value}
            disabled={disabled || !o.ok}
            onChange={() => onChange(o.value)}
          />
          <span>
            <strong>{o.title}</strong>
            <span className="caption muted">{o.body}</span>
          </span>
        </label>
      ))}
    </div>
  );
}

const FIELDS: { key: 'kcal' | 'proteinG' | 'carbsG' | 'fatG' | 'sugarG' | 'fibreG'; label: string }[] = [
  { key: 'kcal', label: 'Calories' },
  { key: 'proteinG', label: 'Protein (g)' },
  { key: 'carbsG', label: 'Carbs (g)' },
  { key: 'fatG', label: 'Fat (g)' },
  { key: 'sugarG', label: 'Sugar (g)' },
  { key: 'fibreG', label: 'Fibre (g)' },
];

function MappingSummary({ mapping }: { mapping: ImportMapping }) {
  const rows: [string, string][] = [
    ['Date', mapping.dateFormat ? `${mapping.dateColumn} (${mapping.dateFormat})` : mapping.dateColumn],
    ...FIELDS.filter((f) => mapping[f.key]).map((f): [string, string] => [f.label, mapping[f.key]!]),
    ...(mapping.alcohol
      ? [
          [
            mapping.alcoholAs === 'STD_DRINKS' ? 'Alcohol (standard drinks)' : 'Alcohol (a mark)',
            mapping.alcohol,
          ] as [string, string],
        ]
      : []),
    ...(mapping.notes ? [['Notes', mapping.notes] as [string, string]] : []),
    ...(mapping.measurements ?? []).map((m): [string, string] => [
      `Measurement: ${m.typeKey}${m.unit ? ` (${m.unit})` : ''}`,
      m.column,
    ]),
    ...(mapping.activities ?? []).map((a): [string, string] => [`Activity: ${typeLabel(a.type)}`, a.column]),
  ];
  const provenance = PROVENANCE_CHOICES.find((p) => p.value === mapping.provenance);
  return (
    <dl className={styles.summary}>
      {rows.map(([label, column]) => (
        <div key={`${label}-${column}`}>
          <dt className="muted">{label}</dt>
          <dd>{column}</dd>
        </div>
      ))}
      {mapping.carbsExcludeSugar && (
        <div>
          <dt className="muted">Carbs</dt>
          <dd>Leave sugar out, so sugar is added</dd>
        </div>
      )}
      {provenance && (
        <div>
          <dt className="muted">The numbers are</dt>
          <dd>{provenance.label}</dd>
        </div>
      )}
    </dl>
  );
}

interface Draft {
  sheet: string;
  dateColumn: string;
  dateFormat: string;
  columns: Record<(typeof FIELDS)[number]['key'], string>;
  alcohol: string;
  alcoholAs: 'MARK' | 'STD_DRINKS';
  notes: string;
  carbsExcludeSugar: boolean;
  provenance: string;
  measurements: { column: string; typeKey: string; unit: string }[];
  activities: { column: string; type: string }[];
}

function draftOf(job: ImportView): Draft {
  const m = job.mapping;
  return {
    sheet: m?.sheet ?? job.sheet ?? '',
    dateColumn: m?.dateColumn ?? '',
    dateFormat: m?.dateFormat ?? '',
    columns: Object.fromEntries(FIELDS.map((f) => [f.key, m?.[f.key] ?? ''])) as Draft['columns'],
    alcohol: m?.alcohol ?? '',
    alcoholAs: m?.alcoholAs ?? 'MARK',
    notes: m?.notes ?? '',
    carbsExcludeSugar: m?.carbsExcludeSugar ?? false,
    provenance: m?.provenance ?? '',
    measurements: (m?.measurements ?? []).map((x) => ({
      column: x.column,
      typeKey: x.typeKey,
      unit: x.unit ?? '',
    })),
    activities: (m?.activities ?? []).map((x) => ({ column: x.column, type: typeLabel(x.type) })),
  };
}

/** The mapping to send from the form: blanks left out, activity types as keys. */
export function mappingOf(draft: Draft): ImportMapping {
  const or = (text: string) => text.trim() || null;
  return {
    sheet: or(draft.sheet),
    dateColumn: draft.dateColumn,
    dateFormat: or(draft.dateFormat),
    ...Object.fromEntries(FIELDS.map((f) => [f.key, or(draft.columns[f.key])])),
    alcohol: or(draft.alcohol),
    alcoholAs: draft.alcohol ? draft.alcoholAs : null,
    notes: or(draft.notes),
    carbsExcludeSugar: draft.columns.carbsG && draft.columns.sugarG ? draft.carbsExcludeSugar : null,
    provenance: (or(draft.provenance) as ImportMapping['provenance']) ?? null,
    measurements: draft.measurements
      .filter((m) => m.column && m.typeKey)
      .map((m) => ({ column: m.column, typeKey: m.typeKey, unit: or(m.unit) })),
    activities: draft.activities
      .filter((a) => a.column && a.type.trim())
      .map((a) => ({ column: a.column, type: typeKey(a.type) })),
  };
}

function MappingForm({
  job,
  pending,
  onSave,
  onCancel,
}: {
  job: ImportView;
  pending: boolean;
  onSave: (mapping: ImportMapping) => void;
  onCancel: () => void;
}) {
  const types = useMeasurementTypes();
  const [initial] = useState(() => draftOf(job));
  const [draft, setDraft] = useState(initial);
  const [problem, setProblem] = useState<string | null>(null);
  const leave = useLeaveGuard(JSON.stringify(draft) !== JSON.stringify(initial));
  const sheets = (job.sheets ?? []).filter((s) => !s.gymGrid);
  const headers = sheets.find((s) => s.name === draft.sheet)?.headers ?? job.headers ?? [];
  const set = (patch: Partial<Draft>) => setDraft((d) => ({ ...d, ...patch }));

  const column = (label: string, value: string, onChange: (v: string) => void, required = false) => (
    <label key={label} className={styles.field}>
      <span className="label">{label}</span>
      <select className={styles.input} value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">{required ? 'Choose a column' : 'None'}</option>
        {headers.map((h) => (
          <option key={h} value={h}>
            {h}
          </option>
        ))}
      </select>
    </label>
  );

  return (
    <form
      className={styles.mappingForm}
      onSubmit={(event) => {
        event.preventDefault();
        if (!draft.dateColumn) {
          setProblem('Choose the date column.');
          return;
        }
        leave.allow();
        onSave(mappingOf(draft));
      }}
    >
      {leave.prompt}
      <p className="caption muted">Pick the column for each thing the file holds. Leave the rest as none.</p>
      {sheets.length > 1 && (
        <label className={styles.field}>
          <span className="label">Sheet</span>
          <select
            className={styles.input}
            value={draft.sheet}
            onChange={(e) => {
              // Another sheet keeps only the columns it also has.
              const next = sheets.find((s) => s.name === e.target.value)?.headers ?? [];
              const keep = (c: string) => (next.includes(c) ? c : '');
              setDraft((d) => ({
                ...d,
                sheet: e.target.value,
                dateColumn: keep(d.dateColumn),
                columns: Object.fromEntries(
                  Object.entries(d.columns).map(([k, v]) => [k, keep(v)]),
                ) as Draft['columns'],
                alcohol: keep(d.alcohol),
                notes: keep(d.notes),
                measurements: d.measurements.filter((m) => next.includes(m.column)),
                activities: d.activities.filter((a) => next.includes(a.column)),
              }));
            }}
          >
            {sheets.map((s) => (
              <option key={s.name} value={s.name}>
                {s.name}
              </option>
            ))}
          </select>
        </label>
      )}
      <div className={styles.fieldPair}>
        {column('Date', draft.dateColumn, (v) => set({ dateColumn: v }), true)}
        <label className={styles.field}>
          <span className="label">Date format</span>
          <input
            className={styles.input}
            value={draft.dateFormat}
            placeholder="Blank reads dates day first"
            maxLength={40}
            onChange={(e) => set({ dateFormat: e.target.value })}
          />
        </label>
      </div>
      <div className={styles.fieldGrid}>
        {FIELDS.map((f) =>
          column(f.label, draft.columns[f.key], (v) => set({ columns: { ...draft.columns, [f.key]: v } })),
        )}
      </div>
      {draft.columns.carbsG && draft.columns.sugarG && (
        <label className={styles.check}>
          <input
            type="checkbox"
            checked={draft.carbsExcludeSugar}
            onChange={(e) => set({ carbsExcludeSugar: e.target.checked })}
          />
          Carbs leave sugar out{' '}
          <span className="caption muted">Sugar is added to carbs, which in the app include it.</span>
        </label>
      )}
      <div className={styles.fieldPair}>
        {column('Alcohol', draft.alcohol, (v) => set({ alcohol: v }))}
        {draft.alcohol && (
          <label className={styles.field}>
            <span className="label">It holds</span>
            <select
              className={styles.input}
              value={draft.alcoholAs}
              onChange={(e) => set({ alcoholAs: e.target.value as Draft['alcoholAs'] })}
            >
              <option value="MARK">A mark</option>
              <option value="STD_DRINKS">Standard drinks</option>
            </select>
          </label>
        )}
      </div>
      <div className={styles.fieldPair}>
        {column('Notes', draft.notes, (v) => set({ notes: v }))}
        <label className={styles.field}>
          <span className="label">The numbers are</span>
          <select
            className={styles.input}
            value={draft.provenance}
            onChange={(e) => set({ provenance: e.target.value })}
          >
            <option value="">As the app decides</option>
            {PROVENANCE_CHOICES.map((p) => (
              <option key={p.value} value={p.value}>
                {p.label}
              </option>
            ))}
          </select>
        </label>
      </div>

      <span className="label">Measurements</span>
      {draft.measurements.map((m, i) => (
        <div key={i} className={styles.columnRow}>
          <select
            className={styles.input}
            aria-label={`Measurement ${i + 1} column`}
            value={m.column}
            onChange={(e) =>
              set({
                measurements: draft.measurements.map((x, j) =>
                  j === i ? { ...x, column: e.target.value } : x,
                ),
              })
            }
          >
            <option value="">Choose a column</option>
            {headers.map((h) => (
              <option key={h} value={h}>
                {h}
              </option>
            ))}
          </select>
          <select
            className={styles.input}
            aria-label={`Measurement ${i + 1}`}
            value={m.typeKey}
            onChange={(e) =>
              set({
                measurements: draft.measurements.map((x, j) =>
                  j === i ? { ...x, typeKey: e.target.value } : x,
                ),
              })
            }
          >
            <option value="">Which measurement</option>
            {(types.data ?? []).map((t) => (
              <option key={t.key} value={t.key}>
                {t.label}
              </option>
            ))}
            {m.typeKey && !(types.data ?? []).some((t) => t.key === m.typeKey) && (
              <option value={m.typeKey}>{m.typeKey}</option>
            )}
          </select>
          <input
            className={styles.input}
            aria-label={`Measurement ${i + 1} unit`}
            placeholder="Unit, if not its own"
            value={m.unit}
            maxLength={20}
            onChange={(e) =>
              set({
                measurements: draft.measurements.map((x, j) =>
                  j === i ? { ...x, unit: e.target.value } : x,
                ),
              })
            }
          />
          <IconButton
            label="Take this column out"
            onClick={() => set({ measurements: draft.measurements.filter((_, j) => j !== i) })}
          >
            <Minus aria-hidden />
          </IconButton>
        </div>
      ))}
      <div>
        <Button
          variant="ghost"
          icon={<Plus aria-hidden />}
          disabled={draft.measurements.length >= 20}
          onClick={() =>
            set({ measurements: [...draft.measurements, { column: '', typeKey: '', unit: '' }] })
          }
        >
          Add a measurement column
        </Button>
      </div>

      <span className="label">Activities</span>
      <p className="caption muted">A mark in the column means the activity happened that day.</p>
      {draft.activities.map((a, i) => (
        <div key={i} className={styles.columnRow}>
          <select
            className={styles.input}
            aria-label={`Activity ${i + 1} column`}
            value={a.column}
            onChange={(e) =>
              set({
                activities: draft.activities.map((x, j) => (j === i ? { ...x, column: e.target.value } : x)),
              })
            }
          >
            <option value="">Choose a column</option>
            {headers.map((h) => (
              <option key={h} value={h}>
                {h}
              </option>
            ))}
          </select>
          <input
            className={styles.input}
            aria-label={`Activity ${i + 1} type`}
            placeholder="Activity type"
            value={a.type}
            maxLength={40}
            onChange={(e) =>
              set({
                activities: draft.activities.map((x, j) => (j === i ? { ...x, type: e.target.value } : x)),
              })
            }
          />
          <IconButton
            label="Take this column out"
            onClick={() => set({ activities: draft.activities.filter((_, j) => j !== i) })}
          >
            <Minus aria-hidden />
          </IconButton>
        </div>
      ))}
      <div>
        <Button
          variant="ghost"
          icon={<Plus aria-hidden />}
          disabled={draft.activities.length >= 20}
          onClick={() => set({ activities: [...draft.activities, { column: '', type: '' }] })}
        >
          Add an activity column
        </Button>
      </div>

      {problem && (
        <p className={styles.error} role="alert">
          {problem}
        </p>
      )}
      <div className={styles.buttons}>
        <Button type="submit" variant="primary" disabled={pending}>
          {pending ? 'Saving…' : 'Use this mapping'}
        </Button>
        <Button
          variant="ghost"
          onClick={() => {
            leave.allow();
            onCancel();
          }}
        >
          Cancel
        </Button>
      </div>
    </form>
  );
}
