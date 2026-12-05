import { useEffect, useEffectEvent, useRef, useState } from 'react';
import { GlassCard } from '../../ui/GlassCard';
import { Button } from '../../ui/Button';
import { StatusChip } from '../../ui/StatusChip';
import { BATCH_LIMIT, cleanPhoto } from './clean';
import { addPhoto, poseLabel, problemText, useRemovePhoto, type Added } from './data';
import styles from './BodyPhotos.module.css';

export interface Batch {
  files: File[];
  startedAt: number;
  running?: boolean;
}

type Row =
  | { state: 'waiting' }
  | { state: 'working' }
  | { state: 'added'; result: Added }
  | { state: 'removed' }
  | { state: 'failed'; message: string };

const shortDay = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

/**
 * Photos added from this computer, one at a time (FR-PHOTO-11): each is cleaned here first (turned
 * upright, shrunk, its metadata dropped), then the server finds its pose, processes it and saves it.
 * Each row says what happened, and an added photo can be removed again.
 */
export function AddPhotos({
  batch,
  onRunning,
  onFinished,
  onClose,
}: {
  batch: Batch;
  onRunning: (running: boolean) => void;
  onFinished: () => void;
  onClose: () => void;
}) {
  const files = batch.files.slice(0, BATCH_LIMIT);
  const skipped = batch.files.length - files.length;
  const [rows, setRows] = useState<Row[]>(() => files.map(() => ({ state: 'waiting' })));
  const remove = useRemovePhoto();
  const started = useRef(false);

  // Runs once for the batch it was given.
  const run = useEffectEvent(() => {
    const set = (index: number, row: Row) => setRows((all) => all.map((r, i) => (i === index ? row : r)));
    void (async () => {
      onRunning(true);
      for (const [index, file] of files.entries()) {
        set(index, { state: 'working' });
        try {
          const clean = await cleanPhoto(file).catch(() => {
            throw new Error('That file isn’t a photo this browser can open.');
          });
          const result = await addPhoto(clean.jpeg, clean.takenOn, crypto.randomUUID());
          set(index, { state: 'added', result });
        } catch (error) {
          set(index, {
            state: 'failed',
            message:
              error instanceof Error && !('status' in error)
                ? error.message
                : problemText(error, 'It couldn’t be added.'),
          });
        }
      }
      onRunning(false);
      onFinished();
    })();
  });
  useEffect(() => {
    if (started.current) return;
    started.current = true;
    run();
  }, []);

  const done = rows.filter((r) => r.state !== 'waiting' && r.state !== 'working').length;
  const added = rows.filter((r) => r.state === 'added').length;
  const running = done < rows.length;

  return (
    <GlassCard className={styles.batch} aria-labelledby="batch-title">
      <header className={styles.batchHead}>
        <div className={styles.grow}>
          <h2 id="batch-title" className={styles.noticeTitle}>
            Adding photos
          </h2>
          <p className="muted" role="status">
            {running
              ? `${done + 1} of ${rows.length}. Each is processed on our server, its pose found, then saved. Originals aren’t kept.`
              : `${added} added, ${rows.length - added} not added.`}
            {skipped > 0 && ` Only the first ${BATCH_LIMIT} are added at a time; drop the rest again after.`}
          </p>
        </div>
        <Button variant="ghost" disabled={running} onClick={onClose}>
          Done
        </Button>
      </header>
      <progress className={styles.batchProgress} max={rows.length} value={done} aria-label="Photos added" />
      <ul className={styles.batchRows}>
        {files.map((file, index) => {
          const row = rows[index]!;
          return (
            <li key={`${file.name}-${index}`} className={styles.batchRow}>
              <span className={styles.fileName}>{file.name}</span>
              {row.state === 'waiting' && <span className="muted">Waiting</span>}
              {row.state === 'working' && <span className="muted">Finding your pose…</span>}
              {row.state === 'removed' && <span className="muted">Removed</span>}
              {row.state === 'failed' && (
                <span className={styles.failed}>
                  <StatusChip tone="warn">Not added</StatusChip> {row.message}
                </span>
              )}
              {row.state === 'added' && (
                <>
                  <span>
                    <StatusChip tone="good">Added</StatusChip> {poseLabel(row.result.photo?.pose)} ·{' '}
                    {row.result.photo?.occurredOn
                      ? shortDay.format(new Date(`${row.result.photo.occurredOn}T00:00:00`))
                      : ''}
                    {(row.result.problems ?? []).map((p) => (
                      <span key={p.code} className={`caption muted ${styles.note}`}>
                        {p.advice}
                      </span>
                    ))}
                  </span>
                  <Button
                    variant="ghost"
                    disabled={remove.isPending}
                    onClick={() =>
                      remove.mutate(row.result.photo!.id!, {
                        onSuccess: () =>
                          setRows((all) => all.map((r, i) => (i === index ? { state: 'removed' } : r))),
                      })
                    }
                  >
                    Remove
                  </Button>
                </>
              )}
            </li>
          );
        })}
      </ul>
    </GlassCard>
  );
}
