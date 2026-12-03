import { vi } from 'vitest';

// A browser's passkeys for tests: PublicKeyCredential and navigator.credentials, which jsdom lacks.
// Made-up credential ids and secrets.

export interface FakeCredential {
  rawId: Uint8Array;
  /** What the passkey makes for the salt, or nothing when its manager has no PRF. */
  prf?: Uint8Array;
  /** Whether create says PRF is on, when it's asked. */
  enabled?: boolean;
  /** Whether create gives the secret at once. */
  firstAtCreate?: boolean;
}

export interface FakePasskeys {
  created: CredentialCreationOptions[];
  asked: CredentialRequestOptions[];
  restore(): void;
}

function result(credential: FakeCredential, atCreate: boolean) {
  return {
    rawId: credential.rawId.buffer,
    getClientExtensionResults: () => ({
      prf: {
        ...(atCreate ? { enabled: credential.enabled ?? !!credential.prf } : {}),
        ...(credential.prf && (!atCreate || credential.firstAtCreate)
          ? { results: { first: credential.prf } }
          : {}),
      },
    }),
  };
}

export function stubPasskeys(credential: FakeCredential | 'cancelled'): FakePasskeys {
  const created: CredentialCreationOptions[] = [];
  const asked: CredentialRequestOptions[] = [];
  const answer = (atCreate: boolean) => {
    if (credential === 'cancelled') return Promise.reject(new DOMException('Closed', 'NotAllowedError'));
    return Promise.resolve(result(credential, atCreate));
  };
  vi.stubGlobal('PublicKeyCredential', class {});
  Object.defineProperty(navigator, 'credentials', {
    configurable: true,
    value: {
      create: (options: CredentialCreationOptions) => {
        created.push(options);
        return answer(true);
      },
      get: (options: CredentialRequestOptions) => {
        asked.push(options);
        return answer(false);
      },
    },
  });
  return {
    created,
    asked,
    restore() {
      vi.unstubAllGlobals();
      delete (navigator as { credentials?: unknown }).credentials;
    },
  };
}
