import { Link, useSearchParams } from 'react-router';
import { useState } from 'react';
import { FileUp, Pencil, Plus, Smartphone } from 'lucide-react';
import { ApiError } from '../../api/client';
import type { BlockGrid, BlockItem, NextSession } from '../../api/types';
import { usePanel } from '../../shell/panel';
import { Bar } from '../../ui/Bar';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { TableActions } from '../../ui/TableActions';
import { BlockGridTable } from './BlockGridTable';
import { useBlockGrid, useBlocks, useNextSession } from './data';
import { blockStatus, percent, volumeText } from './format';
import { symbol, useGymUnit } from './units';
import { gridToDelimited } from './grid';
import { Reports } from './Reports';
import { SessionsTable } from './SessionsTable';
import { MoneyDesk } from '../money/MoneyPage';
import styles from './Train.module.css';
import { WorkoutDetails } from './WorkoutDetails';
import { WorkoutAppImport } from './WorkoutAppImport';
import { SessionActionButtons, SessionCard, useSessionActions } from './SessionActions';
import { useSessionCatalog, useSessionMenu, usesBlocks } from './sessionMenu';

type View = 'grid' | 'reports' | 'sessions';

const VIEWS: { value: View; label: string }[] = [
  { value: 'grid', label: 'Block grid' },
  { value: 'reports', label: 'Reports' },
  { value: 'sessions', label: 'Sessions' },
];

/**
 * A session category's screen on the desk (WEB.md §4, FR-WEB-09, FR-TRN-46): what's next, then the
 * whole block as a grid, the reports and every session. The block parts show where the category's
 * types record weight and reps; otherwise it's the category's sessions. The live session stays on
 * the phone (FR-WEB-08). The address holds the category, the view and the block, so a refresh or a
 * shared tab lands in the same place.
 */
export default function TrainPage() {
  const [params, setParams] = useSearchParams();
  const view: View = VIEWS.some((v) => v.value === params.get('view'))
    ? (params.get('view') as View)
    : 'grid';
  const blockId = params.get('block');
  const blocks = useBlocks();
  const grid = useBlockGrid(blockId);
  const next = useNextSession();
  const menu = useSessionMenu();
  const catalog = useSessionCatalog();
  const key = params.get('category') ?? menu.data?.categories?.[0]?.key;
  const category = catalog.data?.categories?.find((c) => c.key === key && !c.archived);
  const title = category?.name ?? 'Train';
  const [importing, setImporting] = useState(false);
  const actions = useSessionActions(
    category,
    menu.data?.categories?.find((item) => item.key === key),
  );

  const update = (change: (next: URLSearchParams) => void) => {
    const nextParams = new URLSearchParams(params);
    change(nextParams);
    setParams(nextParams, { replace: true });
  };

  const list = sortedBlocks(blocks.data?.blocks ?? []);
  const noBlock = grid.error instanceof ApiError && grid.error.status === 404;
  const shownBlockId = blockId ?? grid.data?.blockId ?? null;

  if (!usesBlocks(category)) {
    const typeIds = new Set((category?.types ?? []).flatMap((t) => (t.id ? [t.id] : [])));
    return (
      <Page title={title}>
        <div className={styles.train}>
          {category && <SessionCard category={category} actions={actions} />}
          {/* A category whose panel is Money shows the Money screen above its sessions (FR-MON-13). */}
          {category?.panel === 'money' && <MoneyDesk />}
          <SessionsTable typeIds={typeIds} />
        </div>
      </Page>
    );
  }

  return (
    <Page
      title={title}
      actions={
        <>
          {category && <SessionActionButtons actions={actions} />}
          <Link to="/train/blocks/new" className={styles.linkAction}>
            <Plus aria-hidden />
            New block
          </Link>
          <Button icon={<FileUp aria-hidden />} onClick={() => setImporting(true)}>
            Import from another app
          </Button>
          {importing && <WorkoutAppImport onClose={() => setImporting(false)} />}
        </>
      }
      context={
        list.length > 1 && (
          <label className={styles.blockPicker}>
            <span className="visually-hidden">Block</span>
            <select
              value={shownBlockId ?? ''}
              onChange={(event) => update((p) => p.set('block', event.target.value))}
            >
              {list.map((block) => (
                <option key={block.id} value={block.id}>
                  {block.name} · {blockStatus(block.status, block.endedAt)}
                </option>
              ))}
            </select>
          </label>
        )
      }
    >
      <div className={styles.train}>
        <div className={styles.topRow}>
          {/* The block you're in, then what's next to its right. */}
          {grid.data && <BlockCard grid={grid.data} block={list.find((b) => b.id === grid.data.blockId)} />}
          <NextSessionCard next={next.data} loading={next.isPending} failed={next.isError} />
        </div>
        {noBlock ? null : (
          <>
            <Segmented
              label="View"
              segments={VIEWS}
              value={view}
              onChange={(value) =>
                update((p) => (value === 'grid' ? p.delete('view') : p.set('view', value)))
              }
            />
            {view === 'grid' && <GridCard grid={grid.data} loading={grid.isPending} failed={grid.isError} />}
            {view === 'reports' && <Reports blockId={shownBlockId} />}
            {view === 'sessions' && <SessionsTable />}
          </>
        )}
      </div>
    </Page>
  );
}

