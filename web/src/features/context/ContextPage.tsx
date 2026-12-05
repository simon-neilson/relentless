import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { NavLink, useNavigate, useParams, useSearchParams } from 'react-router';
import { AlertTriangle, History, Pencil, Search } from 'lucide-react';
import Markdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { api, ApiError, data } from '../../api/client';
import { Bar } from '../../ui/Bar';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { useLeaveGuard } from '../../ui/useLeaveGuard';
import { StatusChip } from '../../ui/StatusChip';
import styles from './Context.module.css';
import {
  CHANGED_BY,
  contextKeys,
  searchSections,
  statusOf,
  useCoverage,
  useSections,
  useVersions,
  type Section,
  type SectionCoverage,
  type SectionVersion,
} from './data';
import { counts, diffLines, oneColumn, sideBySide, type Piece } from './diff';

type View = 'read' | 'edit' | 'history';

const dayFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });
const timeFormat = new Intl.DateTimeFormat('en-AU', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
});
const day = (iso: string | null | undefined) => (iso ? dayFormat.format(new Date(iso)) : '');

/**
 * About you (WEB.md §4, FR-CTX-10, D77; called Your coach before): what your coach knows about you. the sections on the left with their coverage, the open section
 * on the right, read with its checklist beside it, edited with its preview beside the text, and its
 * history as differences between versions, in one column or side by side (D37).
 */
export default function ContextPage() {
  const { sectionId } = useParams();
  const [params, setParams] = useSearchParams();
  const sections = useSections();
  const coverage = useCoverage();
  const [query, setQuery] = useState('');
  const list = sections.data?.sections ?? [];
  const shown = searchSections(list, query);
  const open = list.find((s) => s.id === sectionId) ?? null;
  const coverageOf = (id: string | undefined) => coverage.data?.sections?.find((c) => c.sectionId === id);
  const view: View = (['read', 'edit', 'history'] as const).find((v) => v === params.get('view')) ?? 'read';
  const setView = (next: View) => {
    const p = new URLSearchParams(params);
    if (next === 'read') p.delete('view');
    else p.set('view', next);
    p.delete('v');
    setParams(p, { replace: true });
  };

  return (
    <Page
      title="About you"
      context={
        <span className="muted">
          What your coach knows about you
          {coverage.data?.overallPercent != null && ` · ${coverage.data.overallPercent}% covered overall`}
        </span>
      }
    >
      <div className={styles.layout}>
        <nav className={styles.sections} aria-label="Sections">
          <label className={styles.search}>
            <Search aria-hidden />
            <span className="visually-hidden">Search your sections</span>
            <input
              type="search"
              placeholder="Search your sections"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
            />
          </label>
          {sections.isPending && <p className="muted">Loading your sections…</p>}
          {sections.isError && <p className="muted">Your sections couldn’t load.</p>}
          <ul className={styles.sectionList}>
            {shown.map((section) => (
              <li key={section.id}>
                <SectionLink section={section} coverage={coverageOf(section.id)} />
              </li>
            ))}
          </ul>
          {query && shown.length === 0 && <p className="muted">No section mentions that.</p>}
        </nav>
        <div className={styles.main}>
          {open ? (
            <SectionView
              key={open.id}
              section={open}
              coverage={coverageOf(open.id)}
              view={view}
              onView={setView}
            />
          ) : (
            <GlassCard className={styles.card}>
              <h2>Pick a section</h2>
              <p className="muted">
                Your coach only uses sections marked In use. Open one to read it, edit it, or see how it’s
                changed.
              </p>
            </GlassCard>
          )}
        </div>
      </div>
    </Page>
  );
}

