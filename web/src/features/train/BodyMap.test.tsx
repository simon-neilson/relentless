import { render, screen } from '@testing-library/react';
import { BodyMap } from './BodyMap';
import figure from './body-map.json';

/** The system's muscle keys (the training library's seed data). */
const SYSTEM_MUSCLES = [
  'upper_chest',
  'mid_chest',
  'lower_chest',
  'lats',
  'mid_back',
  'upper_traps',
  'lower_back',
  'front_delts',
  'side_delts',
  'rear_delts',
  'biceps',
  'triceps',
  'forearms',
  'quads',
  'hamstrings',
  'glutes',
  'calves',
  'adductors',
  'abductors',
  'abs',
  'obliques',
];

describe('BodyMap', () => {
  it('draws every system muscle, mirrored left and right', () => {
    const views: Record<string, string[]>[] = [figure.front.muscles, figure.back.muscles];
    for (const key of SYSTEM_MUSCLES) {
      const paths = views.flatMap((muscles) => muscles[key] ?? []);
      expect(paths.length, key).toBeGreaterThan(0);
      expect(paths.length % 2, key).toBe(0);
    }
  });

  it('shades the muscles worked, glows them, and picks out the highlighted one', () => {
    const { container } = render(
      <BodyMap
        intensity={
          new Map([
            ['mid_chest', 1],
            ['triceps', 0.5],
            ['a_muscle_the_figure_does_not_draw', 1],
          ])
        }
        label="Body map"
        highlight="triceps"
      />,
    );
    expect(screen.getByRole('img', { name: 'Body map' })).toBeInTheDocument();
    const shaded = [...container.querySelectorAll<SVGGElement>('g[style]')];
    expect(shaded.map((g) => g.querySelector('title')?.textContent).sort()).toEqual(['mid chest', 'triceps']);
    // Mid chest is on the front only; triceps on the back only. Two paths each, one per side.
    const glowing = container.querySelectorAll('g[filter] path');
    expect(glowing).toHaveLength(figure.front.muscles.mid_chest.length + figure.back.muscles.triceps.length);
    const highlighted = shaded.find((g) => g.querySelector('title')?.textContent === 'triceps');
    expect(highlighted?.getAttribute('class')).toMatch(/bodyHighlight/);
  });
});