/** The running block first, then planned, then finished, newest first within each. */
export function sortedBlocks(blocks: BlockItem[]): BlockItem[] {
  const rank = { ACTIVE: 0, PLANNED: 1, COMPLETED: 2 } as const;
  return [...blocks].sort(
    (a, b) =>
      (rank[a.status ?? 'COMPLETED'] ?? 3) - (rank[b.status ?? 'COMPLETED'] ?? 3) ||
      (b.startDate ?? '').localeCompare(a.startDate ?? ''),
  );
}

function NextSessionCard({
  next,
  loading,
  failed,
}: {
  next?: NextSession;
  loading: boolean;
  failed: boolean;
}) {
  const panel = usePanel();
  const unit = useGymUnit();
  const openWorkout = (id: string, label: string) =>
    panel.showDetails({ key: `workout:${id}`, label, content: <WorkoutDetails id={id} /> });

  if (loading) return <GlassCard className={styles.card} aria-busy="true" />;
  if (failed || !next) {
    return (
      <GlassCard className={styles.card}>
        <p className="muted">What’s next couldn’t load.</p>
      </GlassCard>
    );
  }
  if (next.activeWorkoutId) {
    return (
      <GlassCard hero className={styles.card} aria-labelledby="next-title">
        <h2 id="next-title" className="label">
          Session under way
        </h2>
        <p className={styles.nextName}>{next.name}</p>
        <p className="muted">
          <Smartphone aria-hidden className={styles.inlineIcon} /> It’s running on your phone. Pick up where
          you left off there.
        </p>
        <div>
          <Button onClick={() => openWorkout(next.activeWorkoutId!, next.name ?? 'Session')}>
            See it so far
          </Button>
        </div>
      </GlassCard>
    );
  }
  if (next.blockComplete) {
    return (
      <GlassCard hero className={styles.card} aria-labelledby="next-title">
        <h2 id="next-title" className="label">
          Block complete
        </h2>
        <p className={styles.nextName}>{next.blockName}</p>
        <p className="muted">Every session of {next.blockName} is done. Copy it to start the next block.</p>
        {next.blockId && (
          <div>
            <Link to={`/train/blocks/new?copy=${next.blockId}`} className={styles.linkAction}>
              Copy {next.blockName}
            </Link>
          </div>
        )}
      </GlassCard>
    );
  }
  if (!next.name) {
    return (
      <GlassCard hero className={styles.card} aria-labelledby="next-title">
        <h2 id="next-title" className="label">
          No block yet
        </h2>
        <p className="muted">Build a block of sessions to train from, or import your gym log.</p>
        <div>
          <Link to="/train/blocks/new" className={styles.linkAction}>
            <Plus aria-hidden />
            Build a block
          </Link>
        </div>
      </GlassCard>
    );
  }
  return (
    <GlassCard hero className={styles.card} aria-labelledby="next-title">
      <h2 id="next-title" className="label">
        Next session
      </h2>
      <p className={styles.nextName}>
        {next.name} · week {next.weekNo ?? 1}
      </p>
      <p className="muted">
        {next.blockName} · {next.exercises ?? 0} exercises · {next.sets ?? 0} sets
      </p>
      {next.volumeToBeat != null && (
        <p className={styles.toBeat}>
          <span className="label">Volume to beat</span>
          <strong>{volumeText(next.volumeToBeat, unit)}</strong>
        </p>
      )}
      <div className={styles.nextActions}>
        <span className="caption muted">
          <Smartphone aria-hidden className={styles.inlineIcon} /> Start it on your phone
        </span>
        {next.previousSessionId && (
          <Button variant="ghost" onClick={() => openWorkout(next.previousSessionId!, `Last ${next.name}`)}>
            Last time
          </Button>
        )}
      </div>
    </GlassCard>
  );
}

