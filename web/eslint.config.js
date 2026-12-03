import js from '@eslint/js';
import globals from 'globals';
import reactHooks from 'eslint-plugin-react-hooks';
import tseslint from 'typescript-eslint';

export default tseslint.config(
  { ignores: ['dist', 'coverage', 'src/api/schema.d.ts'] },
  {
    files: ['**/*.{ts,tsx}'],
    extends: [js.configs.recommended, ...tseslint.configs.recommended],
    languageOptions: { ecmaVersion: 2023, globals: globals.browser },
    plugins: { 'react-hooks': reactHooks },
    rules: {
      ...reactHooks.configs.recommended.rules,
      // Health data must never reach browser storage (FR-WEB-11): only src/lib/prefs.ts (and
      // src/auth/browser.ts, below) may touch it.
      'no-restricted-globals': [
        'error',
        { name: 'localStorage', message: 'Use src/lib/prefs.ts; health data never goes in browser storage.' },
        { name: 'sessionStorage', message: 'Health data never goes in browser storage (FR-WEB-11).' },
        { name: 'indexedDB', message: 'Health data never goes in browser storage (FR-WEB-11).' },
      ],
    },
  },
  {
    files: ['src/lib/prefs.ts'],
    rules: { 'no-restricted-globals': 'off' },
  },
  {
    // Signing in with Microsoft or Apple keeps a random verifier and where to come back to for the
    // minute the person is at the provider: nothing about their health (D58).
    files: ['src/auth/browser.ts', 'src/auth/AuthGate.test.tsx', 'src/auth/SignInPage.test.tsx'],
    rules: { 'no-restricted-globals': 'off' },
  },
  {
    files: ['scripts/**/*.mjs'],
    languageOptions: { globals: globals.node },
  },
);
