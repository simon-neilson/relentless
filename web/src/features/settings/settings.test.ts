import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import {
  ago,
  deviceLine,
  groupOf,
  listText,
  numberProblem,
  parseList,
  searchSettings,
  settingValue,
  type Setting,
} from './data';
import { formatValue, groupLabel, plainDescription, profileChanges } from './SettingsPage';

const integer: Setting = fixture({
  key: 'web.lockAfterMinutes',
  type: 'INTEGER',
  min: 5,
  max: 240,
  nullable: false,
});
const decimal: Setting = fixture({
  key: 'ai.monthlyBudgetAud',
  type: 'DECIMAL',
  min: 0,
  max: 1000,
  nullable: false,
});

describe('numberProblem', () => {
  it('accepts a number in range', () => {
    expect(numberProblem(integer, '45')).toBeNull();
    expect(numberProblem(decimal, '12.5')).toBeNull();
  });

  it('says what is wrong', () => {
    expect(numberProblem(integer, '4')).toBe('At least 5.');
    expect(numberProblem(integer, '241')).toBe('At most 240.');
    expect(numberProblem(integer, '7.5')).toBe('Enter a whole number.');
    expect(numberProblem(integer, 'soon')).toBe('Enter a number.');
    expect(numberProblem(integer, '')).toBe('Enter a number.');
    expect(numberProblem({ ...integer, nullable: true }, '')).toBeNull();
  });
});

describe('settings', () => {
  const all: Setting[] = [
    fixture({ key: 'day.cutoffHour', description: 'Entries logged after midnight', value: 3 }),
    fixture({ key: 'trend.weightAlpha', description: 'Smoothing for the weight trend', value: 0.1 }),
    fixture({ key: 'ai.skipExactRepeats', description: 'Log an exact repeat', value: false }),
  ];

  it('finds by key or description, every word', () => {
    expect(searchSettings(all, 'weight').map((s) => s.key)).toEqual(['trend.weightAlpha']);
    expect(searchSettings(all, 'midnight day').map((s) => s.key)).toEqual(['day.cutoffHour']);
    expect(searchSettings(all, '  ')).toHaveLength(3);
  });

  it('groups by the first part of the key', () => {
    expect(groupOf('reminders.morning.enabled')).toBe('reminders');
    expect(groupOf('plain')).toBe('plain');
  });

  it('names groups plainly', () => {
    expect(groupLabel('bodyPhotos')).toBe('Body photos');
    expect(groupLabel('ai')).toBe('AI');
    expect(groupLabel('day')).toBe('Day');
  });

  it('reads a value with a fallback', () => {
    expect(settingValue(all, 'ai.skipExactRepeats', true)).toBe(false);
    expect(settingValue(all, 'missing', 30)).toBe(30);
  });

  it('reads and writes list settings as text (FR-TRN-20)', () => {
    const plates: Setting = fixture({ key: 'training.plates.kg', type: 'NUMBERS', min: 0.25, max: 50 });
    const ramp: Setting = fixture({ key: 'training.warmupRamp', type: 'STEPS', min: 0, max: 95 });
    expect(listText(plates, [25, 20, 2.5])).toBe('25, 20, 2.5');
    expect(parseList(plates, '25, 20,2.5')).toEqual({ value: [25, 20, 2.5] });
    expect(parseList(plates, '25, 80')).toHaveProperty('problem');
    const steps = [
      { percent: 0, reps: 10 },
      { percent: 50, reps: 5 },
    ];
    expect(listText(ramp, steps)).toBe('bar × 10, 50% × 5');
    expect(parseList(ramp, 'bar × 10, 50% x 5')).toEqual({ value: steps });
    expect(parseList(ramp, '120% × 1')).toHaveProperty('problem');
    expect(formatValue(plates, [])).toBe('None');
  });

  it('reads values plainly', () => {
    expect(formatValue(fixture({ key: 'x', type: 'BOOLEAN' }), true)).toBe('On');
    expect(formatValue(fixture({ key: 'day.cutoffHour', type: 'INTEGER' }), 0)).toBe('Midnight');
    expect(formatValue(fixture({ key: 'day.cutoffHour', type: 'INTEGER' }), 3)).toBe('3 am');
    expect(formatValue(fixture({ key: 'photos.retention', type: 'CHOICE' }), '30d')).toBe('For 30 days');
    expect(formatValue(fixture({ key: 'x', type: 'DECIMAL' }), null)).toBe('Not set');
  });

  it('leaves spec references out of descriptions', () => {
    expect(plainDescription('Monthly AI budget in A$ (FR-SET-04)')).toBe('Monthly AI budget in A$');
    expect(plainDescription('Whether food photos are kept (SPEC §9.5)')).toBe('Whether food photos are kept');
    expect(plainDescription('Undo window (in minutes) after saving')).toBe(
      'Undo window (in minutes) after saving',
    );
  });
});

describe('profileChanges', () => {
  const before = {
    preferredName: 'Sam',
    units: 'METRIC' as const,
    gymWeightUnit: 'KG' as const,
    bodyWeightUnit: 'KG' as const,
    weekStart: 'MONDAY' as const,
    timezone: 'Australia/Melbourne',
    heightCm: '170',
    dob: '',
    sex: '' as const,
  };

  it('sends only what changed', () => {
    expect(profileChanges(before, before)).toEqual({});
    expect(profileChanges(before, { ...before, weekStart: 'SUNDAY', heightCm: '171.5' })).toEqual({
      weekStart: 'SUNDAY',
      heightCm: 171.5,
    });
  });

  it('sends the gym weights unit only when it changed (FR-TRN-49)', () => {
    expect(profileChanges(before, { ...before, gymWeightUnit: 'LB' })).toEqual({ gymWeightUnit: 'LB' });
  });

  it('sends the body weight unit only when it changed (FR-MEAS-02)', () => {
    expect(profileChanges(before, { ...before, bodyWeightUnit: 'LB' })).toEqual({ bodyWeightUnit: 'LB' });
  });

  it("never sends a cleared field, which can't be unset", () => {
    expect(profileChanges(before, { ...before, preferredName: '  ', heightCm: '' })).toEqual({});
  });
});

describe('devices', () => {
  const now = new Date('2026-12-02T10:00:00Z');

  it('says how long ago, in words', () => {
    expect(ago(new Date('2026-12-02T09:59:40Z'), now)).toBe('just now');
    expect(ago(new Date('2026-12-02T09:55:00Z'), now)).toBe('5 minutes ago');
    expect(ago(new Date('2026-12-02T07:00:00Z'), now)).toBe('3 hours ago');
    expect(ago(new Date('2026-12-01T09:00:00Z'), now)).toBe('yesterday');
    expect(ago(new Date('2026-11-01T09:00:00Z'), now)).toBe('on 1 Nov');
  });

  it('reads as the design has it', () => {
    expect(
      deviceLine(
        fixture({
          signedInAt: '2026-11-28T01:00:00Z',
          lastUsedAt: '2026-12-02T09:55:00Z',
          label: 'Chrome on macOS',
        }),
        now,
      ),
    ).toBe('Signed in 28 Nov · used 5 minutes ago');
  });
});
