import type { LucideIcon } from 'lucide-react';
import {
  BookUser,
  Dumbbell,
  FileUp,
  History,
  Library,
  NotebookPen,
  Settings,
  Sparkles,
  Sun,
  TrendingUp,
} from 'lucide-react';
import type { PanelTab } from './panel';

/** An area of the web app in the navigation. Areas are added as their slices land (SPEC §13, M11). */
export interface Area {
  path: string;
  label: string;
  icon: LucideIcon;
  /** Under "You" in the sidebar, rather than the main five. */
  personal?: boolean;
  /** Its number key (WEB.md §6): 1 Today, 2 Log, 3 Train, 4 Trends, 5 Coach. */
  shortcut?: number;
  /** Opens this tab of the side panel rather than a screen (WEB.md §3: Log lives in the panel). */
  panel?: PanelTab;
}

export const AREAS: Area[] = [
  { path: '/', label: 'Today', icon: Sun, shortcut: 1 },
  { path: '#log', label: 'Log', icon: NotebookPen, shortcut: 2, panel: 'log' },
  { path: '/train', label: 'Train', icon: Dumbbell, shortcut: 3 },
  { path: '/trends', label: 'Trends', icon: TrendingUp, shortcut: 4 },
  { path: '/coach', label: 'Coach', icon: Sparkles, shortcut: 5 },
  { path: '/you/coach', label: 'Your coach', icon: BookUser, personal: true },
  { path: '/you/libraries', label: 'Libraries', icon: Library, personal: true },
  { path: '/you/imports', label: 'Imports', icon: FileUp, personal: true },
  { path: '/you/history', label: 'History', icon: History, personal: true },
  { path: '/you/settings', label: 'Settings', icon: Settings, personal: true },
];
