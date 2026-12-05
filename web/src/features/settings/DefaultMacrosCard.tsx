import { useState, type KeyboardEvent } from 'react';
import { RotateCcw, Target } from 'lucide-react';
import { isoDate, today } from '../../lib/dates';
import { GlassCard } from '../../ui/GlassCard';
import { useDayStats } from '../today/data';
import { useSaveSetting, useSettings, type Setting } from './data';
import { MACROS, macroSplit, ownGoals, type MacroSplit } from './macroSplit';
import styles from './Settings.module.css';

const PROTEIN = 'macros.defaultProteinShare';
const FAT = 'macros.defaultFatShare';
const FIBRE = 'macros.fibrePerThousandKcal';

/** A share of the budget as a whole percentage. */
const percent = (share: unknown) => Math.round(Number(share ?? 0) * 100);
const whole = (n: number) => Math.round(n).toLocaleString('en-AU');

/**
 * Default macro targets (FR-TRD-17, D78): how the day's calorie budget splits between macros, for
 * a macro with no goal of its own. A split bar shows the whole budget, and each row its share and
 * the grams it comes to at today's budget. A macro with a goal of its own shows that goal instead.
 */
export function DefaultMacrosCard() {
  const settings = useSettings();
  const save = useSaveSetting();
  const day = useDayStats(isoDate(today())).data;
  // What's typed but not yet saved, so the split and grams follow as you type.
  const [typed, setTyped] = useState<{ protein?: number; fat?: number }>({});
  const all = settings.data?.settings ?? [];
  const find = (key: string) => all.find((s) => s.key === key);
  const protein = find(PROTEIN);
  const fat = find(FAT);
  const fibre = find(FIBRE);
  if (!protein || !fat || !fibre) return null;

  const budget = day?.budget?.budget ?? null;
  const split = macroSplit({
    budget,
    own: ownGoals(day),
    proteinPct: typed.protein ?? percent(protein.value),
    fatPct: typed.fat ?? percent(fat.value),
    fibrePerThousand: Number(fibre.value ?? 0),
  });
  const changed = [protein, fat, fibre].filter((s) => s.overridden);
  const goalNote = (grams: number | undefined) => `From your goal of ${whole(grams ?? 0)} g`;

  return (
    <GlassCard className={styles.card} aria-labelledby="default-macros">
      <h3 id="default-macros" className={styles.cardTitle}>
        Daily macro targets
      </h3>
      <p className="caption muted">
        How your calorie budget splits between macros. Today’s bars fill against these when a macro has no
        goal of its own.
      </p>
      <SplitBar split={split} />
      <ul className={styles.rows}>
        <MacroRow
          colour="protein"
          label="Protein"
          note={split.own.has(MACROS.protein) ? goalNote(split.grams?.protein) : undefined}
          grams={split.grams?.protein}
        >
          {split.own.has(MACROS.protein) ? (
            <GoalPill />
          ) : (
            <ShareInput
              key={`p${String(protein.value)}`}
              setting={protein}
              label="Protein"
              other={percent(fat.value)}
              onTyped={(n) => setTyped((t) => ({ ...t, protein: n }))}
              onSave={(value) => save.mutate({ key: PROTEIN, value })}
            />
          )}
        </MacroRow>
        <MacroRow
          colour="fat"
          label="Fat"
          note={split.own.has(MACROS.fat) ? goalNote(split.grams?.fat) : undefined}
          grams={split.grams?.fat}
        >
          {split.own.has(MACROS.fat) ? (
            <GoalPill />
          ) : (
            <ShareInput
              key={`f${String(fat.value)}`}
              setting={fat}
              label="Fat"
              other={percent(protein.value)}
              onTyped={(n) => setTyped((t) => ({ ...t, fat: n }))}
              onSave={(value) => save.mutate({ key: FAT, value })}
            />
          )}
        </MacroRow>
        <MacroRow
          colour="carbs"
          label="Carbs"
          note={split.own.has(MACROS.carbs) ? goalNote(split.grams?.carbs) : 'The rest of the budget'}
          grams={split.grams?.carbs}
        >
          {split.own.has(MACROS.carbs) ? (
            <GoalPill />
          ) : (
            <span className={styles.restBox} data-testid="carbs-share">
              <span className="muted">rest</span> {Math.round(split.shares.carbs * 100)}%
            </span>
          )}
        </MacroRow>
        <MacroRow
          label="Fibre"
          note={split.own.has(MACROS.fibre) ? goalNote(split.grams?.fibre) : 'per 1,000 kcal of the budget'}
          grams={split.grams?.fibre}
        >
          {split.own.has(MACROS.fibre) ? (
            <GoalPill />
          ) : (
            <FibreInput
              key={String(fibre.value)}
              setting={fibre}
              onSave={(value) => save.mutate({ key: FIBRE, value })}
            />
          )}
        </MacroRow>
      </ul>
      <div className={styles.macroFoot}>
        <p className="caption muted">
          {budget == null
            ? 'Grams show once Today has a calorie budget.'
            : `Grams at today’s budget of ${whole(budget)} kcal. They move with it.`}
        </p>
        {changed.length > 0 && (
          <button
            type="button"
            className={styles.link}
            disabled={save.isPending}
            onClick={() => {
              setTyped({});
              changed.forEach((s) => save.mutate({ key: s.key ?? '', value: null }));
            }}
          >
            <RotateCcw aria-hidden /> Back to defaults
          </button>
        )}
      </div>
      {save.isError && <p className={styles.problem}>Not saved. Try again.</p>}
    </GlassCard>
  );
}