function SectionLink({ section, coverage }: { section: Section; coverage?: SectionCoverage }) {
  const status = statusOf(section);
  return (
    <NavLink to={`/you/coach/${section.id}`} className={styles.sectionLink}>
      <span className={styles.sectionTitle}>
        {section.title}
        {coverage?.stale && <AlertTriangle aria-label="Due a review" className={styles.stale} />}
      </span>
      <span className={styles.sectionMeta}>
        <span className={`${styles.dot} ${styles[status.tone]}`} aria-hidden />
        {status.label}
        {section.updatedAt && ` · ${day(section.updatedAt)}`}
      </span>
      {coverage?.percent != null && (
        <Bar value={coverage.percent / 100} label={`${coverage.percent}% covered`} />
      )}
    </NavLink>
  );
}

function SectionView({
  section,
  coverage,
  view,
  onView,
}: {
  section: Section;
  coverage?: SectionCoverage;
  view: View;
  onView: (view: View) => void;
}) {
  const client = useQueryClient();
  const status = statusOf(section);
  const refresh = () => client.invalidateQueries({ queryKey: ['context'] });
  // After new text is saved, the goals the section holds are looked at again (D78): changes wait
  // on Today's Goals to confirm. It takes a few seconds, so the line under the view bar says so.
  const checkGoals = useMutation({
    mutationFn: async () =>
      data(
        await api.POST('/api/v1/context/sections/{sectionId}/targets/after-save', {
          params: { path: { sectionId: section.id! } },
        }),
      ),
    onSuccess: (found) => {
      if (!found.checked) return;
      void client.invalidateQueries({ queryKey: ['today', 'checks'] });
      void client.invalidateQueries({ queryKey: ['day'] });
      void refresh();
    },
  });
  const setStatus = useMutation({
    mutationFn: async (next: 'ACTIVE' | 'DRAFT') =>
      data(
        await api.PATCH('/api/v1/context/sections/{id}', {
          params: { path: { id: section.id! } },
          body: { status: next, expectedVersion: section.version ?? 0 },
        }),
      ),
    onSuccess: () => void refresh(),
  });

  return (
    <div className={styles.section}>
      <header className={styles.sectionHead}>
        <div className={styles.grow}>
          <h2 className={styles.title}>{section.title}</h2>
          <p className="muted">
            Version {section.version}
            {section.updatedAt && ` · updated ${day(section.updatedAt)}`}
            {section.sensitive && ' · stored encrypted'}
          </p>
        </div>
        <StatusChip tone={status.tone}>{status.label}</StatusChip>
        {section.status === 'ACTIVE' ? (
          <Button disabled={setStatus.isPending} onClick={() => setStatus.mutate('DRAFT')}>
            Stop using
          </Button>
        ) : (
          section.bodyMd?.trim() &&
          section.status !== 'ARCHIVED' && (
            <Button disabled={setStatus.isPending} onClick={() => setStatus.mutate('ACTIVE')}>
              Start using
            </Button>
          )
        )}
      </header>
      {setStatus.isError && <p className={styles.error}>{problemText(setStatus.error)}</p>}
      {/* Read, Edit and History sit just above the text they switch. */}
      <div className={styles.viewBody}>
        <div className={styles.viewBar}>
          <Segmented
            label="View"
            size="small"
            segments={[
              { value: 'read', label: 'Read' },
              { value: 'edit', label: 'Edit' },
              { value: 'history', label: 'History' },
            ]}
            value={view}
            onChange={onView}
          />
        </div>
        {view === 'read' && <ReadView section={section} coverage={coverage} onEdit={() => onView('edit')} />}
        <GoalCheck check={checkGoals} />
        {view === 'edit' && (
          <EditView section={section} onSaved={() => checkGoals.mutate()} onDone={() => onView('read')} />
        )}
        {view === 'history' && <HistoryView section={section} />}
      </div>
    </div>
  );
}

