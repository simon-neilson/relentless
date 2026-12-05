import type { ButtonHTMLAttributes, ReactNode, Ref } from 'react';
import styles from './Button.module.css';

type Variant = 'primary' | 'secondary' | 'ghost';

interface Props extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  /** Small is a 32 px pill, for answers in a list such as To check (DESIGN §6, ToCheckCard). */
  size?: 'regular' | 'small';
  icon?: ReactNode;
  ref?: Ref<HTMLButtonElement>;
}

/** Primary is the one gradient action in an area (DESIGN §1, brand gradient rules). */
export function Button({
  variant = 'secondary',
  size = 'regular',
  icon,
  children,
  className,
  ...rest
}: Props) {
  return (
    <button
      type="button"
      className={[styles.button, styles[variant], size === 'small' && styles.small, className]
        .filter(Boolean)
        .join(' ')}
      {...rest}
    >
      {icon}
      {children}
    </button>
  );
}
