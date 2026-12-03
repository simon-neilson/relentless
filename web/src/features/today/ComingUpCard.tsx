import { useState } from 'react';
import { EyeOff } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { IconButton } from '../../ui/IconButton';
import { useComingUp, useHideComingUp, type ComingUpItem } from '../settings/calendarFeeds';
import styles from './Today.module.css';

const SHOWN = 3;
const DAY = new Intl.DateTimeFormat('en-AU', { weekday: 'short', day: 'numeric', month: 'short' });
const TIME = new Intl.DateTimeFormat('en-AU', { hour: '2-digit', minute: '2-digit', hour12: false });

/**
 * Coming up on Today (SPEC FR-SRC-08): the next week's dates from your calendar feeds, at most three
 * with See all. They're dates, never sessions: nothing is logged for one (FR-TRN-45). With nothing
 * coming up the card isn't there.
 */
export function ComingUpCard() {
  const comingUp = useComingUp();
  const [all, setAll] = useState(false);
  const items = comingUp.data?.items ?? [];
  if (items.length === 0) return null;
  const shown = all ? items : items.slice(0, SHOWN);
  return (
    <GlassCard className={styles.card} aria-labelledby="coming-up-title">
      <h2 id="coming-up-title" className="label">
        Coming up
      </h2>
      <ul className={styles.comingUp}>
        {shown.map((item) => (
          <Item key={item.id} item={item} />
        ))}
      </ul>
      {!all && items.length > SHOWN && (
        <Button variant="ghost" onClick={() => setAll(true)}>
          See all {items.length}
        </Button>
      )}
    </GlassCard>
  );
}

function Item({ item }: { item: ComingUpItem }) {
  const hide = useHideComingUp();
  const when = [
    DAY.format(new Date(`${item.day}T00:00:00`)),
    item.at ? TIME.format(new Date(item.at)) : null,
    item.feedName,
  ]
    .filter(Boolean)
    .join(' · ');
  return (
    <li className={styles.comingUpItem}>
      <div>
        <span>{item.title}</span>
        <span className="caption muted">{when}</span>
      </div>
      <IconButton
        label={`Hide ${item.title}`}
        onClick={() => hide.mutate(item.id!)}
        disabled={hide.isPending}
      >
        <EyeOff aria-hidden />
      </IconButton>
    </li>
  );
}
