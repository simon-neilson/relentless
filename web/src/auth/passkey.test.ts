import { describe, expect, it } from 'vitest';
import { passkeySalt } from './passkey';

describe('a passkey copy', () => {
  it('uses the salt the phone uses, so one passkey opens the key on both', async () => {
    // SHA-256 of "relentless key copy v1", base64url, as the phone's passkeys.dart makes it.
    expect(await passkeySalt()).toBe('c-10uoDDxdCUJoU2oL1aJcW5l9lMGv5tPCH06L_CEiY');
  });
});
