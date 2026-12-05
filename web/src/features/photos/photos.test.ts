import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import { dayFromFileName, exifDay, onlyImages } from './clean';
import { confidenceLabel, defaultPair, levelLabel, range, share, signed, step, type BodyPhoto } from './data';

/** A JPEG with just an EXIF block holding DateTimeOriginal, little- or big-endian. */
function jpegWithDate(date: string, little: boolean): ArrayBuffer {
  const tiff = new DataView(new ArrayBuffer(80));
  const u16 = (at: number, v: number) => tiff.setUint16(at, v, little);
  const u32 = (at: number, v: number) => tiff.setUint32(at, v, little);
  u16(0, little ? 0x4949 : 0x4d4d);
  u16(2, 42);
  u32(4, 8); // IFD0 at 8
  u16(8, 1); // one entry: the Exif IFD pointer
  u16(10, 0x8769);
  u16(12, 4);
  u32(14, 1);
  u32(18, 26); // Exif IFD at 26
  u16(26, 1); // one entry: DateTimeOriginal, ASCII, 20 bytes at 44
  u16(28, 0x9003);
  u16(30, 2);
  u32(32, 20);
  u32(36, 44);
  for (let i = 0; i < date.length; i++) tiff.setUint8(44 + i, date.charCodeAt(i));
  const app1 = new Uint8Array(10 + 80);
  const head = new DataView(app1.buffer);
  head.setUint16(0, 0xffe1);
  head.setUint16(2, 8 + 80);
  head.setUint32(4, 0x45786966); // "Exif"
  app1.set(new Uint8Array(tiff.buffer), 10);
  const out = new Uint8Array(2 + app1.length + 2);
  out.set([0xff, 0xd8]);
  out.set(app1, 2);
  out.set([0xff, 0xd9], 2 + app1.length);
  return out.buffer;
}

describe('the day a photo was taken', () => {
  it('reads EXIF in either byte order', () => {
    expect(exifDay(jpegWithDate('2026:03:14 07:30:00', true))).toBe('2026-03-14');
    expect(exifDay(jpegWithDate('2025:11:02 18:00:00', false))).toBe('2025-11-02');
  });

  it('says nothing for a file with no EXIF, or no date in it', () => {
    expect(exifDay(new Uint8Array([0x89, 0x50, 0x4e, 0x47]).buffer)).toBeNull();
    expect(exifDay(jpegWithDate('0000:00:00 00:00:00', true))).toBeNull();
  });

  it('falls back to the file name', () => {
    expect(dayFromFileName('IMG_20260314_073000.jpg')).toBe('2026-03-14');
    expect(dayFromFileName('2025-11-02 front.png')).toBe('2025-11-02');
    expect(dayFromFileName('PXL_20260231.jpg')).toBeNull();
    expect(dayFromFileName('front.jpg')).toBeNull();
    expect(dayFromFileName('12026031400.jpg')).toBeNull();
  });

  it('keeps only image files, in name order', () => {
    const file = (name: string, type: string) => new File([], name, { type });
    expect(
      onlyImages([file('b10.jpg', 'image/jpeg'), file('notes.txt', 'text/plain'), file('b9.png', '')]).map(
        (f) => f.name,
      ),
    ).toEqual(['b9.png', 'b10.jpg']);
  });
});

describe('figures', () => {
  it('signs with a true minus', () => {
    expect(signed(0.4)).toBe('+0.4');
    expect(signed(-4.5)).toBe('−4.5');
    expect(signed(0.01)).toBe('0.0');
    expect(signed(undefined)).toBe('0.0');
  });

  it('reads a share of height as a percentage', () => {
    expect(share(0.1764)).toBe('17.6 %');
    expect(share(null)).toBe('–');
  });

  it('reads a body-fat range', () => {
    expect(range(18, 21)).toBe('18–21 %');
    expect(range(18.5, 21)).toBe('18.5–21 %');
  });

  it('words confidence as the phone does', () => {
    expect(confidenceLabel(0.8).text).toBe('Confident, 80 %');
    expect(confidenceLabel(0.5).text).toBe('Fairly sure, 50 %');
    expect(confidenceLabel(0.3)).toEqual({ text: 'Unsure, 30 %', tone: 'warn' });
  });

  it('names levels', () => {
    expect(levelLabel('upperArm')).toBe('Upper arm');
    expect(levelLabel('somethingNew')).toBe('somethingNew');
  });
});

describe('choosing photos', () => {
  const photos = ['a', 'b', 'c'].map((id) => fixture<BodyPhoto>({ id }));

  it('compares the first with the latest at first', () => {
    expect(defaultPair(photos)).toEqual(['a', 'c']);
    expect(defaultPair(photos.slice(0, 1))).toEqual(['a', undefined]);
    expect(defaultPair([])).toEqual([undefined, undefined]);
  });

  it('steps through the strip without running off either end', () => {
    expect(step(photos, 'b', 1)).toBe('c');
    expect(step(photos, 'c', 1)).toBe('c');
    expect(step(photos, 'a', -1)).toBe('a');
  });
});
