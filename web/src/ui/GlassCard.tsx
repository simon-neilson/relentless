import type { HTMLAttributes } from 'react';
import styles from './GlassCard.module.css';

interface Props extends HTMLAttributes<HTMLElement> {
  hero?: boolean;
  /** Tints the glass from accent blue, for the one hero on Today (DESIGN.md §6 `GoalHero`). */
  tint?: boolean;
  as?: 'section' | 'div' | 'article';
}

export function GlassCard({ hero, tint, as: Tag = 'section', className, ...rest }: Props) {
  return (
    <Tag
      className={[styles.card, hero && styles.hero, tint && styles.tint, className].filter(Boolean).join(' ')}
      {...rest}
    />
  );
}