function ReadView({
  section,
  coverage,
  onEdit,
}: {
  section: Section;
  coverage?: SectionCoverage;
  onEdit: () => void;
}) {
  const empty = !section.bodyMd?.trim();
  return (
    <div className={styles.readLayout}>
      <GlassCard className={styles.card}>
        {empty ? (
          <>
            <h3>Nothing here yet</h3>
            <p className="muted">
              Let your coach interview you and write it on your phone, or write it yourself here.
            </p>
            <div>
              <Button icon={<Pencil aria-hidden />} onClick={onEdit}>
                Write it yourself
              </Button>
            </div>
          </>
        ) : (
          <div className={styles.prose}>
            <Markdown remarkPlugins={[remarkGfm]}>{section.bodyMd}</Markdown>
          </div>
        )}
      </GlassCard>
      <aside className={styles.aside}>
        {section.covers && (
          <GlassCard className={styles.card}>
            <h3 className="label">What goes here</h3>
            <p>{section.covers}</p>
          </GlassCard>
        )}
        <GlassCard className={styles.card}>
          <h3 className="label">Active dates</h3>
          <p>{dates(section.validFrom, section.validTo)}</p>
          <h3 className="label">Used for</h3>
          <p>{section.taskScope?.length ? section.taskScope.map(humanise).join(', ') : 'Nothing yet'}</p>
        </GlassCard>
        {coverage && (coverage.items?.length ?? 0) > 0 && (
          <GlassCard className={styles.card}>
            <h3 className="label">
              Checklist · {coverage.coreCovered} of {coverage.coreTotal} core
            </h3>
            <ul className={styles.checklist}>
              {coverage.items!.map((item) => (
                <li key={item.key} className={styles[`item${item.status}`]}>
                  <span className={styles.itemMark} aria-hidden />
                  <span>
                    {item.label}
                    <span className="caption muted"> · {ITEM_STATUS[item.status ?? 'NOT_COVERED']}</span>
                  </span>
                </li>
              ))}
            </ul>
          </GlassCard>
        )}
      </aside>
    </div>
  );
}

const ITEM_STATUS: Record<string, string> = {
  COVERED: 'covered',
  PARTIAL: 'partly covered',
  NOT_COVERED: 'not covered',
  SKIPPED: 'skipped',
  NOT_RELEVANT: 'not relevant',
};

function dates(from: string | null | undefined, to: string | null | undefined): string {
  if (from && to) return `${day(from)} to ${day(to)}`;
  if (from) return `From ${day(from)}`;
  if (to) return `Until ${day(to)}`;
  return 'Always';
}

