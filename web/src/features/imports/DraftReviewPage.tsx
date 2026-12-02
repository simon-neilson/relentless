import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type MouseEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router';
import { Check, Pencil } from 'lucide-react';
import { api, ApiError, data } from '../../api/client';
import { whole } from '../../lib/format';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { IconButton } from '../../ui/IconButton';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { StatusChip } from '../../ui/StatusChip';
import { useLeaveGuard } from '../../ui/useLeaveGuard';
import { EntryBadge } from '../entries/EntryBadge';
import { entryAmount } from '../entries/entryClass';
import { problemText } from '../photos/data';
import {
  amountOf,
  asEntry,
  bulkChanges,
  draftDay,
  filterRows,
  importKeys,
  MEAL_SLOTS,
  ORIGIN,
  rowsOf,
  STATUS,
  tick,
  useDraft,
  useSheetRows,
  withAmount,
  type BulkEdit,
  type DraftDay,
  type DraftItem,
  type DraftProposal,
  type DraftView,
  type KindFilter,
  type MealSlot,
  type RequestProgress,
  type StatusFilter,
  type EntryInput,
  type UpdateDraftRequest,
} from './data';
import styles from './Imports.module.css';

const STATUS_FILTERS: { value: StatusFilter; label: string }[] = [
  { value: 'all', label: 'All' },
  { value: 'INCLUDED', label: 'To save' },
  { value: 'EXCLUDED', label: 'Left out' },
  { value: 'COMMITTED', label: 'Saved' },
];

const KIND_FILTERS: { value: KindFilter; label: string }[] = [
  { value: 'all', label: 'Every kind' },
  { value: 'FOOD', label: 'Food' },
  { value: 'ACTIVITY', label: 'Activity' },
  { value: 'MEASUREMENT', label: 'Measurements' },
];

const dayLabel = (iso: string | undefined) => draftDay(iso);

/**
 * A draft, checked before it's saved (WEB.md §4 "Imports and draft review", FR-BACK-03, FR-BACK-06):
 * the file's rows on the left and the draft's entries on the right, each pointing at the other.
 * Tick entries to edit, leave out or keep them together, then save a day or every day.
 */
