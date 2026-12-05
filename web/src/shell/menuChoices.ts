import { useSyncExternalStore } from 'react';
import { readPref, writePref } from '../lib/prefs';

// Sidebar items a person can add to the web's menu (Settings, Sessions & training, "In the menu").
// Only whether an item shows is kept, in this browser: a harmless preference (FR-WEB-11).

export type MenuChoice = 'imports';

const listeners = new Set<() => void>();

function key(choice: MenuChoice): string {
  return `menu.${choice}`;
}

/** Whether [choice] is in the menu. Off until it's chosen. */
export function useMenuChoice(choice: MenuChoice): boolean {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => readPref(key(choice), false),
    () => false,
  );
}

export function setMenuChoice(choice: MenuChoice, shown: boolean): void {
  writePref(key(choice), shown);
  listeners.forEach((listener) => listener());
}
