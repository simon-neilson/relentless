import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { RotateCcw, Trash2 } from 'lucide-react';
import { api } from '../../api/client';
import type { Entry } from '../../api/types';
import { formatTime } from '../../lib/dates';
import { oneDp, whole } from '../../lib/format';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { EntryBadge } from './EntryBadge';
import { classOf, CLASS_LABEL, kindOf, MEAL_SLOT, SOURCE_LABEL } from './entryClass';
import styles from './EntryDetails.module.css';

/** One entry in the panel's Details tab: its figures, where it came from and what was assumed. */
export function EntryDetails({ entry }: { entry: Entry }) {
  const client = useQueryClient();
  const [deleted, setDeleted] = useState(false);
  const refresh = () => client.invalidateQueries({ queryKey: ['day', entry.occurredOn] });
  const remove = useMutation({
    mutationFn: async () => {
      const result = await api.DELETE('/api/v1/entries/{id}', { params: { path: { id: entry.id! } } });
      if (!result.response.ok) throw new Error(String(result.response.status));
    },
    onSuccess: () => {
      setDeleted(true);
      void refresh();
    },
  });
  const restore = useMutation({
    mutationFn: async () => {
      const result = await api.POST('/api/v1/entries/{id}/restore', { params: { path: { id: entry.id! } } });
      if (!result.response.ok) throw new Error(String(result.response.status));
    },
    onSuccess: () => {
      setDeleted(false);
      void refresh();
    },
  });

  const slot = entry.food?.mealSlot ? MEAL_SLOT[entry.food.mealSlot] : kindOf(entry).name;
  const heading = [slot, formatTime(entry.time)].filter(Boolean).join(' · ');
  const origin = [
    entry.provenance === 'ESTIMATED'
      ? 'Estimated'
      : entry.provenance === 'RECONSTRUCTED'
        ? 'Filled in later'
        : null,
    entry.source ? SOURCE_LABEL[entry.source] : null,
    entry.confidence != null ? `${oneDp(entry.confidence)} sure` : null,
  ]
    .filter(Boolean)
    .join(' · ');

  return (
    <div className={styles.details}>
      <p className="label">{heading}</p>
      <GlassCard className={styles.card}>
        <div className={styles.head}>
          <EntryBadge entry={entry} />
          <div>
            <p className={styles.title}>{entry.description}</p>
            <p className="muted">{origin || CLASS_LABEL[classOf(entry)]}</p>
          </div>
        </div>
        <ul className={styles.chips} aria-label="Figures">
          {figures(entry).map((figure) => (
            <li key={figure}>{figure}</li>
          ))}
        </ul>
        {(entry.assumptions?.length ?? 0) > 0 && (
          <div>
            <p className="label">Assumed</p>
            <ul className={styles.assumptions}>
              {entry.assumptions!.map((assumption, index) => (
                <li key={index}>{String(assumption)}</li>
              ))}
            </ul>
          </div>
        )}
        {entry.measurement?.note && <p className="muted">{entry.measurement.note}</p>}
        {entry.excluded && <p className="muted">Left out of your figures.</p>}
        <div className={styles.actions} aria-live="polite">
          {deleted ? (
            <>
              <span className="muted">Deleted.</span>
              <Button
                icon={<RotateCcw aria-hidden />}
                onClick={() => restore.mutate()}
                disabled={restore.isPending}
              >
                Undo
              </Button>
            </>
          ) : (
            <Button icon={<Trash2 aria-hidden />} onClick={() => remove.mutate()} disabled={remove.isPending}>
              Delete
            </Button>
          )}
          {(remove.isError || restore.isError) && <span className="muted">That didn’t work. Try again.</span>}
        </div>
      </GlassCard>
    </div>
  );
}

function figures(entry: Entry): string[] {
  const out: string[] = [];
  const food = entry.food;
  if (food) {
    if (food.quantity != null) out.push(`${oneDp(food.quantity)} ${food.unit ?? ''}`.trim());
    if (food.kcal != null) out.push(`${whole(food.kcal)} kcal`);
    if (food.proteinG != null) out.push(`P ${whole(food.proteinG)} g`);
    if (food.carbsG != null) out.push(`C ${whole(food.carbsG)} g`);
    if (food.fatG != null) out.push(`F ${whole(food.fatG)} g`);
    if (food.fibreG != null) out.push(`Fibre ${whole(food.fibreG)} g`);
    if (food.alcoholStd) out.push(`${oneDp(food.alcoholStd)} std drinks`);
  }
  const activity = entry.activity;
  if (activity) {
    if (activity.durationMin != null) out.push(`${whole(activity.durationMin)} min`);
    if (activity.distanceKm != null) out.push(`${oneDp(activity.distanceKm)} km`);
    if (activity.steps != null) out.push(`${whole(activity.steps)} steps`);
    if (activity.activeKcal != null) out.push(`${whole(activity.activeKcal)} kcal`);
    const device = [activity.sourceDevice, activity.sourceApp].filter(Boolean).join(' · ');
    if (device) out.push(device);
  }
  const m = entry.measurement;
  if (m) {
    if (m.valueKind === 'TEXT') {
      if (m.text) out.push(m.text);
    } else if (m.valueKind === 'PAIR') {
      out.push(`${m.label}: ${oneDp(m.value)}/${oneDp(m.value2)} ${m.unit}`);
    } else {
      out.push(`${m.label}: ${oneDp(m.value)} ${m.unit}`);
    }
  }
  return out;
}
