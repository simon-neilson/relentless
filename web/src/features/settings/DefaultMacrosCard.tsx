import { useState, type KeyboardEvent } from 'react';
import { RotateCcw } from 'lucide-react';
import { GlassCard } from '../../ui/GlassCard';
import { useSaveSetting, useSettings, type Setting } from './data';
import styles from './Settings.module.css';

const PROTEIN = 'macros.defaultProteinShare';
const FAT = 'macros.defaultFatShare';
const FIBRE = 'macros.fibrePerThousandKcal';

/** A share of the budget as a whole percentage. */
const percent = (share: unknown) => Math.round(Number(share ?? 0) * 100);

/**
 * Default macro targets (FR-TRD-17, D78): for a macro with no goal of its own, Today's bar fills
 * against these shares of the day's calorie budget. Carbs get what's left. A goal always wins.
 */
export function DefaultMacrosCard() {
  const settings = useSettings();
  const save = useSaveSetting();
  const all = settings.data?.settings ?? [];
  const find = (key: string) => all.find((s) => s.key === key);
  const protein = find(PROTEIN);
  const fat = find(FAT);
  const fibre = find(FIBRE);
  if (!protein || !fat || !fibre) return null;

  const carbs = Math.max(0, 100 - percent(protein.value) - percent(fat.value));
  const changed = [protein, fat, fibre].filter((s) => s.overridden);

  return (
    <GlassCard className={styles.card} aria-labelledby="default-macros">
      <h3 id="default-macros" className={styles.cardTitle}>
        Daily macro targets
      </h3>
      <p className="caption muted">
        A macro without a goal of its own fills against a share of the day’s calorie budget. A goal of your
        own always wins, and these are never goals.
      </p>
      <ul className={styles.rows}>
        <ShareRow
          key={`p${String(protein.value)}`}
          setting={protein}
          label="Protein"
          other={percent(fat.value)}
          onSave={(value) => save.mutate({ key: PROTEIN, value })}
        />
        <ShareRow
          key={`f${String(fat.value)}`}
          setting={fat}
          label="Fat"
          other={percent(protein.value)}
          onSave={(value) => save.mutate({ key: FAT, value })}
        />
        <li className={styles.row}>
          <div className={styles.rowText}>
            <span className={styles.rowLabel}>Carbs</span>
            <span className="caption muted">What’s left of the budget</span>
          </div>
          <span className={styles.control} data-testid="carbs-share">
            {carbs}%
          </span>
        </li>
        <FibreRow
          key={String(fibre.value)}
          setting={fibre}
          onSave={(value) => save.mutate({ key: FIBRE, value })}
        />
      </ul>
      {changed.length > 0 && (
        <div>
          <button
            type="button"
            className={styles.link}
            disabled={save.isPending}
            onClick={() => changed.forEach((s) => save.mutate({ key: s.key ?? '', value: null }))}
          >
            <RotateCcw aria-hidden /> Back to the defaults
          </button>
        </div>
      )}
      {save.isError && <p className={styles.problem}>Not saved. Try again.</p>}
    </GlassCard>
  );
}

/** A share typed as a whole percentage, kept to the setting's range and under 100% with [other]. */
function ShareRow({
  setting,
  label,
  other,
  onSave,
}: {
  setting: Setting;
  label: string;
  other: number;
  onSave: (share: number) => void;
}) {
  const shown = String(percent(setting.value));
  const [raw, setRaw] = useState(shown);
  const id = `default-${label.toLowerCase()}`;
  const min = percent(setting.min ?? 0);
  const max = percent(setting.max ?? 1);
  const typed = Number(raw);
  const problem =
    raw.trim() === '' || !Number.isFinite(typed)
      ? 'Type a number'
      : typed < min || typed > max
        ? `Between ${min}% and ${max}%`
        : typed + other > 100
          ? 'Protein and fat come to more than the whole budget'
          : null;
  const commit = () => {
    if (problem || raw === shown) return;
    onSave(Math.round(typed) / 100);
  };
  return (
    <li className={styles.row}>
      <div className={styles.rowText}>
        <span className={styles.rowLabel} id={id}>
          {label}
        </span>
        <span className="caption muted">% of the day’s budget</span>
      </div>
      <span className={styles.numberWrap}>
        <input
          className={`${styles.input} ${styles.number}`}
          inputMode="numeric"
          aria-labelledby={id}
          aria-invalid={problem ? true : undefined}
          value={raw}
          onChange={(e) => setRaw(e.target.value)}
          onBlur={commit}
          onKeyDown={(e: KeyboardEvent<HTMLInputElement>) => {
            if (e.key === 'Enter') commit();
            if (e.key === 'Escape') setRaw(shown);
          }}
        />
        {problem && <span className={styles.problem}>{problem}</span>}
      </span>
    </li>
  );
}

function FibreRow({ setting, onSave }: { setting: Setting; onSave: (grams: number) => void }) {
  const shown = String(setting.value ?? '');
  const [raw, setRaw] = useState(shown);
  const typed = Number(raw);
  const min = setting.min ?? 0;
  const max = setting.max ?? 40;
  const problem =
    raw.trim() === '' || !Number.isFinite(typed)
      ? 'Type a number'
      : typed < min || typed > max
        ? `Between ${min} and ${max}`
        : null;
  const commit = () => {
    if (problem || raw === shown) return;
    onSave(typed);
  };
  return (
    <li className={styles.row}>
      <div className={styles.rowText}>
        <span className={styles.rowLabel} id="default-fibre">
          Fibre
        </span>
        <span className="caption muted">g for each 1,000 kcal of the budget</span>
      </div>
      <span className={styles.numberWrap}>
        <input
          className={`${styles.input} ${styles.number}`}
          inputMode="decimal"
          aria-labelledby="default-fibre"
          aria-invalid={problem ? true : undefined}
          value={raw}
          onChange={(e) => setRaw(e.target.value)}
          onBlur={commit}
          onKeyDown={(e: KeyboardEvent<HTMLInputElement>) => {
            if (e.key === 'Enter') commit();
            if (e.key === 'Escape') setRaw(shown);
          }}
        />
        {problem && <span className={styles.problem}>{problem}</span>}
      </span>
    </li>
  );
}
