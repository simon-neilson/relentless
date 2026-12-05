import { useRef, useState, type DragEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { RotateCcw, Upload } from 'lucide-react';
import { parseIsoDate } from '../../lib/dates';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import {
  canSave,
  columnNames,
  discardMoneyFile,
  MAX_FILE_BYTES,
  money,
  patchMoneyFile,
  uploadMoneyFile,
  useSaveMoneyFile,
  useUndoMoney,
  type MoneyAccount,
  type MoneyCategory,
  type MoneyCsvMapping,
  type MoneyImport,
} from './data';
import styles from './Money.module.css';

const dayFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });
const showDay = (iso: string | null | undefined) => {
  const day = parseIsoDate(iso);
  return day ? dayFormat.format(day) : '';
};
const count = (n: number | undefined, one: string, many: string) =>
  `${n ?? 0} ${(n ?? 0) === 1 ? one : many}`;
const ROWS_SHOWN = 25;

interface Saved {
  text: string;
  changesetId: string | null;
}

/**
 * A bank file dropped on the desk (FR-MON-06, FR-WEB-09): CSV, OFX, QFX or QIF from internet
 * banking, read into a draft to check (the account, a CSV's columns, what's new and what's already
 * here) before anything is saved, then saved as one change with Undo.
 */
export function MoneyFile({
  accounts,
  categories,
  currency,
}: {
  accounts: MoneyAccount[];
  categories: MoneyCategory[];
  currency: string;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [over, setOver] = useState(false);
  const [tooBig, setTooBig] = useState(false);
  const [draft, setDraft] = useState<MoneyImport | null>(null);
  const [saved, setSaved] = useState<Saved | null>(null);
  const upload = useMutation({
    mutationFn: (file: File) => uploadMoneyFile(file, null),
    onSuccess: (read) => {
      setSaved(null);
      setDraft(read);
    },
  });
  const change = useMutation({
    mutationFn: (body: { accountId?: string; mapping?: MoneyCsvMapping }) => patchMoneyFile(draft!.id!, body),
    onSuccess: setDraft,
  });
  const discard = useMutation({
    mutationFn: () => discardMoneyFile(draft!.id!),
    onSuccess: () => setDraft(null),
  });
  const save = useSaveMoneyFile();
  const undo = useUndoMoney();

  const take = (file: File | undefined) => {
    if (!file || upload.isPending) return;
    setTooBig(file.size > MAX_FILE_BYTES);
    if (file.size > MAX_FILE_BYTES) return;
    upload.mutate(file);
  };
  const onDrop = (event: DragEvent) => {
    event.preventDefault();
    setOver(false);
    take(event.dataTransfer.files[0]);
  };

  return (
    <GlassCard className={styles.card} aria-labelledby="money-file">
      <h2 id="money-file" className={styles.title}>
        Load a bank file
      </h2>
      {!draft && (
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
            <span role="status" className="muted">
              Reading the file…
            </span>
          ) : (
            <span>
              Drop a CSV, OFX, QFX or QIF file from your internet banking here, or{' '}
              <button type="button" className={styles.linkButton} onClick={() => input.current?.click()}>
                choose a file
              </button>
              . You check it before anything is saved.
            </span>
          )}
          <input
            ref={input}
            type="file"
            hidden
            accept=".csv,.ofx,.qfx,.qif,text/csv"
            aria-label="Choose a bank file"
            onChange={(e) => {
              take(e.target.files?.[0]);
              e.target.value = '';
            }}
          />
        </div>
      )}
      {tooBig && (
        <p className={styles.error} role="alert">
          That file is over 5 MB. Export fewer months at a time.
        </p>
      )}
      {upload.isError && (
        <p className={styles.error} role="alert">
          That file couldn’t be read. Check it’s a CSV, OFX, QFX or QIF from your bank.
        </p>
      )}
      {saved && (
        <p className={styles.done} role="status">
          {saved.text}{' '}
          {saved.changesetId && (
            <Button
              variant="ghost"
              icon={<RotateCcw aria-hidden />}
              disabled={undo.isPending}
              onClick={() => undo.mutate(saved.changesetId!, { onSuccess: () => setSaved(null) })}
            >
              Undo
            </Button>
          )}
        </p>
      )}

      {draft && (
        <Draft
          draft={draft}
          accounts={accounts}
          categories={categories}
          currency={currency}
          busy={change.isPending || save.isPending || discard.isPending}
          onAccount={(accountId) => change.mutate({ accountId })}
          onMapping={(mapping) => change.mutate({ mapping })}
        />
      )}
      {(change.isError || save.isError || discard.isError) && (
        <p className={styles.error}>That didn’t save. Try again.</p>
      )}
      {draft && (
        <div className={styles.actions}>
          <Button variant="ghost" disabled={discard.isPending} onClick={() => discard.mutate()}>
            Throw away
          </Button>
          <Button
            variant="primary"
            disabled={!canSave(draft) || save.isPending || change.isPending}
            onClick={() =>
              save.mutate(draft.id!, {
                onSuccess: (done) => {
                  setDraft(null);
                  setSaved({
                    text: `Saved ${count(done.newRecords, 'record', 'records')} from ${done.fileName ?? 'the file'}.`,
                    changesetId: done.changesetId ?? null,
                  });
                },
              })
            }
          >
            {save.isPending ? 'Saving…' : `Save ${count(draft.newRecords, 'new record', 'new records')}`}
          </Button>
        </div>
      )}
    </GlassCard>
  );
}

