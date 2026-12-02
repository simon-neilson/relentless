import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach } from 'vitest';

afterEach(() => cleanup());

// In a browser a relative URL such as /api/v1/entries resolves against the page's address. Node's
// Request doesn't know the page, so the API client couldn't make a request in tests. This one
// resolves it as the browser would. It's set before the client is created, which keeps it.
const NodeRequest = globalThis.Request;
globalThis.Request = class extends NodeRequest {
  constructor(input: RequestInfo | URL, init?: RequestInit) {
    super(
      typeof input === 'string' && input.startsWith('/') ? new URL(input, window.location.origin) : input,
      init,
    );
  }
} as typeof Request;