export default function DraftReviewPage() {
  const { draftId = '' } = useParams();
  const draft = useDraft(draftId);
  const client = useQueryClient();
  const navigate = useNavigate();
  const [status, setStatus] = useState<StatusFilter>('all');
  const [kind, setKind] = useState<KindFilter>('all');
  const [ticked, setTicked] = useState<Set<string>>(new Set());
  const [anchor, setAnchor] = useState<string | null>(null);
  const [focus, setFocus] = useState<string | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [bulk, setBulk] = useState(false);
  const [discarding, setDiscarding] = useState(false);
  const [saved, setSaved] = useState<{ changesetId: string; message: string } | null>(null);
  const [token, setToken] = useState<string | null>(null);

  const view = draft.data;
  const rows = useMemo(() => rowsOf(view), [view]);
  const shown = filterRows(rows, status, kind);
  const shownIds = shown.map((r) => r.item.id!);
  const tickedItems = rows.filter((r) => ticked.has(r.item.id!)).map((r) => r.item);

  const put = (next: DraftView) => client.setQueryData(importKeys.draft(draftId), next);

  const change = useMutation({
    mutationFn: async (body: UpdateDraftRequest) =>
      data(await api.PATCH('/api/v1/drafts/{id}', { params: { path: { id: draftId } }, body })),
    onSuccess: (next) => {
      put(next);
      setEditing(null);
      setBulk(false);
    },
  });

  const commit = useMutation({
    mutationFn: async (dates: string[] | null) => {
      const progress = crypto.randomUUID();
      setToken(progress);
      try {
        return data(
          await api.POST('/api/v1/drafts/{id}/commit', {
            params: { path: { id: draftId }, query: { progress } },
            body: dates ? { dates } : {},
          }),
        );
      } finally {
        setToken(null);
      }
    },
    onSuccess: async (result, dates) => {
      if (result.draft) put(result.draft);
      if (result.changesetId) {
        setSaved({
          changesetId: result.changesetId,
          message: dates?.length === 1 ? `Saved ${dayLabel(dates[0])}.` : 'Saved the draft.',
        });
      }
      // What's logged changed: every day, trend and total may read differently now.
      await client.invalidateQueries({ predicate: (q) => q.queryKey[0] !== 'drafts' });
      await client.invalidateQueries({ queryKey: importKeys.drafts, exact: true });
    },
  });

  const undo = useMutation({
    mutationFn: async (changesetId: string) => {
      const result = await api.POST('/api/v1/changesets/{id}/undo', {
        params: { path: { id: changesetId } },
        body: {},
      });
      if (!result.response.ok) throw new ApiError(result.response.status, result.error);
    },
    onSuccess: async () => {
      setSaved(null);
      await client.invalidateQueries();
    },
  });

  const discard = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.DELETE('/api/v1/drafts/{id}', {
        params: { path: { id: draftId } },
      });
      if (!response.ok) throw new ApiError(response.status, error);
    },
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: importKeys.drafts });
      void navigate('/you/imports');
    },
  });

  const progress = useQuery({
    queryKey: ['progress', token],
    enabled: token != null,
    refetchInterval: 500,
    retry: false,
    gcTime: 0,
    queryFn: async () =>
      data(await api.GET('/api/v1/progress/{token}', { params: { path: { token: token! } } })),
  });

  const onTick = (id: string, event: MouseEvent) => {
    setTicked((current) => tick(current, shownIds, id, anchor, event.shiftKey));
    setAnchor(id);
  };

  const busy = change.isPending || commit.isPending || discard.isPending;
  const open = view?.status === 'OPEN';
  const toSave = rows.some((r) => r.item.status === 'INCLUDED');

  if (draft.isError) {
    return (
      <Page title="Draft">
        <GlassCard>
          {draft.error instanceof ApiError && draft.error.status === 404
            ? 'That draft couldn’t be found. It may have been saved or discarded.'
            : 'The draft couldn’t load.'}{' '}
          <Link to="/you/imports">Back to Imports</Link>
        </GlassCard>
      </Page>
    );
  }

  return (
    <Page
      title={view?.title ?? 'Draft'}
      context={
        view && (
          <span className="muted">
            {ORIGIN[view.origin ?? ''] ?? 'Draft'} · {view.days?.length ?? 0}{' '}
            {view.days?.length === 1 ? 'day' : 'days'}
          </span>
        )
      }
      actions={
        open && (
          <Button variant="ghost" disabled={busy} onClick={() => setDiscarding(true)}>
            Discard draft
          </Button>
        )
      }
    >
      {!view ? (
        <p className="muted">Loading…</p>
      ) : (
        <div className={styles.review}>
          <p className="muted">
            Check each day before it’s saved. Leave out anything that’s wrong, or fix it where it is. Tick
            several (shift-click for a run) to change them together.
          </p>
          {(view.proposals ?? []).length > 0 && (
            <Proposals
              proposals={view.proposals ?? []}
              disabled={busy || !open}
              onDecide={(id, decision) => change.mutate({ proposalDecisions: [{ id, status: decision }] })}
            />
          )}
          <div className={styles.split} data-file={view.importJobId ? 'yes' : 'no'}>
            {view.importJobId && (
              <FilePane
                importId={view.importJobId}
                used={new Set(rows.map((r) => r.item.sourceRef).filter((x): x is string => !!x))}
                focusRef={rows.find((r) => r.item.id === focus)?.item.sourceRef ?? null}
                onPick={(ref) => {
                  const first = rows.find((r) => r.item.sourceRef === ref);
                  if (first) {
                    setStatus('all');
                    setKind('all');
                    setFocus(first.item.id!);
                  }
                }}
              />
            )}
            <GlassCard className={styles.draftPane} aria-label="The draft">
              <div className={styles.filters}>
                <Segmented
                  label="Status"
                  size="small"
                  segments={STATUS_FILTERS}
                  value={status}
                  onChange={setStatus}
                />
                <Segmented
                  label="Kind"
                  size="small"
                  segments={KIND_FILTERS}
                  value={kind}
                  onChange={setKind}
                />
              </div>
              {ticked.size > 0 && (
                <div className={styles.bulkBar} role="toolbar" aria-label="Ticked entries">
                  <strong>{ticked.size} ticked</strong>
                  <Button disabled={busy || !open} onClick={() => setBulk((b) => !b)}>
                    Edit ticked
                  </Button>
                  <Button
                    disabled={busy || !open}
                    onClick={() =>
                      change.mutate({
                        items: tickedItems
                          .filter((i) => i.status === 'INCLUDED')
                          .map((i) => ({ op: 'EXCLUDE', id: i.id })),
                      })
                    }
                  >
                    Leave out
                  </Button>
                  <Button
                    disabled={busy || !open}
                    onClick={() =>
                      change.mutate({
                        items: tickedItems
                          .filter((i) => i.status === 'EXCLUDED')
                          .map((i) => ({ op: 'INCLUDE', id: i.id })),
                      })
                    }
                  >
                    Keep
                  </Button>
                  <Button variant="ghost" onClick={() => setTicked(new Set())}>
                    Clear
                  </Button>
                </div>
              )}
              {bulk && ticked.size > 0 && (
                <BulkEditor
                  count={tickedItems.filter((i) => i.status !== 'COMMITTED').length}
                  pending={change.isPending}
                  onApply={(edit) => change.mutate({ items: bulkChanges(tickedItems, edit) })}
                  onCancel={() => setBulk(false)}
                />
              )}
              {change.isError && (
                <p className={styles.error} role="alert">
                  {problemText(change.error, 'That change couldn’t be made.')}
                </p>
              )}
              <DraftTable
                days={view.days ?? []}
                origin={view.origin}
                shown={new Set(shownIds)}
                ticked={ticked}
                focus={focus}
                editing={editing}
                open={open}
                busy={busy}
                committing={commit.isPending ? (commit.variables ?? null) : undefined}
                onTick={onTick}
                onFocus={setFocus}
                onEdit={setEditing}
                onSaveItem={(item, entry) => change.mutate({ items: [{ op: 'UPDATE', id: item.id, entry }] })}
                onToggle={(item) =>
                  change.mutate({
                    items: [{ op: item.status === 'EXCLUDED' ? 'INCLUDE' : 'EXCLUDE', id: item.id }],
                  })
                }
                onSaveDay={(date) => commit.mutate([date])}
              />
            </GlassCard>
          </div>
          <footer className={styles.actionBar}>
            {saved && (
              <span className={styles.saved} role="status">
                <Check aria-hidden /> {saved.message}
                <Button
                  variant="ghost"
                  disabled={undo.isPending}
                  onClick={() => undo.mutate(saved.changesetId)}
                >
                  {undo.isPending ? 'Undoing…' : 'Undo'}
                </Button>
              </span>
            )}
            {commit.isPending && <SaveProgress progress={progress.data} />}
            {commit.isError && (
              <span className={styles.error} role="alert">
                {problemText(commit.error, 'The days couldn’t be saved.')}
              </span>
            )}
            {undo.isError && (
              <span className={styles.error} role="alert">
                {problemText(undo.error, 'That couldn’t be undone.')}
              </span>
            )}
            <Button variant="primary" disabled={busy || !open || !toSave} onClick={() => commit.mutate(null)}>
              {commit.isPending && commit.variables == null ? 'Saving…' : 'Save all days'}
            </Button>
          </footer>
        </div>
      )}
      {discarding && (
        <ConfirmDialog
          title="Discard this draft?"
          confirm={discard.isPending ? 'Discarding…' : 'Discard'}
          cancel="Keep it"
          onConfirm={() => discard.mutate()}
          onCancel={() => setDiscarding(false)}
        >
          <p>Days already saved stay saved. The rest is thrown away.</p>
          {discard.isError && <p role="alert">{problemText(discard.error, 'It couldn’t be discarded.')}</p>}
        </ConfirmDialog>
      )}
    </Page>
  );
}

