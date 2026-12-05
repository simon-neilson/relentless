import { describe, expect, it } from 'vitest';
import { approvalKeys, approvalKeysFrom, fromBase64Url, toBase64Url } from './approval';

// Made by the server's ApprovalSeal for a made-up copy, as the phone's test uses.
const PRIVATE = '5OROHDsCgpFGJngDv7cb71ptvBsMihkoHDrQxIsP2E0';
const PUBLIC = '3E5WplsAuDd-Yf8cIRyERxNFgsK3JU1HajcWLN8GPl0';
const SEALED =
  'OYKQUIYgXAjSo-PVXyeWnYZK3kzKTmwtsxIVxOeMixg6vUQNYXNh1DpuxUCFcAIvPErK-RO1R-KZvuf5dGzIqU4efuSOlNTlQuJHjAWeDkgzfp9y7GqpiQI4sAqhquygtA1eiDbE-kXmND3bGWQExrfmoQyZxHTd';
const COPY = '00000000-0000-4000-8000-000000000001.c2VjcmV0LWZvci1hLXRlc3Q';

describe('being approved from another device', () => {
  it('opens a copy the server sealed to this page', async () => {
    const keys = await approvalKeysFrom(PRIVATE, PUBLIC);
    await expect(keys.open(SEALED)).resolves.toBe(COPY);
  });

  it('another key pair can’t open it', async () => {
    const other = await approvalKeys();
    expect(fromBase64Url(other.publicKey)).toHaveLength(32);
    await expect(other.open(SEALED)).rejects.toThrow();
  });

  it('writes base64url without padding', () => {
    expect(toBase64Url(new Uint8Array([251, 255]))).toBe('-_8');
    expect(fromBase64Url('-_8')).toEqual(new Uint8Array([251, 255]));
  });
});
