import { useRef, useState, type DragEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router';
import { FileSpreadsheet, ListChecks, Upload } from 'lucide-react';
import { problemText } from '../photos/data';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { StatusChip } from '../../ui/StatusChip';
import {
  IMPORT_STATUS,
  importKey,
  importKeys,
  ORIGIN,
  progressText,
  uploadImport,
  useDrafts,
  useImports,
  useRequestProgress,
} from './data';
import styles from './Imports.module.css';

const when = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

/**
 * Imports and drafts (FR-BACK-03, FR-BACK-06): drafts waiting to be checked, from a file, filled-in
 * days or a photo, and the files imported so far.
 */
export default function ImportsPage() {
  const drafts = useDrafts();
  const imports = useImports();
  return (
    <Page title="Imports">
      <DropZone />
      <div className={styles.lists}>
        <GlassCard aria-labelledby="drafts-title" className={styles.listCard}>
          <h2 id="drafts-title" className={styles.cardTitle}>
            <ListChecks aria-hidden /> Drafts to review
          </h2>
          {drafts.isPending && <p className="muted">Loading…</p>}
          {drafts.isError && <p className="muted">The drafts couldn’t load.</p>}
          {drafts.isSuccess && drafts.data.length === 0 && (
            <p className="muted">
              Nothing waiting. When you fill in past days or import a file, the entries wait here for you to
              check before they’re saved.
            </p>
          )}
          <ul className={styles.list}>
            {(drafts.data ?? []).map((d) => (
              <li key={d.id}>
                <Link to={`/you/imports/drafts/${d.id}`} className={styles.listLink}>
                  <span className={styles.grow}>
                    <strong>{d.title}</strong>
                    <span className="caption muted">
                      {ORIGIN[d.origin ?? ''] ?? ''} · {d.days} {d.days === 1 ? 'day' : 'days'} · {d.items}{' '}
                      {d.items === 1 ? 'entry' : 'entries'}
                    </span>
                  </span>
                  <span className="muted">{d.createdAt ? when.format(new Date(d.createdAt)) : ''}</span>
                </Link>
              </li>
            ))}
          </ul>
        </GlassCard>
        <GlassCard aria-labelledby="imports-title" className={styles.listCard}>
          <h2 id="imports-title" className={styles.cardTitle}>
            <FileSpreadsheet aria-hidden /> Files imported
          </h2>
          {imports.isPending && <p className="muted">Loading…</p>}
          {imports.isError && <p className="muted">The imports couldn’t load.</p>}
          {imports.isSuccess && imports.data.length === 0 && (
            <p className="muted">
              No files yet. A workbook, CSV or text diary of past days can be imported from the app.
            </p>
          )}
          <ul className={styles.list}>
            {(imports.data ?? []).map((i) => {
              const draftOpen = i.draftId && (drafts.data ?? []).some((d) => d.id === i.draftId);
              return (
                <li key={i.id}>
                  <Link to={`/you/imports/${i.id}`} className={styles.listLink}>
                    <span className={styles.grow}>
                      <strong>{i.fileName}</strong>
                      <span className="caption muted">
                        {i.kind} · {i.createdAt ? when.format(new Date(i.createdAt)) : ''}
                      </span>
                    </span>
                    <StatusChip
                      tone={i.status === 'FAILED' ? 'warn' : i.status === 'READY' ? 'good' : 'muted'}
                    >
                      {i.status === 'READY' && !draftOpen ? 'Done' : (IMPORT_STATUS[i.status ?? ''] ?? '')}
                    </StatusChip>
                  </Link>
                </li>
              );
            })}
          </ul>
        </GlassCard>
      </div>
    </Page>
  );
}

const MAX_BYTES = 10 * 1024 * 1024;

/** Drop a workbook, CSV or text diary here, or choose one: it goes up, is read, and opens (WEB.md §4). */
function DropZone() {
  const input = useRef<HTMLInputElement>(null);
  const [over, setOver] = useState(false);
  const [token, setToken] = useState<string | null>(null);
  const [tooBig, setTooBig] = useState(false);
  const progress = useRequestProgress(token);
  const client = useQueryClient();
  const navigate = useNavigate();
  const upload = useMutation({
    mutationFn: async (file: File) => {
      const progress = crypto.randomUUID();
      setToken(progress);
      try {
        return await uploadImport(file, progress);
      } finally {
        setToken(null);
      }
    },
    onSuccess: async (job) => {
      client.setQueryData(importKey(job.id!), job);
      await client.invalidateQueries({ queryKey: importKeys.imports, exact: true });
      void navigate(`/you/imports/${job.id}`);
    },
  });
  const take = (file: File | undefined) => {
    if (!file || upload.isPending) return;
    setTooBig(file.size > MAX_BYTES);
    if (file.size > MAX_BYTES) return;
    upload.mutate(file);
  };
  const onDrop = (event: DragEvent) => {
    event.preventDefault();
    setOver(false);
    take(event.dataTransfer.files[0]);
  };
  return (
    <div
      className={styles.dropZone}
      data-over={over || undefined}
      onDragOver={(e) => {
        e.preventDefault();
        setOver(true);
      }}
      onDragLeave={() => setOver(false)}
      onDrop={onDrop}
    >
      <Upload aria-hidden />
      {upload.isPending ? (
        <span role="status" className={styles.progress}>
          <progress
            max={progress.data?.total || undefined}
            value={progress.data?.total ? (progress.data.done ?? 0) : undefined}
            aria-label="Reading the file"
          />
          <span className="muted">{progressText(progress.data, 'Sending the file…')}</span>
        </span>
      ) : (
        <span>
          Drop a workbook, CSV or text diary here, or{' '}
          <button type="button" className={styles.linkButton} onClick={() => input.current?.click()}>
            choose a file
          </button>
          . Past days come in as a draft to check before anything is saved.
        </span>
      )}
      <input
        ref={input}
        type="file"
        hidden
        accept=".csv,.xlsx,.txt,text/csv,text/plain,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        aria-label="Choose a file to import"
        onChange={(e) => {
          take(e.target.files?.[0]);
          e.target.value = '';
        }}
      />
      {tooBig && (
        <p className={styles.error} role="alert">
          That file is over 10 MB. Split it, or export fewer rows.
        </p>
      )}
      {upload.isError && (
        <p className={styles.error} role="alert">
          {problemText(upload.error, 'That file couldn’t be read.')}
        </p>
      )}
    </div>
  );
}