function SaveProgress({ progress }: { progress: RequestProgress | undefined }) {
  const total = progress?.total ?? 0;
  return (
    <span className={styles.progress} role="status">
      <progress
        max={total || undefined}
        value={total ? (progress?.done ?? 0) : undefined}
        aria-label="Saving"
      />
      <span className="muted">
        {total ? `Saving entries, ${whole(progress?.done ?? 0)} of ${whole(total)}` : 'Saving entries…'}
      </span>
    </span>
  );
}

function Proposals({
  proposals,
  disabled,
  onDecide,
}: {
  proposals: DraftProposal[];
  disabled: boolean;
  onDecide: (id: string, status: 'ACCEPTED' | 'REJECTED') => void;
}) {
  return (
    <GlassCard className={styles.proposals} aria-label="Proposed with the draft">
      {proposals.map((p) => (
        <div key={p.id} className={styles.proposal}>
          <div className={styles.grow}>
            <span className="label">Proposed</span>
            <strong>{p.title}</strong>
            <p className="muted">{p.body}</p>
          </div>
          {p.status === 'PROPOSED' ? (
            <>
              <Button variant="ghost" disabled={disabled} onClick={() => onDecide(p.id!, 'REJECTED')}>
                Reject
              </Button>
              <Button disabled={disabled} onClick={() => onDecide(p.id!, 'ACCEPTED')}>
                Accept
              </Button>
            </>
          ) : (
            <StatusChip tone={p.status === 'ACCEPTED' ? 'good' : 'muted'}>
              {p.status === 'ACCEPTED' ? 'Accepted' : 'Rejected'}
            </StatusChip>
          )}
        </div>
      ))}
    </GlassCard>
  );
}