function humanise(key: string): string {
  const text = key.replace(/[_.-]+/g, ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** What looking at the section's goals after a save found (D78). Nothing when it holds no goals. */
function GoalCheck({
  check,
}: {
  check: {
    isPending: boolean;
    isError: boolean;
    error: unknown;
    data?: { checked?: boolean; waiting?: number };
  };
}) {
  if (check.isPending) return <p className="caption muted">Checking your goals for changes…</p>;
  if (check.isError)
    return <p className={styles.error}>Couldn’t check your goals for changes. {problemText(check.error)}</p>;
  if (!check.data?.checked) return null;
  const waiting = check.data.waiting ?? 0;
  if (waiting === 0) return <p className="caption muted">Your goals already match what you wrote.</p>;
  return (
    <p className="caption">
      {waiting === 1 ? '1 goal change' : `${waiting} goal changes`} to confirm on Today.{' '}
      <NavLink to="/">Go to Today</NavLink>
    </p>
  );
}

function EditView({
  section,
  onSaved,
  onDone,
}: {
  section: Section;
  onSaved: () => void;
  onDone: () => void;
}) {
  const client = useQueryClient();
  const [title, setTitle] = useState(section.title ?? '');
  const [body, setBody] = useState(section.bodyMd ?? '');
  const dirty = title !== (section.title ?? '') || body !== (section.bodyMd ?? '');

  // Leaving with unsaved text asks first; nothing is kept in the browser (FR-WEB-11).
  const leave = useLeaveGuard(dirty);

  const save = useMutation({
    mutationFn: async () =>
      data(
        await api.PATCH('/api/v1/context/sections/{id}', {
          params: { path: { id: section.id! } },
          body: { title: title.trim() || section.title, bodyMd: body, expectedVersion: section.version ?? 0 },
        }),
      ),
    onSuccess: async () => {
      leave.allow();
      await client.invalidateQueries({ queryKey: ['context'] });
      if (body !== (section.bodyMd ?? '')) onSaved();
      onDone();
    },
  });

  return (
    <div className={styles.editor}>
      {leave.prompt}
      <label className={styles.titleField}>
        <span className="label">Title</span>
        <input
          className={styles.input}
          value={title}
          maxLength={80}
          onChange={(e) => setTitle(e.target.value)}
        />
      </label>
      <div className={styles.split}>
        <label className={styles.pane}>
          <span className="label">Text · Markdown</span>
          <textarea
            className={styles.textarea}
            value={body}
            onChange={(event) => setBody(event.target.value)}
            onKeyDown={(event) => {
              if ((event.metaKey || event.ctrlKey) && event.key === 's') {
                event.preventDefault();
                if (dirty && !save.isPending) save.mutate();
              }
            }}
            spellCheck
          />
        </label>
        <section className={styles.pane} aria-label="Preview">
          <span className="label">Preview</span>
          <div className={`${styles.preview} ${styles.prose}`}>
            {body.trim() ? (
              <Markdown remarkPlugins={[remarkGfm]}>{body}</Markdown>
            ) : (
              <p className="muted">The section as your coach will read it shows here.</p>
            )}
          </div>
        </section>
      </div>
      <div className={styles.actionBar}>
        {save.isError && <span className={styles.error}>{problemText(save.error)}</span>}
        <span className="caption muted">⌘S or Ctrl S saves</span>
        <Button
          variant="ghost"
          onClick={() => {
            leave.allow();
            onDone();
          }}
        >
          {dirty ? 'Discard' : 'Back'}
        </Button>
        <Button variant="primary" disabled={!dirty || save.isPending} onClick={() => save.mutate()}>
          {save.isPending ? 'Saving…' : 'Save'}
        </Button>
      </div>
    </div>
  );
}

function HistoryView({ section }: { section: Section }) {
  const versions = useVersions(section.id!);
  const [params, setParams] = useSearchParams();
  const navigate = useNavigate();
  const client = useQueryClient();
  const sideBySideOn = params.get('side') === '1';
  const list = [...(versions.data?.versions ?? [])].sort((a, b) => (b.version ?? 0) - (a.version ?? 0));
  const picked = list.find((v) => String(v.version) === params.get('v')) ?? list[0];
  const before = picked ? list.find((v) => (v.version ?? 0) < (picked.version ?? 0)) : undefined;
  const current = list[0]?.version;

  const restore = useMutation({
    mutationFn: async (version: number) =>
      data(
        await api.POST('/api/v1/context/sections/{id}/versions/{version}/restore', {
          params: { path: { id: section.id!, version } },
        }),
      ),
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: contextKeys.versions(section.id!) });
      await client.invalidateQueries({ queryKey: contextKeys.sections });
      void navigate(`/you/coach/${section.id}?view=history`, { replace: true });
    },
  });

  const set = (key: string, value: string | null) => {
    const p = new URLSearchParams(params);
    if (value == null) p.delete(key);
    else p.set(key, value);
    setParams(p, { replace: true });
  };

  if (versions.isPending) return <p className="muted">Loading the history…</p>;
  if (versions.isError) return <p className="muted">The history couldn’t load.</p>;

  return (
    <div className={styles.history}>
      <ol className={styles.versions} aria-label="Versions">
        {list.map((version) => (
          <li key={version.version}>
            <button
              type="button"
              className={styles.version}
              aria-current={version === picked ? 'true' : undefined}
              onClick={() => set('v', String(version.version))}
            >
              <span className={styles.versionName}>
                Version {version.version}
                {version.version === current && <span className="caption muted"> · current</span>}
              </span>
              <span className="caption muted">
                {version.changedAt ? timeFormat.format(new Date(version.changedAt)) : ''} ·{' '}
                {CHANGED_BY[version.changedBy ?? 'USER'] ?? ''}
              </span>
            </button>
          </li>
        ))}
      </ol>
      {picked && (
        <GlassCard className={styles.card} aria-label={`Version ${picked.version}`}>
          <header className={styles.diffHead}>
            <div className={styles.grow}>
              <h3>
                {before ? `Version ${before.version} → ${picked.version}` : `Version ${picked.version}`}
              </h3>
              <DiffSummary before={before} after={picked} />
            </div>
            {before && (
              <Segmented
                label="Layout"
                size="small"
                segments={[
                  { value: 'one', label: 'One column' },
                  { value: 'side', label: 'Side by side' },
                ]}
                value={sideBySideOn ? 'side' : 'one'}
                onChange={(value) => set('side', value === 'side' ? '1' : null)}
              />
            )}
            {picked.version !== current && (
              <Button
                icon={<History aria-hidden />}
                disabled={restore.isPending}
                onClick={() => restore.mutate(picked.version!)}
              >
                Restore this version
              </Button>
            )}
          </header>
          {restore.isError && <p className={styles.error}>{problemText(restore.error)}</p>}
          {before ? (
            <Diff before={before} after={picked} side={sideBySideOn} />
          ) : (
            <>
              <p className="muted">Where this section started.</p>
              <div className={styles.prose}>
                <Markdown remarkPlugins={[remarkGfm]}>{picked.bodyMd ?? ''}</Markdown>
              </div>
            </>
          )}
        </GlassCard>
      )}
    </div>
  );
}

