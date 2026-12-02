import type { HTMLAttributes } from 'react';
import styles from './GlassCard.module.css';

interface Props extends HTMLAttributes<HTMLElement> {
  hero?: boolean;
  as?: 'section' | 'div' | 'article';
}

export function GlassCard({ hero, as: Tag = 'section', className, ...rest }: Props) {
  return (
    <Tag className={[styles.card, hero && styles.hero, className].filter(Boolean).join(' ')} {...rest} />
  );
}
