// Gets a body photo ready to leave the browser (SPEC §9.2), as the phone does: turned the right way
// up, shrunk to MAX_EDGE on its long edge and re-encoded as a JPEG with nothing but the pixels. The
// day it was taken is read first, from the photo's EXIF or else its file name.

export const MAX_EDGE = 2400;
const QUALITY = 0.9;

/** The most photos added in one go, as on the phone (FR-PHOTO-11). */
export const BATCH_LIMIT = 20;

export interface CleanPhoto {
  jpeg: Blob;
  /** The day it was taken, 2026-03-14, when the photo says. */
  takenOn: string | null;
}

export async function cleanPhoto(
  file: Blob & { name?: string },
  today: Date = new Date(),
): Promise<CleanPhoto> {
  const head = await file.slice(0, 256 * 1024).arrayBuffer();
  const takenOn = notInFuture(exifDay(head) ?? dayFromFileName(file.name ?? ''), today);
  // Browsers apply the EXIF orientation when decoding.
  const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
  try {
    const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    canvas.getContext('2d')!.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    const jpeg = await new Promise<Blob>((resolve, reject) =>
      canvas.toBlob(
        (blob) => (blob ? resolve(blob) : reject(new Error('Not encoded'))),
        'image/jpeg',
        QUALITY,
      ),
    );
    return { jpeg, takenOn };
  } finally {
    bitmap.close();
  }
}

function notInFuture(day: string | null, today: Date): string | null {
  if (!day) return null;
  const tomorrow = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 1);
  const [y, m, d] = day.split('-').map(Number);
  return new Date(y!, m! - 1, d!) >= tomorrow ? null : day;
}

/** "IMG_20260314_073000.jpg" or "2026-03-14 front.png" as 2026-03-14, or null. */
export function dayFromFileName(name: string): string | null {
  const match = /(?<!\d)((?:19|20)\d\d)[-_.]?(\d\d)[-_.]?(\d\d)/.exec(name);
  if (!match) return null;
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  if (year < 1990 || month < 1 || month > 12 || day < 1 || day > 31) return null;
  const date = new Date(year, month - 1, day);
  if (date.getMonth() !== month - 1) return null;
  return `${match[1]}-${match[2]}-${match[3]}`;
}

/** The day a JPEG says it was taken (EXIF DateTimeOriginal, else DateTime), or null. */
export function exifDay(buffer: ArrayBuffer): string | null {
  const view = new DataView(buffer);
  if (view.byteLength < 4 || view.getUint16(0) !== 0xffd8) return null;
  let offset = 2;
  while (offset + 4 <= view.byteLength) {
    const marker = view.getUint16(offset);
    const size = view.getUint16(offset + 2);
    if (marker === 0xffe1 && offset + 10 <= view.byteLength && view.getUint32(offset + 4) === 0x45786966) {
      return tiffDay(view, offset + 10);
    }
    if ((marker & 0xff00) !== 0xff00 || marker === 0xffda) return null;
    offset += 2 + size;
  }
  return null;
}

function tiffDay(view: DataView, start: number): string | null {
  try {
    const little = view.getUint16(start) === 0x4949;
    const u16 = (at: number) => view.getUint16(at, little);
    const u32 = (at: number) => view.getUint32(at, little);
    const entries = (ifd: number) => {
      const out = new Map<number, number>();
      const count = u16(ifd);
      for (let i = 0; i < count; i++) {
        const entry = ifd + 2 + i * 12;
        out.set(u16(entry), entry);
      }
      return out;
    };
    const text = (entry: number) => {
      const length = u32(entry + 4);
      const at = length > 4 ? start + u32(entry + 8) : entry + 8;
      let s = '';
      for (let i = 0; i < Math.min(length, 32); i++) {
        const c = view.getUint8(at + i);
        if (!c) break;
        s += String.fromCharCode(c);
      }
      return s;
    };
    const ifd0 = entries(start + u32(start + 4));
    const exifPointer = ifd0.get(0x8769);
    const exif = exifPointer === undefined ? undefined : entries(start + u32(exifPointer + 8));
    const original = exif?.get(0x9003);
    const modified = ifd0.get(0x0132);
    const raw = original !== undefined ? text(original) : modified !== undefined ? text(modified) : '';
    const match = /^(\d{4}):(\d{2}):(\d{2})/.exec(raw);
    if (!match || match[1] === '0000') return null;
    return dayFromFileName(`${match[1]}-${match[2]}-${match[3]}`);
  } catch {
    return null;
  }
}

/** Every image file in what was dropped, folders included, in name order. */
export async function filesFromDrop(items: DataTransferItemList): Promise<File[]> {
  const entries = [...items]
    .map((item) => (item.kind === 'file' ? item.webkitGetAsEntry?.() : null))
    .filter((e): e is FileSystemEntry => e != null);
  const files: File[] = [];
  const walk = async (entry: FileSystemEntry): Promise<void> => {
    if (entry.isFile) {
      files.push(
        await new Promise<File>((resolve, reject) => (entry as FileSystemFileEntry).file(resolve, reject)),
      );
    } else if (entry.isDirectory) {
      const reader = (entry as FileSystemDirectoryEntry).createReader();
      // A directory reader hands entries over in batches until it returns none.
      for (;;) {
        const batch = await new Promise<FileSystemEntry[]>((resolve, reject) =>
          reader.readEntries(resolve, reject),
        );
        if (!batch.length) break;
        for (const child of batch) await walk(child);
      }
    }
  };
  for (const entry of entries) await walk(entry);
  return onlyImages(files);
}

export function onlyImages(files: File[]): File[] {
  return files
    .filter(
      (f) =>
        /^image\/(jpeg|png|heic|heif|webp)$/.test(f.type) || /\.(jpe?g|png|heic|heif|webp)$/i.test(f.name),
    )
    .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }));
}
