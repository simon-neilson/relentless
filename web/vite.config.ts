import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';
import { readFileSync } from 'node:fs';

const { version } = JSON.parse(readFileSync(new URL('./package.json', import.meta.url), 'utf8')) as {
  version: string;
};
const sha = process.env.GITHUB_SHA?.slice(0, 7);

// The API serves this app from the same origin in production (D36). In development, Vite proxies
// /api to a local API on port 8080 so cookies and paths behave the same way.
export default defineConfig({
  plugins: [react()],
  define: {
    __APP_VERSION__: JSON.stringify(sha ? `${version}+${sha}` : version),
  },
  server: {
    port: 5173,
    proxy: { '/api': 'http://localhost:8080' },
  },
  build: {
    target: 'es2022',
    sourcemap: false,
    // Fonts and everything else ship from our own origin; nothing is loaded from a CDN (SPEC §8.8).
    assetsInlineLimit: 0,
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    // e2e/ holds the browser journeys, which Playwright runs against the real stack.
    include: ['src/**/*.test.{ts,tsx}'],
    css: false,
    // Coverage is measured on every run. The floors sit just under where the suite stands, so it
    // can only go up (TEST-STRATEGY §5.1); raise them as tests are added.
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,tsx}'],
      exclude: ['src/**/*.test.{ts,tsx}', 'src/test/**', 'src/api/schema.d.ts', 'src/main.tsx'],
      reporter: ['text-summary'],
      thresholds: { lines: 47, statements: 46, functions: 42, branches: 35 },
    },
  },
});
