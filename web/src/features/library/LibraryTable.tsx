import { Fragment, useEffect, useEffectEvent, useState, type KeyboardEvent, type ReactNode } from 'react';
import { useMutation, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { ArrowDown, ArrowUp, Pencil, Plus } from 'lucide-react';
import { changedElsewhere } from '../../api/client';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { IconButton } from '../../ui/IconButton';
import { TableActions } from '../../ui/TableActions';
import { useLeaveGuard } from '../../ui/useLeaveGuard';
import { problemText } from '../photos/data';
import { libraryKeys, sortBy, type Checked, type Sort } from './data';
import styles from './Library.module.css';

export interface Column<T> {
  key: string;
  label: string;
  /** Said in the header's tooltip and in copied text, such as "g". */
  unit?: string;
  numeric?: boolean;
  /** Sortable by this value when given. */
  sort?: (row: T) => string | number | null | undefined;
  cell: (row: T) => ReactNode;
  /** The cell as plain text, for copying and CSV. */
  text: (row: T) => string;
}

export interface EditorProps<D> {
  draft: D;
  set: (patch: Partial<D>) => void;
  problems: Record<string, string>;
}

/** The thing being added or edited, with what the editor doesn't show kept for saving. */
export interface Start<T, D> {
  row?: T;
  draft: D;
}

interface Props<T, D, I> {
  title: string;
  noun: string;
  rows: T[] | undefined;
  pending: boolean;
  failed: boolean;
  empty: string;
  search: string;
  matches: (row: T, search: string) => boolean;
  columns: Column<T>[];
  defaultSort: Sort;
  id: (row: T) => string;
  name: (row: T) => string;
  toDraft: (row?: T) => D;
  check: (draft: D, row?: T) => Checked<I>;
  /** {@code row} is the copy the change was made from, for its version (FR-SYNC-05). */
  save: (input: I, id?: string, row?: T) => Promise<unknown>;
  archive: (id: string, row: T) => Promise<unknown>;
  /** The editing row's cells, one per column, or one cell across them all. */
  editor: (props: EditorProps<D>) => ReactNode;
  /** Opens a new row filled in, as from a suggestion. */
  start?: Start<T, D> | null;
  onStarted?: () => void;
  fileName: string;
  /** A line after the count, such as what the numbers are per. */
  note?: string;
  /** Leave out Add, for a library whose new rows are made elsewhere. */
  noAdd?: boolean;
}

/** Changed on another device first: show what's saved now (FR-SYNC-05). */
function reloadIfChangedElsewhere(client: QueryClient, error: unknown) {
  if (changedElsewhere(error)) void client.invalidateQueries({ queryKey: libraryKeys.all });
}

type Editing<T, D> = { id: string | null; row?: T; draft: D; initial: string };

/**
 * A library as a table (WEB.md §1, "sortable tables, edit in place"): sort by a column, search by
 * name, and edit a row where it is. Enter saves, Esc puts it back. Archiving asks first.
 */
export function LibraryTable<T, D, I>(props: Props<T, D, I>) {
  const { columns, noun, id, name, start, onStarted } = props;
  const plural = noun.endsWith('y') ? `${noun.slice(0, -1)}ies` : `${noun}s`;
  const client = useQueryClient();
  const [sort, setSort] = useState<Sort>(props.defaultSort);
  // A new row counts as changed once it differs from a blank one.
  const editingOf = (row: T | undefined, draft: D): Editing<T, D> => ({
    id: row ? id(row) : null,
    row,
    draft,
    initial: JSON.stringify(row ? draft : props.toDraft()),
  });
  // A table opened with something to start from opens with it in its editing row.
  const [editing, setEditing] = useState<Editing<T, D> | null>(() =>
    start ? editingOf(start.row, start.draft) : null,
  );
  const [problems, setProblems] = useState<Record<string, string>>({});
  const [archiving, setArchiving] = useState<T | null>(null);
  const dirty = editing != null && JSON.stringify(editing.draft) !== editing.initial;
  const leave = useLeaveGuard(dirty);

  const open = (row: T | undefined, draft: D) => {
    setProblems({});
    setEditing(editingOf(row, draft));
  };

  // Started once: what it started from is used up.
  const usedUp = useEffectEvent(() => {
    if (start) onStarted?.();
  });
  useEffect(() => usedUp(), []);

  const close = () => {
    leave.allow();
    setEditing(null);
    setProblems({});
    save.reset();
  };

  const save = useMutation({
    mutationFn: async ({ input, rowId, row }: { input: I; rowId?: string; row?: T }) =>
      props.save(input, rowId, row),
    onError: (error) => reloadIfChangedElsewhere(client, error),
    onSuccess: async () => {
      leave.allow();
      setEditing(null);
      await client.invalidateQueries({ queryKey: libraryKeys.all });
      await client.invalidateQueries({ queryKey: ['train', 'exercises'] });
    },
  });

  const submit = () => {
    if (!editing || save.isPending) return;
    const checked = props.check(editing.draft, editing.row);
    if (!checked.ok) {
      setProblems(checked.problems);
      return;
    }
    setProblems({});
    save.mutate({ input: checked.input, rowId: editing.id ?? undefined, row: editing.row });
  };

  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key === 'Escape') {
      event.preventDefault();
      close();
    } else if (event.key === 'Enter' && (event.target as HTMLElement).tagName === 'INPUT') {
      event.preventDefault();
      submit();
    }
  };

  const column = columns.find((c) => c.key === sort.column);
  const visible = (props.rows ?? []).filter((row) => props.matches(row, props.search));
  const rows = column?.sort ? sortBy(visible, column.sort, sort.descending) : visible;

  const set = (patch: Partial<D>) =>
    setEditing((current) => (current ? { ...current, draft: { ...current.draft, ...patch } } : current));

  const editorRows = editing && (
    <>
      <tr className={styles.editing} onKeyDown={onKeyDown}>
        {props.editor({ draft: editing.draft, set, problems })}
        <td />
      </tr>
      <tr className={styles.editActions} onKeyDown={onKeyDown}>
        <td colSpan={columns.length + 1}>
          <div className={styles.actionRow}>
            <Button variant="primary" disabled={save.isPending} onClick={submit}>
              {save.isPending ? 'Saving…' : 'Save'}
            </Button>
            <Button variant="ghost" onClick={close}>
              Cancel
            </Button>
            {editing.row && (
              <Button variant="ghost" onClick={() => setArchiving(editing.row!)}>
                Archive
              </Button>
            )}
            <span className="caption muted">Enter saves · Esc cancels</span>
            <span className={styles.problems} role="alert">
              {Object.values(problems).join(' ')}
              {save.isError && problemText(save.error, `The ${noun} couldn’t be saved.`)}
            </span>
          </div>
        </td>
      </tr>
    </>
  );

  const header = (c: Column<T>) => {
    const active = sort.column === c.key;
    return (
      <th
        key={c.key}
        scope="col"
        className={c.numeric ? styles.num : undefined}
        title={c.unit ? `${c.label} (${c.unit})` : undefined}
        aria-sort={active ? (sort.descending ? 'descending' : 'ascending') : undefined}
      >
        {c.sort ? (
          <button
            type="button"
            className={styles.headButton}
            onClick={() =>
              setSort({ column: c.key, descending: active ? !sort.descending : Boolean(c.numeric) })
            }
          >
            {c.label}
            {active && (sort.descending ? <ArrowDown aria-hidden /> : <ArrowUp aria-hidden />)}
          </button>
        ) : (
          c.label
        )}
      </th>
    );
  };

  const text = (separator: '\t' | ',') => {
    const quote = (value: string) =>
      separator === ',' && /[",\n]/.test(value)
        ? `"${value.replace(/"/g, '""')}"`
        : value.replace(/[\t\n]/g, ' ');
    return [
      columns.map((c) => quote(c.unit ? `${c.label} (${c.unit})` : c.label)).join(separator),
      ...rows.map((row) => columns.map((c) => quote(c.text(row))).join(separator)),
    ].join('\n');
  };

  const total = props.rows?.length ?? 0;
  return (
    <GlassCard className={styles.card} aria-label={props.title}>
      {leave.prompt}
      <header className={styles.cardHead}>
        <p className={`muted ${styles.grow}`}>
          {props.pending
            ? 'Loading…'
            : rows.length === total
              ? `${total} ${total === 1 ? noun : plural}`
              : `${rows.length} of ${total} shown`}
          {props.note && ` · ${props.note}`}
        </p>
        <TableActions text={text} fileName={props.fileName} />
        {!props.noAdd && (
          <Button
            variant="primary"
            icon={<Plus aria-hidden />}
            disabled={editing != null}
            onClick={() => open(undefined, props.toDraft())}
          >
            Add {/^[aeiou]/.test(noun) ? 'an' : 'a'} {noun}
          </Button>
        )}
      </header>
      {props.failed ? (
        <p className="muted">Your {plural} couldn’t load.</p>
      ) : (
        <div className={styles.tableScroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                {columns.map(header)}
                <th scope="col">
                  <span className="visually-hidden">Edit</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {editing?.id === null && editorRows}
              {rows.map((row) =>
                editing?.id === id(row) ? (
                  <Fragment key={id(row)}>{editorRows}</Fragment>
                ) : (
                  <tr key={id(row)} onDoubleClick={() => editing == null && open(row, props.toDraft(row))}>
                    {columns.map((c, index) =>
                      index === 0 ? (
                        <th key={c.key} scope="row">
                          {c.cell(row)}
                        </th>
                      ) : (
                        <td key={c.key} className={c.numeric ? styles.num : undefined}>
                          {c.cell(row)}
                        </td>
                      ),
                    )}
                    <td className={styles.editCell}>
                      <IconButton
                        label={`Edit ${name(row)}`}
                        disabled={editing != null}
                        onClick={() => open(row, props.toDraft(row))}
                      >
                        <Pencil aria-hidden />
                      </IconButton>
                    </td>
                  </tr>
                ),
              )}
            </tbody>
          </table>
          {!props.pending && total === 0 && editing == null && (
            <p className={`muted ${styles.empty}`}>{props.empty}</p>
          )}
          {!props.pending && total > 0 && rows.length === 0 && (
            <p className={`muted ${styles.empty}`}>Nothing matches “{props.search.trim()}”.</p>
          )}
        </div>
      )}
      {archiving && (
        <ArchiveDialog
          name={name(archiving)}
          archive={() => props.archive(id(archiving), archiving)}
          onArchived={() => {
            leave.allow();
            setEditing(null);
            setArchiving(null);
          }}
          onCancel={() => setArchiving(null)}
        />
      )}
    </GlassCard>
  );
}

/** Asks before archiving a row, then archives it and reads the libraries again. */
function ArchiveDialog({
  name,
  archive,
  onArchived,
  onCancel,
}: {
  name: string;
  archive: () => Promise<unknown>;
  onArchived: () => void;
  onCancel: () => void;
}) {
  const client = useQueryClient();
  const archiving = useMutation({
    mutationFn: archive,
    onError: (error) => reloadIfChangedElsewhere(client, error),
    onSuccess: async () => {
      onArchived();
      await client.invalidateQueries({ queryKey: libraryKeys.all });
      await client.invalidateQueries({ queryKey: ['train', 'exercises'] });
    },
  });
  return (
    <ConfirmDialog
      title={`Archive ${name}?`}
      confirm={archiving.isPending ? 'Archiving…' : 'Archive'}
      cancel="Keep it"
      onConfirm={() => archiving.mutate()}
      onCancel={onCancel}
    >
      <p>It leaves your library and your chips. What you’ve already logged stays as it is.</p>
      {archiving.isError && <p role="alert">{problemText(archiving.error, 'It couldn’t be archived.')}</p>}
    </ConfirmDialog>
  );
}
