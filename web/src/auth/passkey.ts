// A passkey's copy of a Private account's key (SPEC FR-KEY-03, FR-KEY-06, ADR 0011).
//
// A passkey that supports the PRF extension turns a fixed salt into 32 secret bytes that only it
// can make again. Those bytes are the copy's secret: the server keeps the key wrapped with them and
// never sees them at rest, so the server doesn't check the passkey's signature. Holding the bytes
// is the proof. The phone uses the same salt, so a passkey made on one opens the key on the other.
//
// The relying party is the page's own address, the API's, so it matches the phone's.

import { toBase64Url, fromBase64Url } from './approval';

const SALT_TEXT = 'relentless key copy v1';

/** A passkey that can't make the secret: its manager doesn't support PRF (FR-KEY-03). */
export class NoPrfError extends Error {}

/** The person closed the passkey prompt, or no passkey was there to choose. */
export class PasskeyCancelledError extends Error {}

export interface PasskeySecret {
  /** The credential's id, base64url, as the API keeps it. */
  credentialId: string;
  /** The PRF output, base64url, as the copy's secret. */
  secret: string;
}

/** Whether this browser can use passkeys at all. Whether a passkey can hold a copy shows once it's made. */
export function passkeysWork(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.PublicKeyCredential !== 'undefined' &&
    !!navigator.credentials
  );
}

async function salt(): Promise<ArrayBuffer> {
  return crypto.subtle.digest('SHA-256', new TextEncoder().encode(SALT_TEXT));
}

/** The salt, base64url: the phone uses the same one. */
export async function passkeySalt(): Promise<string> {
  return toBase64Url(new Uint8Array(await salt()));
}

function random(length: number): Uint8Array<ArrayBuffer> {
  return crypto.getRandomValues(new Uint8Array(length));
}

function uuidBytes(id: string): Uint8Array<ArrayBuffer> {
  const hex = id.replace(/-/g, '');
  return Uint8Array.from(hex.match(/../g) ?? [], (pair) => parseInt(pair, 16));
}

function prfFirst(credential: PublicKeyCredential): Uint8Array | undefined {
  const results = credential.getClientExtensionResults() as {
    prf?: { enabled?: boolean; results?: { first?: BufferSource } };
  };
  const first = results.prf?.results?.first;
  if (!first) return undefined;
  return ArrayBuffer.isView(first)
    ? new Uint8Array(first.buffer, first.byteOffset, first.byteLength)
    : new Uint8Array(first);
}

function cancelled(error: unknown): boolean {
  return error instanceof DOMException && (error.name === 'NotAllowedError' || error.name === 'AbortError');
}

/**
 * Makes a passkey for this account and the secret it makes for the salt. Some browsers give the
 * secret as the passkey is made; the others are asked once more, for the same passkey.
 */
export async function makePasskey(account: { id: string; name: string }): Promise<PasskeySecret> {
  const first = await salt();
  let made: PublicKeyCredential | null;
  try {
    made = (await navigator.credentials.create({
      publicKey: {
        rp: { id: location.hostname, name: 'Relentless' },
        user: { id: uuidBytes(account.id), name: account.name, displayName: account.name },
        challenge: random(32),
        pubKeyCredParams: [
          { type: 'public-key', alg: -7 },
          { type: 'public-key', alg: -257 },
        ],
        authenticatorSelection: { residentKey: 'required', userVerification: 'required' },
        extensions: { prf: { eval: { first } } } as AuthenticationExtensionsClientInputs,
      },
    })) as PublicKeyCredential | null;
  } catch (error) {
    if (cancelled(error)) throw new PasskeyCancelledError();
    throw error;
  }
  if (!made) throw new PasskeyCancelledError();
  const credentialId = toBase64Url(new Uint8Array(made.rawId));
  const enabled = (made.getClientExtensionResults() as { prf?: { enabled?: boolean } }).prf?.enabled;
  if (enabled === false) throw new NoPrfError();
  const secret = prfFirst(made);
  if (secret) return { credentialId, secret: toBase64Url(secret) };
  return askPasskey([credentialId]);
}

/** Asks for one of these passkeys and returns the secret it makes. */
export async function askPasskey(credentialIds: string[]): Promise<PasskeySecret> {
  const first = await salt();
  let used: PublicKeyCredential | null;
  try {
    used = (await navigator.credentials.get({
      publicKey: {
        rpId: location.hostname,
        challenge: random(32),
        allowCredentials: credentialIds.map((id) => ({
          type: 'public-key',
          id: new Uint8Array(fromBase64Url(id)),
        })),
        userVerification: 'required',
        extensions: { prf: { eval: { first } } } as AuthenticationExtensionsClientInputs,
      },
    })) as PublicKeyCredential | null;
  } catch (error) {
    if (cancelled(error)) throw new PasskeyCancelledError();
    throw error;
  }
  if (!used) throw new PasskeyCancelledError();
  const secret = prfFirst(used);
  if (!secret) throw new NoPrfError();
  return { credentialId: toBase64Url(new Uint8Array(used.rawId)), secret: toBase64Url(secret) };
}
