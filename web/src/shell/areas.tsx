import type { LucideIcon } from 'lucide-react';
import { Sun, TrendingUp } from 'lucide-react';

/** An area of the web app in the navigation. Areas are added as their slices land (SPEC §13, M11). */
export interface Area {
  path: string;
  label: string;
  icon: LucideIcon;
  /** Under "You" in the sidebar, rather than the main five. */
  personal?: boolean;
}

export const AREAS: Area[] = [
  { path: '/', label: 'Today', icon: Sun },
  { path: '/trends', label: 'Trends', icon: TrendingUp },
];
