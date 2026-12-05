import { describe, expect, it } from 'vitest';
import page from './SettingsPage.tsx?raw';
import { searchEntries, searchWords, WEB_CATEGORIES, WEB_PLACES, type SettingsEntry } from './settingsIndex';

// Search settings' matching on the web (FR-SET-08), on made-up entries, and the guards on its data.
const entry = (name: string, extra: Partial<SettingsEntry> = {}): SettingsEntry => ({
  id: name,
  name,
  place: 'Somewhere',
  also: [],
  everyday: true,
  ...extra,
});
const names = (query: string, entries: SettingsEntry[]) =>
  searchEntries(entries, query).map((h) => h.entry.name);

describe('matching', () => {
  it('needs every word to start a word, ignoring case, accents and "&"', () => {
    const entries = [
      entry('Gym weights', { also: ['pounds'] }),
      entry('Privacy & security'),
      entry('Café hours'),
    ];
    expect(names('pou', entries)).toEqual(['Gym weights']);
    expect(names('privacy and', entries)).toEqual(['Privacy & security']);
    expect(names('CAFE', entries)).toEqual(['Café hours']);
    expect(names('ights', entries)).toEqual([]);
    expect(searchWords('Something’s off?')).toEqual(['somethings', 'off']);
  });

  it('forgives one letter from four letters, in names and also-called words only', () => {
    const entries = [
      entry('Reminders', { description: 'Notifications each morning' }),
      entry('Lock after', { also: ['timeout'] }),
    ];
    expect(names('remnders', entries)).toEqual(['Reminders']);
    expect(names('timout', entries)).toEqual(['Lock after']);
    expect(names('notifcations', entries)).toEqual([]);
    expect(names('lok', entries)).toEqual([]);
  });

  it('ranks the name, then also-called, place and description; then everyday and shorter', () => {
    const entries = [
      entry('Quiet hours', { description: 'No sound at night' }),
      entry('Rest buzz', { place: 'Sound and buzz' }),
      entry('Timer', { also: ['sound'] }),
      entry('Sound advanced', { everyday: false }),
      entry('Rest timer sound'),
      entry('Sound'),
    ];
    expect(names('sound', entries)).toEqual([
      'Sound',
      'Sound advanced',
      'Rest timer sound',
      'Timer',
      'Rest buzz',
      'Quiet hours',
    ]);
  });

  it('shows at most twenty', () => {
    const entries = Array.from({ length: 30 }, (_, i) => entry(`Setting ${i}`));
    expect(searchEntries(entries, 'setting')).toHaveLength(20);
  });
});

describe('the data', () => {
  it('has at most eight categories, and every place names one the web shows', () => {
    expect(WEB_CATEGORIES.length).toBeLessThanOrEqual(8);
    const shown = new Set(WEB_CATEGORIES.map((c) => c.id));
    for (const place of WEB_PLACES) expect(shown.has(place.category), place.anchor).toBe(true);
  });

  it('puts every place’s anchor on the Settings page', () => {
    const anchors = new Set([...page.matchAll(/<Anchor (?:key=\{[^}]+\} )?id="([^"]+)"/g)].map((m) => m[1]));
    for (const place of WEB_PLACES) expect(anchors.has(place.anchor), place.anchor).toBe(true);
  });
});
