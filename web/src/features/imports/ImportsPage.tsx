import { Link } from 'react-router';
import { FileSpreadsheet, ListChecks } from 'lucide-react';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { StatusChip } from '../../ui/StatusChip';
import { IMPORT_STATUS, ORIGIN, useDrafts, useImports } from './data';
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
              const body = (
                <>
                  <span className={styles.grow}>
                    <strong>{i.fileName}</strong>
                    <span className="caption muted">
                      {i.kind} · {i.createdAt ? when.format(new Date(i.createdAt)) : ''}
                    </span>
                  </span>
                  <StatusChip tone={i.status === 'FAILED' ? 'warn' : i.status === 'READY' ? 'good' : 'muted'}>
                    {i.status === 'READY' && !draftOpen ? 'Done' : (IMPORT_STATUS[i.status ?? ''] ?? '')}
                  </StatusChip>
                </>
              );
              return (
                <li key={i.id}>
                  {draftOpen ? (
                    <Link to={`/you/imports/drafts/${i.draftId}`} className={styles.listLink}>
                      {body}
                    </Link>
                  ) : (
                    <div className={styles.listLink}>{body}</div>
                  )}
                </li>
              );
            })}
          </ul>
        </GlassCard>
      </div>
    </Page>
  );
}
