import { useEffect, useMemo, useReducer, useRef, useState, type DragEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams, useSearchParams } from 'react-router';
import {
  Copy,
  CopyPlus,
  GripVertical,
  Layers,
  ListPlus,
  Minus,
  Plus,
  Search,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { api, ApiError, data } from '../../api/client';
import type { BlockItem } from '../../api/types';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { IconButton } from '../../ui/IconButton';
import { useLeaveGuard } from '../../ui/useLeaveGuard';
import { Page } from '../../ui/Page';
import {
  EQUIPMENT,
  GROUP_ORDER,
  MAX_EXERCISES,
  MAX_SESSIONS,
  MAX_SETS,
  MAX_WEEKS,
  emptyState,
  fromBlock,
  fromDraft,
  groupLabel,
  libraryGroups,
  reduce,
  toRequest,
  type BuilderItem,
  type BuilderSession,
  type BuilderState,
  type ExerciseItem,
} from './builder';
import styles from './Builder.module.css';
import { useBlocks } from './data';
import { blockStatus } from './format';
import { sortedBlocks } from './TrainPage';

const DRAG_TYPE = 'application/x-relentless-exercise';

/**
 * The block builder at full width (WEB.md §4, FR-WEB-09): the exercise library on the left to drag
 * from, the block in the middle with each session's exercises as rows edited in place. Rows move by
 * dragging or with Alt and the arrow keys, and copy and paste between sessions. Nothing is saved until
 * Save block, as on the phone.
 */
export default function BlockBuilderPage() {
  const { id } = useParams();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const client = useQueryClient();
  const blocks = useBlocks();
  const library = useLibrary();
  const [state, dispatch] = useReducer(reduce, undefined, emptyState);
  const [choosing, setChoosing] = useState(!id && !params.get('copy'));
  const [selected, setSelected] = useState<string | null>(null);
  const loaded = useRef<string | null>(null);

  const byId = useMemo(
    () => new Map((library.data?.exercises ?? []).map((e) => [e.id ?? '', e] as const)),
    [library.data],
  );
  const allBlocks = sortedBlocks(blocks.data?.blocks ?? []);
  const source = id ?? params.get('copy');
  const sourceBlock = allBlocks.find((b) => b.id === source);

  // Fills the builder once from the block being edited or copied, when it and the library are in.
  useEffect(() => {
    if (!source || !sourceBlock || !library.data || loaded.current === source) return;
    loaded.current = source;
    dispatch({ type: 'load', state: fromBlock(sourceBlock, byId, !id) });
  }, [source, sourceBlock, library.data, byId, id]);

  // Leaving with changes asks first; nothing is kept in the browser (FR-WEB-11).
  const leave = useLeaveGuard(state.dirty);

  const running = allBlocks.find((b) => b.status === 'ACTIVE' && b.id !== state.blockId);
  const save = useMutation({
    mutationFn: async () => {
      const body = toRequest(state, running != null);
      return state.blockId
        ? data(await api.PUT('/api/v1/blocks/{id}', { params: { path: { id: state.blockId } }, body }))
        : data(await api.POST('/api/v1/blocks', { body }));
    },
    onSuccess: async (saved) => {
      dispatch({ type: 'saved' });
      leave.allow();
      await client.invalidateQueries({ queryKey: ['train'] });
      void navigate(`/train?block=${saved.id}`);
    },
  });

  const draft = useMutation({
    mutationFn: async ({ key }: { key: string; name: string }) =>
      data(await api.POST('/api/v1/blocks/templates/{key}/draft', { params: { path: { key } } })),
    onSuccess: (result, { name }) => {
      dispatch({ type: 'load', state: fromDraft(result, name) });
      void client.invalidateQueries({ queryKey: ['train', 'exercises'] });
      setChoosing(false);
    },
  });

  const title = id ? 'Edit block' : 'New block';
  if (id && blocks.isSuccess && !sourceBlock) {
    return (
      <Page title={title}>
        <GlassCard>That block couldn’t be found.</GlassCard>
      </Page>
    );
  }

  if (choosing) {
    return (
      <Page title={title}>
        <StartChooser
          blocks={allBlocks}
          drafting={draft.isPending ? (draft.variables?.key ?? null) : null}
          failed={draft.isError}
          onSplit={(key, name) => draft.mutate({ key, name })}
          onCopy={(block) => {
            loaded.current = block.id ?? null;
            dispatch({ type: 'load', state: fromBlock(block, byId, true) });
            setChoosing(false);
          }}
          onScratch={() => {
            dispatch({ type: 'load', state: emptyState() });
            setChoosing(false);
          }}
        />
      </Page>
    );
  }

  const target =
    selected && state.sessions.some((s) => s.key === selected) ? selected : state.sessions[0]!.key;
  const addToSession = (exercise: ExerciseItem, session = target) => {
    const into = state.sessions.find((s) => s.key === session);
    dispatch({ type: 'addExercise', exercise, to: { session, index: into?.items.length ?? 0 } });
  };

  return (
    <Page
      title={title}
      context={
        state.copiedFrom && (
          <span className="muted">
            Copied from{' '}
            {state.copiedFromName ??
              allBlocks.find((b) => b.id === state.copiedFrom)?.name ??
              'another block'}
          </span>
        )
      }
    >
      <div className={styles.builder}>
        <Library
          exercises={library.data?.exercises ?? []}
          loading={library.isPending}
          targetName={state.sessions.find((s) => s.key === target)?.name ?? ''}
          onAdd={(exercise) => addToSession(exercise)}
        />
        <div className={styles.middle}>
          <BlockHeader state={state} dispatch={dispatch} running={running} canCopy={state.blockId != null} />
          {state.sessions.map((session, index) => (
            <SessionCard
              key={session.key}
              session={session}
              index={index}
              count={state.sessions.length}
              selected={session.key === target}
              clipboard={state.clipboard.length}
              dispatch={dispatch}
              onSelect={() => setSelected(session.key)}
              onDropExercise={(exercise, at) =>
                dispatch({ type: 'addExercise', exercise, to: { session: session.key, index: at } })
              }
              library={byId}
            />
          ))}
          <div>
            <Button
              icon={<Plus aria-hidden />}
              disabled={state.sessions.length >= MAX_SESSIONS}
              onClick={() => dispatch({ type: 'addSession' })}
            >
              Add a session
            </Button>
          </div>
          {leave.prompt}
          <div className={styles.actionBar}>
            {save.isError && <span className={styles.error}>{problemText(save.error)}</span>}
            <span className="muted">{state.dirty ? 'Not saved yet' : 'No changes'}</span>
            <Button
              variant="ghost"
              onClick={() => {
                leave.allow();
                void navigate('/train');
              }}
            >
              {state.dirty ? 'Discard' : 'Back'}
            </Button>
            <Button variant="primary" disabled={save.isPending || !state.dirty} onClick={() => save.mutate()}>
              {save.isPending ? 'Saving…' : 'Save block'}
            </Button>
          </div>
        </div>
      </div>
    </Page>
  );
}

function useLibrary() {
  return useQuery({
    queryKey: ['train', 'exercises'],
    queryFn: async () => data(await api.GET('/api/v1/exercises')),
    staleTime: 5 * 60_000,
  });
}

function useTemplates() {
  return useQuery({
    queryKey: ['train', 'templates'],
    queryFn: async () => data(await api.GET('/api/v1/blocks/templates')),
    staleTime: 60 * 60_000,
  });
}

function problemText(error: unknown): string {
  if (error instanceof ApiError) {
    const body = error.body as { detail?: unknown; title?: unknown } | undefined;
    if (typeof body?.detail === 'string') return body.detail;
    if (typeof body?.title === 'string') return body.title;
    return error.status >= 500 ? 'The server couldn’t save it. Try again.' : 'That couldn’t be saved.';
  }
  return 'That couldn’t be saved. Check your connection.';
}

function StartChooser({
  blocks,
  drafting,
  failed,
  onSplit,
  onCopy,
  onScratch,
}: {
  blocks: BlockItem[];
  drafting: string | null;
  failed: boolean;
  onSplit: (key: string, name: string) => void;
  onCopy: (block: BlockItem) => void;
  onScratch: () => void;
}) {
  const templates = useTemplates();
  return (
    <div className={styles.chooser}>
      <GlassCard className={styles.card} aria-labelledby="split-title">
        <h2 id="split-title">Start from a split</h2>
        <p className="muted">
          Pick a standard split to fill in the sessions and exercises. You can change anything before you
          save.
        </p>
        {failed && <p className={styles.error}>That split couldn’t be filled in. Try again.</p>}
        <ul className={styles.choices}>
          {(templates.data?.templates ?? []).map((t) => (
            <li key={t.key}>
              <button
                type="button"
                className={styles.choice}
                disabled={drafting != null}
                onClick={() => onSplit(t.key!, t.name ?? '')}
              >
                <span className={styles.choiceName}>{drafting === t.key ? 'Filling it in…' : t.name}</span>
                <span className="caption muted">
                  {t.sessions?.length ?? 0} sessions · {t.sessions?.map((s) => s.name).join(', ')}
                </span>
                {t.description && <span className="caption muted">{t.description}</span>}
              </button>
            </li>
          ))}
        </ul>
      </GlassCard>
      <div className={styles.chooserSide}>
        {blocks.length > 0 && (
          <GlassCard className={styles.card} aria-labelledby="copy-title">
            <h2 id="copy-title">Copy one of your blocks</h2>
            <p className="muted">
              Run a block again with small changes. The copy keeps its sessions, exercises and sets, and
              starts fresh.
            </p>
            <ul className={styles.choices}>
              {blocks.map((block) => (
                <li key={block.id}>
                  <button type="button" className={styles.choice} onClick={() => onCopy(block)}>
                    <span className={styles.choiceName}>{block.name}</span>
                    <span className="caption muted">
                      {block.weeks} weeks · {blockStatus(block.status, block.endedAt)}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </GlassCard>
        )}
        <GlassCard className={styles.card} aria-labelledby="scratch-title">
          <h2 id="scratch-title">Start from scratch</h2>
          <p className="muted">
            One empty session to fill from the library. Add up to {MAX_SESSIONS} sessions.
          </p>
          <div>
            <Button icon={<ListPlus aria-hidden />} onClick={onScratch}>
              Start from scratch
            </Button>
          </div>
        </GlassCard>
        {/* INTEGRATION(M11): the coach's block interview (FR-TRN-31) in the side panel, filling the builder as it goes */}
        <GlassCard className={styles.card} aria-labelledby="coach-build-title">
          <h2 id="coach-build-title">
            <Sparkles aria-hidden className={styles.inlineIcon} /> Build it with the coach
          </h2>
          <p className="muted">
            A few quick questions, then a block to review. For now, this is on your phone.
          </p>
        </GlassCard>
      </div>
    </div>
  );
}

function Library({
  exercises,
  loading,
  targetName,
  onAdd,
}: {
  exercises: ExerciseItem[];
  loading: boolean;
  targetName: string;
  onAdd: (exercise: ExerciseItem) => void;
}) {
  const [query, setQuery] = useState('');
  const [group, setGroup] = useState<string | null>(null);
  const [equipment, setEquipment] = useState<string | null>(null);
  const groups = libraryGroups(exercises, query, group, equipment);
  const present = new Set(exercises.flatMap((e) => (e.muscles ?? []).map((m) => m.groupKey ?? '')));
  const groupKeys = [
    ...GROUP_ORDER.filter((g) => present.has(g)),
    ...[...present].filter((g) => g && !GROUP_ORDER.includes(g)),
  ];

  return (
    <aside className={styles.library} aria-label="Exercise library">
      <label className={styles.search}>
        <Search aria-hidden />
        <span className="visually-hidden">Search the library</span>
        <input
          type="search"
          placeholder="Search exercises"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
        />
      </label>
      <div className={styles.chips} role="group" aria-label="Muscle group">
        {groupKeys.map((key) => (
          <button
            key={key}
            type="button"
            className={styles.chip}
            aria-pressed={group === key}
            onClick={() => setGroup(group === key ? null : key)}
          >
            {groupLabel(key)}
          </button>
        ))}
      </div>
      <div className={styles.chips} role="group" aria-label="Equipment">
        {EQUIPMENT.map((kind) => (
          <button
            key={kind.value}
            type="button"
            className={styles.chip}
            aria-pressed={equipment === kind.value}
            onClick={() => setEquipment(equipment === kind.value ? null : kind.value)}
          >
            {kind.label}
          </button>
        ))}
      </div>
      <p className="caption muted">
        Drag onto a session, or press Enter to add to {targetName || 'the selected session'}.
      </p>
      <div className={styles.libraryList}>
        {loading && <p className="muted">Loading the library…</p>}
        {!loading && groups.length === 0 && <p className="muted">No exercises match.</p>}
        {groups.map(({ group: key, exercises: list }) => (
          <section key={key} aria-label={groupLabel(key)}>
            <h3 className="label">{groupLabel(key)}</h3>
            <ul className={styles.exerciseList}>
              {list.map((exercise) => (
                <li key={exercise.id}>
                  <button
                    type="button"
                    className={styles.exercise}
                    draggable
                    onDragStart={(event) => {
                      event.dataTransfer.setData(DRAG_TYPE, JSON.stringify(exercise));
                      event.dataTransfer.effectAllowed = 'copy';
                    }}
                    onClick={() => onAdd(exercise)}
                    title={`Add to ${targetName}`}
                  >
                    <span>{exercise.name}</span>
                    <span className="caption muted">
                      {EQUIPMENT.find((k) => k.value === exercise.equipment)?.label ?? ''}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </section>
        ))}
      </div>
    </aside>
  );
}

type Dispatch = (action: Parameters<typeof reduce>[1]) => void;

function BlockHeader({
  state,
  dispatch,
  running,
  canCopy,
}: {
  state: BuilderState;
  dispatch: Dispatch;
  running: BlockItem | undefined;
  canCopy: boolean;
}) {
  return (
    <GlassCard className={styles.card} aria-label="Block">
      <div className={styles.headerRow}>
        <label className={styles.field}>
          <span className="label">Block name</span>
          <input
            className={styles.input}
            value={state.name}
            maxLength={60}
            onChange={(event) => dispatch({ type: 'name', name: event.target.value })}
          />
        </label>
        <div className={styles.field}>
          <span className="label" id="weeks-label">
            Weeks
          </span>
          <Stepper
            labelledBy="weeks-label"
            value={state.weeks}
            min={1}
            max={MAX_WEEKS}
            unit="weeks"
            onChange={(weeks) => dispatch({ type: 'weeks', weeks })}
          />
        </div>
        {canCopy && (
          <Button icon={<CopyPlus aria-hidden />} onClick={() => dispatch({ type: 'copyAsNew' })}>
            Copy as a new block
          </Button>
        )}
      </div>
      <ol className={styles.weeks} aria-label="Weeks">
        {Array.from({ length: state.weeks }, (_, i) => (
          <li key={i}>Week {i + 1}</li>
        ))}
      </ol>
      {state.blockId == null && running && (
        <label className={styles.toggle}>
          <input
            type="checkbox"
            checked={state.startNow}
            onChange={(event) => dispatch({ type: 'startNow', on: event.target.checked })}
          />
          <span>
            <strong>Start it now</strong>
            <span className="muted">
              {' '}
              ·{' '}
              {state.startNow
                ? `Ends ${running.name} today. Its logged sessions stay.`
                : `Saved as planned. ${running.name} carries on.`}
            </span>
          </span>
        </label>
      )}
      {/* INTEGRATION(M11): each session's estimated length and the weekly sets by muscle group, from the engine (WEB.md §4) */}
    </GlassCard>
  );
}

function SessionCard({
  session,
  index,
  count,
  selected,
  clipboard,
  dispatch,
  onSelect,
  onDropExercise,
  library,
}: {
  session: BuilderSession;
  index: number;
  count: number;
  selected: boolean;
  clipboard: number;
  dispatch: Dispatch;
  onSelect: () => void;
  onDropExercise: (exercise: ExerciseItem, at: number) => void;
  library: Map<string, ExerciseItem>;
}) {
  const [picked, setPicked] = useState<Set<string>>(new Set());
  const [over, setOver] = useState<number | null>(null);
  const full = session.items.length >= MAX_EXERCISES;

  const accepts = (event: DragEvent) =>
    event.dataTransfer.types.includes(DRAG_TYPE) || event.dataTransfer.types.includes(ROW_TYPE);
  const onDragOver = (event: DragEvent, at: number) => {
    if (!accepts(event)) return;
    event.preventDefault();
    event.dataTransfer.dropEffect = event.dataTransfer.types.includes(ROW_TYPE) ? 'move' : 'copy';
    setOver(at);
  };
  const onDrop = (event: DragEvent, at: number) => {
    setOver(null);
    const row = event.dataTransfer.getData(ROW_TYPE);
    if (row) {
      event.preventDefault();
      const { session: from, item } = JSON.parse(row) as { session: string; item: string };
      dispatch({ type: 'move', session: from, item, to: { session: session.key, index: at } });
      return;
    }
    const exercise = event.dataTransfer.getData(DRAG_TYPE);
    if (exercise) {
      event.preventDefault();
      onDropExercise(JSON.parse(exercise) as ExerciseItem, at);
    }
  };

  return (
    <GlassCard
      className={`${styles.card} ${selected ? styles.selected : ''}`}
      aria-label={session.name}
      onFocusCapture={onSelect}
      onPointerDown={onSelect}
    >
      <header className={styles.sessionHead}>
        <label className={styles.sessionName}>
          <span className="visually-hidden">Session {index + 1} name</span>
          <input
            className={styles.input}
            value={session.name}
            maxLength={40}
            onChange={(event) =>
              dispatch({ type: 'renameSession', session: session.key, name: event.target.value })
            }
          />
        </label>
        <span className="caption muted">
          {session.items.length} exercises · {session.items.reduce((n, i) => n + i.sets, 0)} sets
        </span>
        <span className={styles.grow} />
        {picked.size > 0 && (
          <Button
            icon={<Copy aria-hidden />}
            onClick={() => {
              dispatch({ type: 'copy', session: session.key, items: [...picked] });
              setPicked(new Set());
            }}
          >
            Copy {picked.size}
          </Button>
        )}
        {clipboard > 0 && (
          <Button
            icon={<Layers aria-hidden />}
            disabled={full}
            onClick={() => dispatch({ type: 'paste', session: session.key })}
          >
            Paste {clipboard}
          </Button>
        )}
        <IconButton
          label="Move session up"
          disabled={index === 0}
          onClick={() => dispatch({ type: 'moveSession', session: session.key, by: -1 })}
        >
          <span aria-hidden>↑</span>
        </IconButton>
        <IconButton
          label="Move session down"
          disabled={index === count - 1}
          onClick={() => dispatch({ type: 'moveSession', session: session.key, by: 1 })}
        >
          <span aria-hidden>↓</span>
        </IconButton>
        <IconButton
          label="Duplicate session"
          disabled={count >= MAX_SESSIONS}
          onClick={() => dispatch({ type: 'duplicateSession', session: session.key })}
        >
          <CopyPlus aria-hidden />
        </IconButton>
        <IconButton
          label="Remove session"
          onClick={() => dispatch({ type: 'removeSession', session: session.key })}
        >
          <Trash2 aria-hidden />
        </IconButton>
      </header>
      <div className={styles.tableScroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col" className={styles.narrow}>
                <span className="visually-hidden">Move</span>
              </th>
              <th scope="col" className={styles.narrow}>
                <span className="visually-hidden">Select</span>
              </th>
              <th scope="col">Exercise</th>
              <th scope="col">Sets</th>
              <th scope="col">Reps</th>
              <th scope="col">Rest (s)</th>
              <th
                scope="col"
                title="Rest after each set: the timer runs after each set unless its Rest tick is turned off"
              >
                Rest after
              </th>
              <th scope="col">Start (kg)</th>
              <th scope="col" title="Superset with the next exercise">
                Superset
              </th>
              <th scope="col">Notes</th>
              <th scope="col" className={styles.narrow}>
                <span className="visually-hidden">Remove</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {session.items.map((item, at) => (
              <Row
                key={item.key}
                item={item}
                session={session}
                at={at}
                picked={picked.has(item.key)}
                over={over === at}
                onPick={(on) =>
                  setPicked((current) => {
                    const next = new Set(current);
                    if (on) next.add(item.key);
                    else next.delete(item.key);
                    return next;
                  })
                }
                dispatch={dispatch}
                onDragOver={(event) => onDragOver(event, at)}
                onDrop={(event) => onDrop(event, at)}
                equipment={library.get(item.exerciseId)?.equipment}
              />
            ))}
            <tr
              className={`${styles.dropRow} ${over === session.items.length ? styles.over : ''}`}
              onDragOver={(event) => onDragOver(event, session.items.length)}
              onDragLeave={() => setOver(null)}
              onDrop={(event) => onDrop(event, session.items.length)}
            >
              <td colSpan={10}>
                {full
                  ? `A session holds up to ${MAX_EXERCISES} exercises.`
                  : session.items.length === 0
                    ? 'Drag exercises here from the library, or select this session and press Enter on one.'
                    : 'Drop here to add at the end'}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </GlassCard>
  );
}

const ROW_TYPE = 'application/x-relentless-row';

function Row({
  item,
  session,
  at,
  picked,
  over,
  onPick,
  dispatch,
  onDragOver,
  onDrop,
  equipment,
}: {
  item: BuilderItem;
  session: BuilderSession;
  at: number;
  picked: boolean;
  over: boolean;
  onPick: (on: boolean) => void;
  dispatch: Dispatch;
  onDragOver: (event: DragEvent) => void;
  onDrop: (event: DragEvent) => void;
  equipment: string | undefined;
}) {
  const update = (patch: Partial<BuilderItem>) =>
    dispatch({ type: 'update', session: session.key, item: item.key, patch });
  const last = at === session.items.length - 1;
  return (
    <tr
      className={`${over ? styles.over : ''} ${picked ? styles.picked : ''}`}
      onDragOver={onDragOver}
      onDrop={onDrop}
    >
      <td className={styles.narrow}>
        <button
          type="button"
          className={styles.handle}
          draggable
          aria-label={`Move ${item.name}. Alt and the arrow keys move it up or down`}
          title="Drag to reorder, or Alt and ↑ ↓"
          onDragStart={(event) => {
            event.dataTransfer.setData(ROW_TYPE, JSON.stringify({ session: session.key, item: item.key }));
            event.dataTransfer.effectAllowed = 'move';
          }}
          onKeyDown={(event) => {
            if (!event.altKey || (event.key !== 'ArrowUp' && event.key !== 'ArrowDown')) return;
            event.preventDefault();
            const to = event.key === 'ArrowUp' ? at - 1 : at + 2;
            if (to < 0 || to > session.items.length) return;
            dispatch({
              type: 'move',
              session: session.key,
              item: item.key,
              to: { session: session.key, index: to },
            });
            const handle = event.currentTarget;
            requestAnimationFrame(() => handle.focus());
          }}
        >
          <GripVertical aria-hidden />
        </button>
      </td>
      <td className={styles.narrow}>
        <input
          type="checkbox"
          className={styles.check}
          checked={picked}
          aria-label={`Select ${item.name} to copy`}
          onChange={(event) => onPick(event.target.checked)}
        />
      </td>
      <th scope="row" className={styles.exerciseName}>
        {item.name}
        {equipment && (
          <span className="caption muted"> · {EQUIPMENT.find((k) => k.value === equipment)?.label}</span>
        )}
      </th>
      <td>
        <Stepper
          label={`Sets of ${item.name}`}
          value={item.sets}
          min={1}
          max={MAX_SETS}
          onChange={(sets) => update({ sets })}
          compact
        />
      </td>
      <td>
        <span className={styles.reps}>
          <NumberCell
            label={`Fewest reps of ${item.name}`}
            value={item.repMin}
            onCommit={(repMin) => update({ repMin: repMin ?? item.repMin })}
          />
          <span aria-hidden>–</span>
          <NumberCell
            label={`Most reps of ${item.name}`}
            value={item.repMax}
            onCommit={(repMax) => update({ repMax: repMax ?? item.repMax })}
          />
        </span>
      </td>
      <td>
        <NumberCell
          label={`Rest after each set of ${item.name}, in seconds`}
          value={item.rest}
          placeholder={String(item.defaultRest)}
          step={15}
          onCommit={(rest) => update({ rest })}
        />
      </td>
      <td>
        {/* In a superset only the group's last exercise rests (FR-TRN-05). */}
        <input
          type="checkbox"
          className={styles.check}
          checked={item.restAfter && !item.superset}
          disabled={item.superset}
          aria-label={`Rest after each set of ${item.name}`}
          onChange={(event) => update({ restAfter: event.target.checked })}
        />
      </td>
      <td>
        <NumberCell
          label={`Starting load of ${item.name}, in kg`}
          value={item.startLoad}
          placeholder="–"
          step={0.5}
          decimals
          onCommit={(startLoad) => update({ startLoad })}
        />
      </td>
      <td>
        <input
          type="checkbox"
          className={styles.check}
          checked={item.superset}
          disabled={last && !item.superset}
          aria-label={`Superset ${item.name} with the next exercise`}
          onChange={(event) => update({ superset: event.target.checked })}
        />
      </td>
      <td>
        <input
          className={`${styles.input} ${styles.notes}`}
          value={item.notes}
          maxLength={300}
          aria-label={`Notes on ${item.name}`}
          onChange={(event) => update({ notes: event.target.value })}
        />
      </td>
      <td className={styles.narrow}>
        <IconButton
          label={`Remove ${item.name}`}
          onClick={() => dispatch({ type: 'remove', session: session.key, item: item.key })}
        >
          <Trash2 aria-hidden />
        </IconButton>
      </td>
    </tr>
  );
}

/** A number edited in place; it's applied when you leave the cell or press Enter, and Esc puts it back. */
function NumberCell({
  label,
  value,
  placeholder,
  step = 1,
  decimals = false,
  onCommit,
}: {
  label: string;
  value: number | null;
  placeholder?: string;
  step?: number;
  decimals?: boolean;
  onCommit: (value: number | null) => void;
}) {
  const [text, setText] = useState<string | null>(null);
  const commit = () => {
    if (text == null) return;
    const trimmed = text.trim();
    const parsed =
      trimmed === '' ? null : decimals ? Number.parseFloat(trimmed) : Number.parseInt(trimmed, 10);
    setText(null);
    if (parsed == null || Number.isFinite(parsed)) onCommit(parsed);
  };
  return (
    <input
      className={`${styles.input} ${styles.number}`}
      inputMode={decimals ? 'decimal' : 'numeric'}
      aria-label={label}
      value={text ?? (value == null ? '' : String(value))}
      placeholder={placeholder}
      data-step={step}
      onChange={(event) => setText(event.target.value)}
      onBlur={commit}
      onKeyDown={(event) => {
        if (event.key === 'Enter') commit();
        if (event.key === 'Escape') {
          event.stopPropagation();
          setText(null);
        }
      }}
    />
  );
}

function Stepper({
  label,
  labelledBy,
  value,
  min,
  max,
  unit,
  compact,
  onChange,
}: {
  label?: string;
  labelledBy?: string;
  value: number;
  min: number;
  max: number;
  unit?: string;
  compact?: boolean;
  onChange: (value: number) => void;
}) {
  return (
    <span
      className={`${styles.stepper} ${compact ? styles.compact : ''}`}
      role="spinbutton"
      tabIndex={0}
      aria-label={label}
      aria-labelledby={labelledBy}
      aria-valuenow={value}
      aria-valuemin={min}
      aria-valuemax={max}
      aria-valuetext={unit ? `${value} ${unit}` : String(value)}
      onKeyDown={(event) => {
        const by =
          event.key === 'ArrowUp' || event.key === 'ArrowRight'
            ? 1
            : event.key === 'ArrowDown' || event.key === 'ArrowLeft'
              ? -1
              : 0;
        if (!by) return;
        event.preventDefault();
        onChange(Math.min(max, Math.max(min, value + by)));
      }}
    >
      <button
        type="button"
        tabIndex={-1}
        aria-hidden
        disabled={value <= min}
        onClick={() => onChange(value - 1)}
      >
        <Minus />
      </button>
      <span className={styles.stepperValue}>{value}</span>
      <button
        type="button"
        tabIndex={-1}
        aria-hidden
        disabled={value >= max}
        onClick={() => onChange(value + 1)}
      >
        <Plus />
      </button>
    </span>
  );
}
