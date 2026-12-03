import { describe, expect, it, vi } from 'vitest';
import { isMissingCode, reloadForNewBuild } from './newBuild';

function memory(): Pick<Storage, 'getItem' | 'setItem'> {
  const values = new Map<string, string>();
  return { getItem: (k) => values.get(k) ?? null, setItem: (k, v) => void values.set(k, v) };
}

describe('newBuild', () => {
  it('knows a code file that could not be fetched from any other failure', () => {
    expect(isMissingCode(new TypeError('Failed to fetch dynamically imported module: /assets/A-1.js'))).toBe(
      true,
    );
    expect(isMissingCode(new TypeError('Importing a module script failed.'))).toBe(true);
    expect(isMissingCode(new Error('Unable to preload CSS for /assets/A-1.css'))).toBe(true);
    expect(isMissingCode(new Error('The server answered 500'))).toBe(false);
    expect(isMissingCode(undefined)).toBe(false);
  });

  it('reloads once, and not again within half a minute', () => {
    const storage = memory();
    const reload = vi.fn();
    expect(reloadForNewBuild(1_000_000, storage, reload)).toBe(true);
    expect(reloadForNewBuild(1_010_000, storage, reload)).toBe(false);
    expect(reloadForNewBuild(1_040_000, storage, reload)).toBe(true);
    expect(reload).toHaveBeenCalledTimes(2);
  });

  it("doesn't reload when it can't remember having done so", () => {
    const reload = vi.fn();
    const broken = {
      getItem: () => {
        throw new Error('blocked');
      },
      setItem: () => undefined,
    };
    expect(reloadForNewBuild(1, broken, reload)).toBe(false);
    expect(reload).not.toHaveBeenCalled();
  });
});