/** The budget split between protein, fat and carbs, with each part's share above it. */
function SplitBar({ split }: { split: MacroSplit }) {
  const parts = (
    [
      ['protein', 'Protein', split.shares.protein],
      ['fat', 'Fat', split.shares.fat],
      ['carbs', 'Carbs', split.shares.carbs],
    ] as const
  ).filter(([, , share]) => share > 0);
  const label = parts.map(([, name, share]) => `${name} ${Math.round(share * 100)}%`).join(', ');
  return (
    <div className={styles.split} role="img" aria-label={`Budget split: ${label}`} data-testid="macro-split">
      <div className={styles.splitLabels} aria-hidden>
        {parts.map(([key, name, share]) => (
          <span key={key} style={{ flex: share }}>
            {name} {Math.round(share * 100)}%
          </span>
        ))}
      </div>
      <div className={styles.splitBar} aria-hidden>
        {parts.map(([key, , share]) => (
          <i key={key} className={styles[`macro_${key}`]} style={{ flex: share }} />
        ))}
      </div>
    </div>
  );
}

function MacroRow({
  colour,
  label,
  note,
  grams,
  children,
}: {
  colour?: 'protein' | 'fat' | 'carbs';
  label: string;
  note?: string;
  grams: number | undefined;
  children: React.ReactNode;
}) {
  return (
    <li className={`${styles.row} ${styles.macroRow}`}>
      <div className={styles.rowText}>
        <span className={styles.rowLabel} id={`default-${label.toLowerCase()}`}>
          {colour && <i className={`${styles.macroDot} ${styles[`macro_${colour}`]}`} aria-hidden />}
          {label}
        </span>
        {note && <span className="caption muted">{note}</span>}
      </div>
      <span className={styles.control}>{children}</span>
      <span className={styles.macroGrams}>
        {grams == null ? (
          ''
        ) : (
          <>
            {whole(grams)}
            <small> g</small>
          </>
        )}
      </span>
    </li>
  );
}

function GoalPill() {
  return (
    <span className={styles.goalPill}>
      <Target aria-hidden /> Your goal
    </span>
  );
}

/** A share typed as a whole percentage, kept to the setting's range and under 100% with [other]. */
function ShareInput({
  setting,
  label,
  other,
  onTyped,
  onSave,
}: {
  setting: Setting;
  label: string;
  other: number;
  onTyped: (percent: number | undefined) => void;
  onSave: (share: number) => void;
}) {
  const shown = String(percent(setting.value));
  const [raw, setRaw] = useState(shown);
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
    <span className={styles.numberWrap}>
      <span className={styles.suffixed}>
        <input
          className={`${styles.input} ${styles.number}`}
          inputMode="numeric"
          aria-labelledby={`default-${label.toLowerCase()}`}
          aria-invalid={problem ? true : undefined}
          value={raw}
          onChange={(e) => {
            setRaw(e.target.value);
            const n = Number(e.target.value);
            onTyped(e.target.value.trim() !== '' && Number.isFinite(n) ? Math.round(n) : undefined);
          }}
          onBlur={commit}
          onKeyDown={(e: KeyboardEvent<HTMLInputElement>) => {
            if (e.key === 'Enter') commit();
            if (e.key === 'Escape') {
              setRaw(shown);
              onTyped(undefined);
            }
          }}
        />
        <span className="muted">% of budget</span>
      </span>
      {problem && <span className={styles.problem}>{problem}</span>}
    </span>
  );
}

function FibreInput({ setting, onSave }: { setting: Setting; onSave: (grams: number) => void }) {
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
    <span className={styles.numberWrap}>
      <span className={styles.suffixed}>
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
        <span className="muted">g</span>
      </span>
      {problem && <span className={styles.problem}>{problem}</span>}
    </span>
  );
}
