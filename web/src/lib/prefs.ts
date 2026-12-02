// Harmless per-browser preferences, such as panel widths. Health data never goes here (FR-WEB-11):
// this is the only module allowed to touch localStorage, and it only stores what its callers name.
// Storage can be missing or throw (private windows, blocked site data), so every call is guarded.

const PREFIX = 'relentless.pref.';

export function readPref<T>(key: string, fallback: T): T {
  try {
    const raw = window.localStorage.getItem(PREFIX + key);
    return raw === null ? fallback : (JSON.parse(raw) as T);
  } catch {
    return fallback;
  }
}

export function writePref<T>(key: string, value: T): void {
  try {
    window.localStorage.setItem(PREFIX + key, JSON.stringify(value));
  } catch {
    // Not kept; the default applies next time.
  }
}
