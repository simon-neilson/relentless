import { useEffect, useId, useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { FileUp } from 'lucide-react';
import type { WorkoutCsvImportResult } from '../../api/types';
import { Button } from '../../ui/Button';
import { Segmented } from '../../ui/Segmented';
import { useProfile } from '../settings/data';
import { MAX_WORKOUT_CSV_BYTES, importWorkoutCsv, startSessionBurns, type WorkoutCsvUnit } from './data';
import styles from './WorkoutAppImport.module.css';

const LISTED = 5;

const day = (iso?: string | null) =>
  iso
    ? new Date(`${iso}T00:00:00`).toLocaleDateString('en-AU', {
        day: 'numeric',
        month: 'short',
        year: 'numeric',
      })
    : '';

const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;

/**
 * Import from another app (FR-TRN-50): choose a workout app's CSV export, see what it adds and what's
 * already here, then add it. Nothing is written until Import. Sessions already in Train, or logged
 * another way, are left out by the server, so nothing counts twice.
 */
export function WorkoutAppImport({ onClose }: { onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const id = useId();
  const client = useQueryClient();
  const profile = useProfile();
  const [file, setFile] = useState<File | null>(null);
  const [unit, setUnit] = useState<WorkoutCsvUnit | null>(null);
  const [tooBig, setTooBig] = useState(false);
  const [preview, setPreview] = useState<WorkoutCsvImportResult | null>(null);
  const [done, setDone] = useState<WorkoutCsvImportResult | null>(null);

  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal?.();
    return () => dialog?.close?.();
  }, []);

  const shownUnit: WorkoutCsvUnit = unit ?? (profile.data?.units === 'IMPERIAL' ? 'LB' : 'KG');

  const check = useMutation({
    mutationFn: ({ chosen, as }: { chosen: File; as: WorkoutCsvUnit }) => importWorkoutCsv(chosen, as, true),
    onSuccess: setPreview,
  });
  const save = useMutation({
    mutationFn: () => importWorkoutCsv(file!, shownUnit, false),
    onSuccess: async (result) => {
      setDone(result);
      await client.invalidateQueries({
        predicate: (q) => q.queryKey[0] === 'train' || q.queryKey[0] === 'day',
      });
      if ((result.burnsPending ?? 0) > 0) await startSessionBurns().catch(() => undefined);
    },
  });

  const take = (chosen: File | undefined) => {
    if (!chosen) return;
    setTooBig(chosen.size > MAX_WORKOUT_CSV_BYTES);
    if (chosen.size > MAX_WORKOUT_CSV_BYTES) return;
    setFile(chosen);
    setPreview(null);
    check.mutate({ chosen, as: shownUnit });
  };
  const changeUnit = (next: WorkoutCsvUnit) => {
    setUnit(next);
    if (file) check.mutate({ chosen: file, as: next });
  };

  const adding = preview?.sessionsAdded ?? 0;
  const duplicates = preview?.duplicates ?? [];
  const duplicateCount = preview?.duplicateCount ?? duplicates.length;

  return (
    <dialog
      ref={ref}
      className={styles.dialog}
      aria-labelledby={`${id}-title`}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
    >
      <h2 id={`${id}-title`} className={styles.title}>
        Import from another app
      </h2>
      <p className="muted">
        In your other workout app, export your workouts as a CSV file, then choose it here. Sessions you
        already have, from Train or logged another way, aren’t added again.
      </p>

      {done ? (
        <p className={styles.done} role="status">
          Added {plural(done.sessionsAdded ?? 0, 'session', 'sessions')}.
          {(done.burnsPending ?? 0) > 0 && ' The coach is working out their burns.'}
        </p>
      ) : (
        <>
          <div className={styles.choose}>
            <Button
              icon={<FileUp aria-hidden />}
              onClick={() => input.current?.click()}
              disabled={check.isPending}
            >
              {file ? 'Choose another file' : 'Choose CSV file'}
            </Button>
            {file && <span className="muted">{file.name}</span>}
            <input
              ref={input}
              type="file"
              hidden
              accept=".csv,text/csv"
              aria-label="Choose a workout export"
              onChange={(e) => {
                take(e.target.files?.[0]);
                e.target.value = '';
              }}
            />
          </div>
          {tooBig && (
            <p className={styles.error} role="alert">
              That file is over 10 MB. Export a shorter period and load each in turn.
            </p>
          )}
          {check.isPending && (
            <p role="status" className="muted">
              Reading your file…
            </p>
          )}
          {check.isError && (
            <p className={styles.error} role="alert">
              {check.error instanceof Error && check.error.message
                ? check.error.message
                : 'That file couldn’t be read.'}
            </p>
          )}
          {preview && !check.isPending && (
            <div className={styles.preview}>
              <p className={styles.summary}>
                {adding > 0
                  ? `${plural(adding, 'session', 'sessions')} · ${plural(preview.setsAdded ?? 0, 'set', 'sets')}, ${day(preview.first)} to ${day(preview.last)}`
                  : 'Everything in this file is already here, so there’s nothing to add.'}
              </p>
              {!preview.unitFromFile && (
                <div className={styles.unit}>
                  <Segmented
                    label="Weights in this file are in"
                    size="small"
                    segments={[
                      { value: 'KG', label: 'kg' },
                      { value: 'LB', label: 'lb' },
                    ]}
                    value={shownUnit}
                    onChange={changeUnit}
                  />
                  <span className="muted">The file doesn’t say its unit, so check this.</span>
                </div>
              )}
              {duplicateCount > 0 && (
                <section aria-label="Already here">
                  <h3 className={styles.heading}>
                    {plural(duplicateCount, 'session', 'sessions')} already here, left out
                  </h3>
                  <ul className={styles.list}>
                    {duplicates.slice(0, LISTED).map((d) => (
                      <li key={`${d.date}-${d.name}`}>
                        {day(d.date)} · {d.name}
                        {d.matched && (
                          <span className="muted">
                            {' '}
                            {d.reason === 'LOGGED'
                              ? `logged as ${d.matched}`
                              : `same as ${d.matched} in Train`}
                          </span>
                        )}
                      </li>
                    ))}
                    {duplicateCount > LISTED && <li className="muted">and {duplicateCount - LISTED} more</li>}
                  </ul>
                </section>
              )}
              {(preview.exercises ?? []).length > 0 && (
                <section aria-label="Exercises">
                  <h3 className={styles.heading}>Exercises</h3>
                  <ul className={styles.list}>
                    {(preview.exercises ?? []).map((e) => (
                      <li key={e.name}>
                        {e.name} · {plural(e.sets ?? 0, 'set', 'sets')}
                        <span className="muted">
                          {' '}
                          {e.source === 'EXISTING'
                            ? `yours: ${e.matched ?? e.name}`
                            : e.source === 'LIBRARY'
                              ? `from the starter library: ${e.matched ?? e.name}`
                              : 'new: the coach proposes its muscles, for you to review'}
                        </span>
                      </li>
                    ))}
                  </ul>
                </section>
              )}
              {(preview.leftOut ?? []).length > 0 && (
                <section aria-label="Also left out">
                  <h3 className={styles.heading}>Also left out</h3>
                  {(preview.leftOut ?? []).map((line) => (
                    <p key={line} className="muted">
                      {line}
                    </p>
                  ))}
                </section>
              )}
            </div>
          )}
          {save.isError && (
            <p className={styles.error} role="alert">
              That didn’t finish. Import again: sessions already added are left out.
            </p>
          )}
        </>
      )}

      <div className={styles.actions}>
        <Button variant="ghost" onClick={onClose}>
          {done ? 'Close' : 'Cancel'}
        </Button>
        {!done && (
          <Button
            variant="primary"
            disabled={!preview || adding === 0 || check.isPending || save.isPending}
            onClick={() => save.mutate()}
          >
            {save.isPending ? 'Adding…' : `Import ${plural(adding, 'session', 'sessions')}`}
          </Button>
        )}
      </div>
    </dialog>
  );
}