function BlockCard({ grid, block }: { grid: BlockGrid; block?: BlockItem }) {
  const done = grid.sessionsDone ?? 0;
  const planned = grid.sessionsPlanned ?? 0;
  const week = currentWeek(grid);
  const unit = useGymUnit();
  return (
    <GlassCard className={styles.card} aria-labelledby="block-title">
      <header className={styles.cardHead}>
        <h2 id="block-title" className={`label ${styles.grow}`}>
          {grid.status === 'ACTIVE' ? 'This block' : 'Block'}
        </h2>
        {grid.blockId && (
          <Link to={`/train/blocks/${grid.blockId}/edit`} className={styles.linkAction}>
            <Pencil aria-hidden />
            Edit
          </Link>
        )}
      </header>
      <p className={styles.nextName}>{grid.name}</p>
      <p className="muted">
        {grid.status === 'ACTIVE' && week != null ? `Week ${week} of ${grid.weeks}` : `${grid.weeks} weeks`}
        {block && ` · ${blockStatus(block.status, block.endedAt)}`}
      </p>
      <Bar value={planned ? done / planned : 0} label={`${done} of ${planned} sessions done`} />
      <p className="caption muted">
        {done} of {planned} sessions done
      </p>
      <p>
        {grid.previousBlockVolume == null
          ? `Block volume so far: ${volumeText(grid.blockVolume, unit)}`
          : `${volumeText(grid.blockVolume, unit)} against ${volumeText(grid.previousBlockVolume, unit)} last block (${percent(
              grid.blockPercentChange,
            )})`}
      </p>
    </GlassCard>
  );
}

/** The latest week with a session done or under way. */
function currentWeek(grid: BlockGrid): number | null {
  const weeks = (grid.sessions ?? []).flatMap((s) =>
    (s.cells ?? []).filter((c) => c.status !== 'NOT_DONE').map((c) => c.week ?? 0),
  );
  return weeks.length ? Math.max(...weeks) : null;
}

function GridCard({ grid, loading, failed }: { grid?: BlockGrid; loading: boolean; failed: boolean }) {
  const unit = useGymUnit();
  if (loading) return <GlassCard aria-busy="true">Loading the block…</GlassCard>;
  if (failed || !grid) return <GlassCard>The block grid couldn’t load.</GlassCard>;
  return (
    <GlassCard className={styles.card} aria-labelledby="grid-title">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="grid-title">Block grid</h2>
          <p className="muted">Volume ({symbol(unit)}) · change on the week before</p>
        </div>
        <TableActions
          text={(separator) => gridToDelimited(grid, separator, unit)}
          fileName="relentless-block"
        />
      </header>
      <BlockGridTable key={grid.blockId} grid={grid} />
      <p className="caption muted">
        ▲ up on the week before · ▼ down · week 1 compares with the last block. Open a session for its
        exercises, a cell for that session, and an exercise for its history.
      </p>
    </GlassCard>
  );
}