function BulkEditor({
  count,
  pending,
  onApply,
  onCancel,
}: {
  count: number;
  pending: boolean;
  onApply: (edit: BulkEdit) => void;
  onCancel: () => void;
}) {
  const [date, setDate] = useState('');
  const [meal, setMeal] = useState<MealSlot | ''>('');
  const [percent, setPercent] = useState('100');
  const scale = Number(percent) / 100;
  const scaleOk = Number.isFinite(scale) && scale > 0 && scale <= 10;
  const nothing = !date && !meal && scale === 1;
  return (
    <form
      className={styles.bulkEditor}
      onSubmit={(event) => {
        event.preventDefault();
        if (!scaleOk || nothing) return;
        onApply({ date: date || undefined, mealSlot: meal || undefined, scale });
      }}
    >
      <label>
        <span className="label">Move to day</span>
        <input type="date" className={styles.input} value={date} onChange={(e) => setDate(e.target.value)} />
      </label>
      <label>
        <span className="label">Meal (food only)</span>
        <select
          className={styles.input}
          value={meal}
          onChange={(e) => setMeal(e.target.value as MealSlot | '')}
        >
          <option value="">As they are</option>
          {MEAL_SLOTS.map((m) => (
            <option key={m.value} value={m.value}>
              {m.label}
            </option>
          ))}
        </select>
      </label>
      <label>
        <span className="label">Amounts, %</span>
        <input
          className={`${styles.input} ${styles.numInput}`}
          inputMode="decimal"
          value={percent}
          aria-invalid={!scaleOk || undefined}
          onChange={(e) => setPercent(e.target.value)}
        />
      </label>
      <div className={styles.bulkActions}>
        <span className="caption muted">
          Changes {count} {count === 1 ? 'entry' : 'entries'} not yet saved. Amounts scale food and activity
          kcal, never measurements.
        </span>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" variant="primary" disabled={pending || !scaleOk || nothing}>
          Apply
        </Button>
      </div>
    </form>
  );
}

interface TableProps {
  days: DraftDay[];
  origin: string | undefined;
  shown: Set<string>;
  ticked: Set<string>;
  focus: string | null;
  editing: string | null;
  open: boolean;
  busy: boolean;
  /** The days being saved: null for all, undefined when nothing is. */
  committing: string[] | null | undefined;
  onTick: (id: string, event: MouseEvent) => void;
  onFocus: (id: string) => void;
  onEdit: (id: string | null) => void;
  onSaveItem: (item: DraftItem, entry: EntryInput) => void;
  onToggle: (item: DraftItem) => void;
  onSaveDay: (date: string) => void;
}