function DiffSummary({ before, after }: { before?: SectionVersion; after: SectionVersion }) {
  if (!before) return null;
  const { added, removed } = counts(diffLines(before.bodyMd ?? '', after.bodyMd ?? ''));
  const parts = [];
  if (before.title !== after.title) parts.push(`Title: ${before.title} → ${after.title}`);
  if (before.status !== after.status) parts.push(`${statusOf(before).label} → ${statusOf(after).label}`);
  parts.push(added || removed ? `${added} lines added, ${removed} removed` : 'The text didn’t change.');
  return <p className="muted">{parts.join(' · ')}</p>;
}

function Diff({ before, after, side }: { before: SectionVersion; after: SectionVersion; side: boolean }) {
  const lines = diffLines(before.bodyMd ?? '', after.bodyMd ?? '');
  if (side) {
    return (
      <div className={styles.sideDiff} role="table" aria-label="Changes side by side">
        <div role="row" className={styles.sideHead}>
          <span role="columnheader" className="label">
            Version {before.version}
          </span>
          <span role="columnheader" className="label">
            Version {after.version}
          </span>
        </div>
        {sideBySide(lines).map((row, index) => (
          <div role="row" key={index} className={styles.sideRow}>
            <span role="cell" className={row.before && row.kind !== 'same' ? styles.removed : styles.same}>
              {row.before ? <Pieces pieces={row.before} /> : null}
            </span>
            <span role="cell" className={row.after && row.kind !== 'same' ? styles.added : styles.same}>
              {row.after ? <Pieces pieces={row.after} /> : null}
            </span>
          </div>
        ))}
      </div>
    );
  }
  return (
    <ol className={styles.oneDiff} aria-label="Changes">
      {oneColumn(lines).map((line, index) => (
        <li key={index} className={styles[line.kind]}>
          <span className={styles.sign} aria-label={line.kind === 'same' ? undefined : line.kind}>
            {line.kind === 'added' ? '+' : line.kind === 'removed' ? '−' : ''}
          </span>
          <Pieces pieces={line.pieces} />
        </li>
      ))}
    </ol>
  );
}

function Pieces({ pieces }: { pieces: Piece[] }) {
  return (
    <span className={styles.lineText}>
      {pieces.map((piece, index) => (piece.changed ? <strong key={index}>{piece.text}</strong> : piece.text))}
      {pieces.every((p) => !p.text) && ' '}
    </span>
  );
}

function problemText(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 409)
      return 'This section changed somewhere else. Reload to see the latest, then try again.';
    const body = error.body as { detail?: unknown } | undefined;
    if (typeof body?.detail === 'string') return body.detail;
    return 'That couldn’t be saved. Try again.';
  }
  return 'That couldn’t be saved. Check your connection.';
}