function Draft({
  draft,
  accounts,
  categories,
  currency,
  busy,
  onAccount,
  onMapping,
}: {
  draft: MoneyImport;
  accounts: MoneyAccount[];
  categories: MoneyCategory[];
  currency: string;
  busy: boolean;
  onAccount: (accountId: string) => void;
  onMapping: (mapping: MoneyCsvMapping) => void;
}) {
  const names = new Map(categories.map((c) => [c.id ?? '', c.name ?? '']));
  const rows = draft.rows ?? [];
  const shown = accounts.filter((a) => !a.archived && !a.keptByHand);
  return (
    <>
      <p>
        <strong>{draft.fileName ?? 'Your file'}</strong>{' '}
        <span className="muted">
          · {draft.format}
          {draft.from && draft.to && ` · ${showDay(draft.from)} to ${showDay(draft.to)}`}
        </span>
      </p>
      <p className="muted">
        {count(draft.newRecords, 'new record', 'new records')}
        {(draft.duplicates ?? 0) > 0 && `, ${count(draft.duplicates, 'already here', 'already here')}`} ·{' '}
        {money(draft.outCents, currency)} out, {money(draft.inCents, currency)} in
        {(draft.placedByRules ?? 0) > 0 && ` · ${draft.placedByRules} placed by your rules`}
        {(draft.suggested ?? 0) > 0 && ` · ${draft.suggested} with a suggested category`}
      </p>
      {(draft.notes ?? []).length > 0 && (
        <ul className={styles.notes}>
          {(draft.notes ?? []).map((note) => (
            <li key={note}>{note}</li>
          ))}
        </ul>
      )}

      <label className={styles.field}>
        <span className="caption muted">
          Account
          {draft.accountMatchedBy === 'FILE' && ' · matched from the file'}
          {draft.accountMatchedBy === 'MAPPING' && ' · where files like this went last time'}
        </span>
        <select
          value={draft.accountId ?? ''}
          disabled={busy}
          onChange={(e) => e.target.value && onAccount(e.target.value)}
        >
          {draft.accountId == null && <option value="">Choose an account…</option>}
          {shown.map((a) => (
            <option key={a.id} value={a.id}>
              {a.name}
              {a.last4 ? ` ··${a.last4}` : ''}
            </option>
          ))}
        </select>
      </label>
      {shown.length === 0 && <p className="muted">Add the account this file is from under Accounts first.</p>}

      {draft.format === 'CSV' && <Columns draft={draft} busy={busy} onMapping={onMapping} />}

      {rows.length > 0 && (
        <div className={styles.scroll}>
          <table className={styles.table} aria-label="Records in the file">
            <thead>
              <tr>
                <th scope="col">Day</th>
                <th scope="col">What it was</th>
                <th scope="col">Category</th>
                <th scope="col" className={styles.amount}>
                  Amount
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.slice(0, ROWS_SHOWN).map((row, i) => (
                <tr key={i} className={row.duplicate ? styles.duplicate : undefined}>
                  <td className={styles.nowrap}>{showDay(row.occurredOn)}</td>
                  <td className={styles.what}>
                    {row.description}
                    {row.duplicate && <span className="caption muted"> · already here</span>}
                  </td>
                  <td className={row.categoryId && !row.categoryConfirmed ? styles.suggestedText : undefined}>
                    {row.categoryId ? names.get(row.categoryId) : <span className="muted">To review</span>}
                  </td>
                  <td className={`${styles.amount} ${(row.amountCents ?? 0) > 0 ? styles.moneyIn : ''}`}>
                    {money(row.amountCents, currency)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {rows.length > ROWS_SHOWN && (
            <p className="caption muted">
              The first {ROWS_SHOWN} of {rows.length} records.
            </p>
          )}
        </div>
      )}
    </>
  );
}

const NO_COLUMN = '';

/** A CSV's columns: which hold the day, the amount (or money out and in) and what it was. */
function Columns({
  draft,
  busy,
  onMapping,
}: {
  draft: MoneyImport;
  busy: boolean;
  onMapping: (mapping: MoneyCsvMapping) => void;
}) {
  const names = columnNames(draft);
  const formats = draft.dateFormats ?? [];
  const mapping: MoneyCsvMapping = draft.mapping ?? {
    header: (draft.headers ?? []).length > 0,
    dateColumn: 0,
    dateFormat: formats[0] ?? 'd/M/yyyy',
    amountColumn: null,
    moneyOutColumn: null,
    moneyInColumn: null,
    descriptionColumns: [],
    balanceColumn: null,
    negate: false,
  };
  const twoColumns =
    mapping.amountColumn == null && (mapping.moneyOutColumn != null || mapping.moneyInColumn != null);
  const set = (change: Partial<MoneyCsvMapping>) => onMapping({ ...mapping, ...change });
  const column = (value: string) => (value === NO_COLUMN ? null : Number(value));
  const pick = (
    label: string,
    value: number | null | undefined,
    onChange: (v: number | null) => void,
    optional = false,
  ) => (
    <label className={styles.field}>
      <span className="caption muted">{label}</span>
      <select value={value ?? NO_COLUMN} disabled={busy} onChange={(e) => onChange(column(e.target.value))}>
        {(optional || value == null) && <option value={NO_COLUMN}>{optional ? 'None' : 'Choose…'}</option>}
        {names.map((name, i) => (
          <option key={i} value={i}>
            {name}
          </option>
        ))}
      </select>
    </label>
  );

  return (
    <fieldset className={styles.columns}>
      <legend className="label muted">
        Columns{draft.mappingSaved ? ' · as in your last file like this' : ''}
      </legend>
      <div className={styles.filters}>
        {pick('Day', mapping.dateColumn, (v) => v != null && set({ dateColumn: v }))}
        <label className={styles.field}>
          <span className="caption muted">Day written as</span>
          <select
            value={mapping.dateFormat}
            disabled={busy}
            onChange={(e) => set({ dateFormat: e.target.value })}
          >
            {formats.map((f) => (
              <option key={f} value={f}>
                {f}
              </option>
            ))}
          </select>
        </label>
        <label className={styles.field}>
          <span className="caption muted">Amounts</span>
          <select
            value={twoColumns ? 'two' : 'one'}
            disabled={busy}
            onChange={(e) =>
              set(
                e.target.value === 'two'
                  ? { amountColumn: null, moneyOutColumn: mapping.amountColumn ?? null, moneyInColumn: null }
                  : {
                      amountColumn: mapping.moneyOutColumn ?? null,
                      moneyOutColumn: null,
                      moneyInColumn: null,
                    },
              )
            }
          >
            <option value="one">In one column</option>
            <option value="two">Money out and in apart</option>
          </select>
        </label>
        {twoColumns ? (
          <>
            {pick('Money out', mapping.moneyOutColumn, (v) => set({ moneyOutColumn: v }), true)}
            {pick('Money in', mapping.moneyInColumn, (v) => set({ moneyInColumn: v }), true)}
          </>
        ) : (
          pick('Amount', mapping.amountColumn, (v) => set({ amountColumn: v }))
        )}
        {pick('Balance', mapping.balanceColumn, (v) => set({ balanceColumn: v }), true)}
      </div>
      <div className={styles.filters} role="group" aria-label="What it was">
        <span className="caption muted">What it was</span>
        {names.map((name, i) => (
          <label key={i} className={styles.tick}>
            <input
              type="checkbox"
              disabled={busy}
              checked={mapping.descriptionColumns.includes(i)}
              onChange={(e) =>
                set({
                  descriptionColumns: e.target.checked
                    ? [...mapping.descriptionColumns, i].sort((a, b) => a - b)
                    : mapping.descriptionColumns.filter((c) => c !== i),
                })
              }
            />
            {name}
          </label>
        ))}
      </div>
      <div className={styles.filters}>
        <label className={styles.tick}>
          <input
            type="checkbox"
            disabled={busy}
            checked={mapping.header}
            onChange={(e) => set({ header: e.target.checked })}
          />
          The first row is a header
        </label>
        <label className={styles.tick}>
          <input
            type="checkbox"
            disabled={busy}
            checked={mapping.negate}
            onChange={(e) => set({ negate: e.target.checked })}
          />
          Spending shows as positive
        </label>
      </div>
      {(draft.sample ?? []).length > 0 && (
        <div className={styles.scroll}>
          <table className={`${styles.table} ${styles.sample}`} aria-label="The file's first rows">
            <thead>
              <tr>
                {names.map((name, i) => (
                  <th key={i} scope="col">
                    {name}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {(draft.sample ?? []).slice(0, 4).map((row, i) => (
                <tr key={i}>
                  {names.map((_, j) => (
                    <td key={j}>{row[j] ?? ''}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </fieldset>
  );
}