function DraftTable(props: TableProps) {
  const { days, shown, ticked, focus } = props;
  const focused = useRef<HTMLTableRowElement>(null);
  useEffect(() => {
    focused.current?.scrollIntoView?.({ block: 'nearest' });
  }, [focus]);
  const visibleDays = days.filter((day) => (day.items ?? []).some((i) => shown.has(i.id!)));
  if (visibleDays.length === 0) return <p className="muted">Nothing here with these filters.</p>;
  return (
    <div className={styles.tableScroll}>
      <table className={styles.table}>
        <thead>
          <tr>
            <th scope="col" className={styles.tickCell}>
              <span className="visually-hidden">Ticked</span>
            </th>
            <th scope="col">Entry</th>
            <th scope="col" className={styles.num}>
              Amount
            </th>
            <th scope="col">Status</th>
            <th scope="col">
              <span className="visually-hidden">Actions</span>
            </th>
          </tr>
        </thead>
        {visibleDays.map((day) => (
          <tbody key={day.date}>
            <tr className={styles.dayRow}>
              <th scope="colgroup" colSpan={3}>
                {dayLabel(day.date)} <span className="muted">· {whole(day.kcal)} kcal in</span>
              </th>
              <td colSpan={2} className={styles.dayActions}>
                {day.committed ? (
                  <StatusChip tone="good">Saved</StatusChip>
                ) : (
                  props.open && (
                    <Button variant="ghost" disabled={props.busy} onClick={() => props.onSaveDay(day.date!)}>
                      {props.committing?.length === 1 && props.committing[0] === day.date
                        ? 'Saving…'
                        : 'Save day'}
                    </Button>
                  )
                )}
              </td>
            </tr>
            {(day.items ?? [])
              .filter((item) => shown.has(item.id!))
              .map((item) =>
                props.editing === item.id ? (
                  <ItemEditor
                    key={item.id}
                    item={item}
                    pending={props.busy}
                    onSave={(entry) => props.onSaveItem(item, entry)}
                    onCancel={() => props.onEdit(null)}
                  />
                ) : (
                  <tr
                    key={item.id}
                    ref={item.id === focus ? focused : undefined}
                    className={[
                      item.id === focus ? styles.focused : '',
                      ticked.has(item.id!) ? styles.ticked : '',
                      item.status === 'EXCLUDED' ? styles.excluded : '',
                    ].join(' ')}
                    onClick={() => props.onFocus(item.id!)}
                  >
                    <td className={styles.tickCell} onClick={(e) => e.stopPropagation()}>
                      <input
                        type="checkbox"
                        aria-label={`Tick ${item.entry?.description ?? 'entry'}`}
                        checked={ticked.has(item.id!)}
                        onClick={(e) => props.onTick(item.id!, e)}
                        onChange={() => undefined}
                      />
                    </td>
                    <td>
                      <span className={styles.entryCell}>
                        <EntryBadge entry={asEntry(item, props.origin)} size={28} />
                        <span className={styles.entryText}>
                          {item.entry?.description ?? ''}
                          {(item.note || (item.entry?.assumptions ?? []).length > 0) && (
                            <span className="caption muted">
                              {[item.note, ...(item.entry?.assumptions ?? [])].filter(Boolean).join(' · ')}
                            </span>
                          )}
                        </span>
                      </span>
                    </td>
                    <td className={styles.num}>{entryAmount(asEntry(item, props.origin))}</td>
                    <td>
                      <StatusChip tone={item.status === 'COMMITTED' ? 'good' : 'muted'}>
                        {STATUS[item.status ?? ''] ?? ''}
                      </StatusChip>
                    </td>
                    <td className={styles.rowActions} onClick={(e) => e.stopPropagation()}>
                      {item.status !== 'COMMITTED' && props.open && (
                        <>
                          <Button variant="ghost" disabled={props.busy} onClick={() => props.onToggle(item)}>
                            {item.status === 'EXCLUDED' ? 'Bring back' : 'Leave out'}
                          </Button>
                          <IconButton
                            label={`Edit ${item.entry?.description ?? 'entry'}`}
                            disabled={props.busy}
                            onClick={() => props.onEdit(item.id!)}
                          >
                            <Pencil aria-hidden />
                          </IconButton>
                        </>
                      )}
                    </td>
                  </tr>
                ),
              )}
          </tbody>
        ))}
      </table>
    </div>
  );
}

function ItemEditor({
  item,
  pending,
  onSave,
  onCancel,
}: {
  item: DraftItem;
  pending: boolean;
  onSave: (entry: EntryInput) => void;
  onCancel: () => void;
}) {
  const entry = item.entry!;
  const start = amountOf(entry);
  const [description, setDescription] = useState(entry.description ?? '');
  const [amount, setAmount] = useState(start == null ? '' : String(start));
  const parsed = amount.trim() === '' ? null : Number(amount.trim());
  const valid = parsed == null || Number.isFinite(parsed);
  const dirty = description !== (entry.description ?? '') || amount !== (start == null ? '' : String(start));
  const leave = useLeaveGuard(dirty);
  const save = () => {
    if (!valid || pending) return;
    leave.allow();
    onSave(withAmount(entry, description, parsed));
  };
  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key === 'Enter') {
      event.preventDefault();
      save();
    } else if (event.key === 'Escape') {
      event.preventDefault();
      leave.allow();
      onCancel();
    }
  };
  const unit = entry.kind === 'MEASUREMENT' ? (entry.measurement?.unit ?? '') : 'kcal';
  return (
    <tr className={styles.editing} onKeyDown={onKeyDown}>
      <td>{leave.prompt}</td>
      <td>
        <input
          className={styles.input}
          aria-label="Description"
          value={description}
          maxLength={200}
          autoFocus
          onChange={(e) => setDescription(e.target.value)}
        />
      </td>
      <td className={styles.num}>
        <input
          className={`${styles.input} ${styles.numInput}`}
          aria-label={entry.kind === 'MEASUREMENT' ? 'Value' : 'kcal'}
          inputMode="decimal"
          value={amount}
          aria-invalid={!valid || undefined}
          onChange={(e) => setAmount(e.target.value)}
        />{' '}
        <span className="caption muted">{unit}</span>
      </td>
      <td colSpan={2} className={styles.rowActions}>
        <Button
          variant="ghost"
          onClick={() => {
            leave.allow();
            onCancel();
          }}
        >
          Cancel
        </Button>
        <Button variant="primary" disabled={!valid || pending} onClick={save}>
          Save
        </Button>
      </td>
    </tr>
  );
}

function FilePane({
  importId,
  used,
  focusRef,
  onPick,
}: {
  importId: string;
  used: Set<string>;
  focusRef: string | null;
  onPick: (ref: string) => void;
}) {
  const sheet = useSheetRows(importId, null);
  const focused = useRef<HTMLTableRowElement>(null);
  useEffect(() => {
    focused.current?.scrollIntoView?.({ block: 'nearest' });
  }, [focusRef]);
  const s = sheet.data;
  return (
    <GlassCard className={styles.filePane} aria-label="The file">
      <header className={styles.paneHead}>
        <span className="label">From the file</span>
        {s && <span className="muted">{s.sheet}</span>}
      </header>
      {sheet.isPending && <p className="muted">Loading the file’s rows…</p>}
      {sheet.isError && <p className="muted">The file’s rows couldn’t load.</p>}
      {s && (
        <div className={styles.tableScroll}>
          <table className={`${styles.table} ${styles.fileTable}`}>
            <thead>
              <tr>
                <th scope="col" className={styles.num}>
                  Row
                </th>
                {(s.headers ?? []).map((h, i) => (
                  <th key={`${h}-${i}`} scope="col">
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {(s.rows ?? []).map((row) => {
                const ref = row.sourceRef ?? null;
                const inDraft = ref != null && used.has(ref);
                return (
                  <tr
                    key={row.number}
                    ref={ref != null && ref === focusRef ? focused : undefined}
                    className={[
                      inDraft ? styles.used : styles.unused,
                      ref != null && ref === focusRef ? styles.focused : '',
                    ].join(' ')}
                    onClick={inDraft ? () => onPick(ref) : undefined}
                    title={inDraft ? 'Show its entries in the draft' : 'Not in this draft'}
                  >
                    <td className={`${styles.num} muted`}>{row.number}</td>
                    {(row.cells ?? []).map((cell, i) => (
                      <td key={i}>{cell}</td>
                    ))}
                  </tr>
                );
              })}
            </tbody>
          </table>
          {s.more && <p className="caption muted">Only the first 5,000 rows are shown.</p>}
        </div>
      )}
    </GlassCard>
  );
}
