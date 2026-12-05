/**
 * A picture of what the page shows, for Something's off (SPEC FR-ADM-16).
 *
 * Drawn in the page from the page itself: each element is copied with the styles the browser worked
 * out for it, placed in an SVG, and drawn on a canvas. It needs no browser permission and nothing
 * leaves the page until the person sees the picture and sends it. It's held only in memory, never in
 * browser storage (FR-WEB-11).
 *
 * The copy is taken at once, when {@link captureScreen} is called, so a dialog opened straight after
 * isn't in it; the drawing finishes afterwards. Anything the browser won't draw this way (another
 * site's pictures, video) is left blank. If the picture can't be had at all, the answer is null and
 * the note goes without one.
 */

/** The picture's long edge, in pixels: sharp enough to read, small enough to send. */
const MAX_EDGE = 1600;

const SVG_NS = 'http://www.w3.org/2000/svg';

/** Elements left out of the picture. */
const SKIPPED = new Set([
  'SCRIPT',
  'NOSCRIPT',
  'TEMPLATE',
  'LINK',
  'META',
  'STYLE',
  'IFRAME',
  'VIDEO',
  'AUDIO',
]);

/** Mark an element `data-screenshot="skip"` to leave it out of the picture. */
export const SKIP_ATTRIBUTE = 'data-screenshot';

export function captureScreen(): Promise<Blob | null> {
  let copy: { markup: string; width: number; height: number; background: string };
  try {
    copy = copyPage();
  } catch {
    return Promise.resolve(null);
  }
  return draw(copy).catch(() => null);
}

function copyPage() {
  const width = window.innerWidth;
  const height = window.innerHeight;
  const defaults = new DefaultStyles();
  try {
    const body = copyElement(document.body, defaults, null) as HTMLElement;
    // The page's own scroll; scrolled panels inside it are moved in copyElement.
    if (window.scrollX || window.scrollY) {
      body.style.setProperty('translate', `${-window.scrollX}px ${-window.scrollY}px`);
    }
    // The picture is the window's size; the body runs on below it, as on the page.
    body.style.setProperty('width', `${width}px`);
    body.style.setProperty('min-height', `${height}px`);
    const markup = new XMLSerializer().serializeToString(body);
    const background =
      firstColour(getComputedStyle(document.body).backgroundColor) ??
      firstColour(getComputedStyle(document.documentElement).backgroundColor) ??
      '#000';
    return { markup, width, height, background };
  } finally {
    defaults.dispose();
  }
}

function firstColour(colour: string): string | null {
  return colour && colour !== 'transparent' && colour !== 'rgba(0, 0, 0, 0)' ? colour : null;
}

/** An element's styles as the browser worked them out, by name, read once. */
type Styles = Map<string, string>;

function readStyles(computed: CSSStyleDeclaration): Styles {
  const out: Styles = new Map();
  for (let i = 0; i < computed.length; i++) {
    const name = computed.item(i);
    // Custom properties are already worked into the values that use them.
    if (!name.startsWith('--')) out.set(name, computed.getPropertyValue(name));
  }
  return out;
}

function copyElement(element: Element, defaults: DefaultStyles, parent: Styles | null): Node | null {
  if (SKIPPED.has(element.tagName.toUpperCase()) || element.getAttribute(SKIP_ATTRIBUTE) === 'skip') {
    return null;
  }
  if (element instanceof HTMLDialogElement && !element.open) return null;
  const computed = readStyles(getComputedStyle(element));
  if (element instanceof HTMLCanvasElement) return canvasPicture(element, computed, defaults, parent);

  const copy = element.cloneNode(false) as Element;
  copyStyle(element, computed, copy, defaults, parent);

  if (element instanceof HTMLImageElement && copy instanceof HTMLImageElement) {
    const data = imageData(element);
    if (data) copy.src = data;
    else copy.removeAttribute('src');
    copy.removeAttribute('srcset');
  }
  if (element instanceof HTMLInputElement && copy instanceof HTMLInputElement) {
    if (element.type === 'checkbox' || element.type === 'radio') {
      if (element.checked) copy.setAttribute('checked', '');
      else copy.removeAttribute('checked');
    } else {
      copy.setAttribute('value', element.value);
    }
  }
  if (element instanceof HTMLTextAreaElement) {
    copy.textContent = element.value;
    return copy;
  }
  if (element instanceof HTMLSelectElement && copy instanceof HTMLSelectElement) {
    copy.setAttribute('data-value', element.value);
  }

  const scrolled = element.scrollTop !== 0 || element.scrollLeft !== 0;
  for (const child of Array.from(element.childNodes)) {
    let childCopy: Node | null;
    if (child instanceof Element) childCopy = copyElement(child, defaults, computed);
    else if (child.nodeType === Node.TEXT_NODE) childCopy = child.cloneNode(false);
    else childCopy = null;
    if (!childCopy) continue;
    // A scrolled panel shows its content moved up; translate moves it without changing the layout.
    if (scrolled && childCopy instanceof Element && child instanceof Element) {
      const style = getComputedStyle(child);
      if (
        style.position !== 'fixed' &&
        style.position !== 'sticky' &&
        (style.translate || 'none') === 'none'
      ) {
        (childCopy as HTMLElement | SVGElement).style.setProperty(
          'translate',
          `${-element.scrollLeft}px ${-element.scrollTop}px`,
        );
      }
    }
    copy.appendChild(childCopy);
  }
  if (element instanceof HTMLSelectElement && copy instanceof HTMLSelectElement) {
    for (const option of Array.from(copy.options)) {
      if (option.value === element.value) option.setAttribute('selected', '');
      else option.removeAttribute('selected');
    }
  }
  return copy;
}

/**
 * Writes the styles the browser worked out for the element, so the copy looks the same anywhere. A
 * style is left out only when it's both the element's default and what its parent has, since then
 * the copy gets it either way, whether the style is inherited or not.
 */
function copyStyle(
  from: Element,
  computed: Styles,
  to: Element,
  defaults: DefaultStyles,
  parent: Styles | null,
) {
  const base = defaults.of(from);
  const declarations: string[] = [];
  for (const [name, value] of computed) {
    if (base?.get(name) === value && (!parent || parent.get(name) === value)) continue;
    declarations.push(`${name}:${value}`);
  }
  // Animations and transitions would start again in the copy, or show it half-way.
  declarations.push('animation:none', 'transition:none');
  to.setAttribute('style', declarations.join(';'));
  to.removeAttribute('class');
}

function canvasPicture(
  canvas: HTMLCanvasElement,
  computed: Styles,
  defaults: DefaultStyles,
  parent: Styles | null,
): Node | null {
  const img = document.createElement('img');
  copyStyle(canvas, computed, img, defaults, parent);
  try {
    img.src = canvas.toDataURL('image/png');
  } catch {
    // Another site's picture was drawn on it, so the browser won't hand it over.
  }
  return img;
}

/** A loaded picture from this site, as a data URL; null for anything the browser won't share. */
function imageData(image: HTMLImageElement): string | null {
  if (!image.complete || image.naturalWidth === 0) return null;
  if (image.src.startsWith('data:')) return image.src;
  try {
    const canvas = document.createElement('canvas');
    canvas.width = image.naturalWidth;
    canvas.height = image.naturalHeight;
    canvas.getContext('2d')?.drawImage(image, 0, 0);
    return canvas.toDataURL('image/png');
  } catch {
    return null;
  }
}

/** Each kind of element's default styles, read from a blank frame, so only what differs is written. */
class DefaultStyles {
  private readonly frame: HTMLIFrameElement;
  private readonly cache = new Map<string, Styles>();

  constructor() {
    this.frame = document.createElement('iframe');
    this.frame.setAttribute(SKIP_ATTRIBUTE, 'skip');
    this.frame.setAttribute('aria-hidden', 'true');
    this.frame.tabIndex = -1;
    this.frame.style.cssText = 'position:fixed;width:0;height:0;border:0;visibility:hidden;';
    document.body.appendChild(this.frame);
    // Standards mode, as the app's page is, so the defaults are the ones its elements start from.
    const doc = this.frame.contentDocument;
    doc?.open();
    doc?.write('<!DOCTYPE html><html><head></head><body></body></html>');
    doc?.close();
  }

  of(element: Element): Styles | null {
    const doc = this.frame.contentDocument;
    if (!doc?.body) return null;
    const key = `${element.namespaceURI}|${element.localName}`;
    let style = this.cache.get(key);
    if (!style) {
      const tag = element.tagName.toUpperCase();
      let blank: Element;
      if (tag === 'HTML') blank = doc.documentElement;
      else if (tag === 'BODY') blank = doc.body;
      else {
        blank = doc.createElementNS(element.namespaceURI, element.localName);
        const holder = doc.createElementNS(
          element.namespaceURI === SVG_NS ? SVG_NS : 'http://www.w3.org/1999/xhtml',
          element.namespaceURI === SVG_NS ? 'svg' : 'div',
        );
        doc.body.appendChild(holder);
        holder.appendChild(blank);
      }
      // A snapshot: the live declaration would change with the frame.
      style = readStyles(this.frame.contentWindow!.getComputedStyle(blank));
      this.cache.set(key, style);
    }
    return style;
  }

  dispose() {
    this.frame.remove();
  }
}

async function draw(copy: { markup: string; width: number; height: number; background: string }) {
  const fonts = await embeddedFonts();
  const svg =
    `<svg xmlns="${SVG_NS}" width="${copy.width}" height="${copy.height}">` +
    `<foreignObject x="0" y="0" width="100%" height="100%">` +
    `<div xmlns="http://www.w3.org/1999/xhtml"><style>${fonts}</style>${copy.markup}</div>` +
    `</foreignObject></svg>`;
  const image = new Image();
  image.decoding = 'async';
  image.src = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
  await image.decode();
  const scale = Math.min(window.devicePixelRatio || 1, MAX_EDGE / Math.max(copy.width, copy.height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(copy.width * scale));
  canvas.height = Math.max(1, Math.round(copy.height * scale));
  const context = canvas.getContext('2d');
  if (!context) return null;
  context.fillStyle = copy.background;
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.scale(scale, scale);
  context.drawImage(image, 0, 0);
  return new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.85));
}

/**
 * The page's own fonts, as data, since a picture drawn this way can't load files. Only the Latin
 * ones, which is what the app's words use; anything else falls back to a system font.
 */
async function embeddedFonts(): Promise<string> {
  const rules: CSSFontFaceRule[] = [];
  for (const sheet of Array.from(document.styleSheets)) {
    let list: CSSRuleList;
    try {
      list = sheet.cssRules;
    } catch {
      continue;
    }
    for (const rule of Array.from(list)) {
      if (rule instanceof CSSFontFaceRule) {
        const range = rule.style.getPropertyValue('unicode-range');
        if (!range || /U\+0+-0*FF\b/i.test(range)) rules.push(rule);
      }
    }
  }
  const out = await Promise.all(
    rules.map(async (rule) => {
      const source = rule.style.getPropertyValue('src');
      const match = /url\(["']?([^"')]+)["']?\)/.exec(source);
      if (!match?.[1]) return '';
      try {
        const url = new URL(match[1], rule.parentStyleSheet?.href ?? window.location.href);
        if (url.origin !== window.location.origin) return '';
        const response = await fetch(url);
        if (!response.ok) return '';
        const data = await asDataUrl(await response.blob());
        return rule.cssText.replace(match[0], `url("${data}")`);
      } catch {
        return '';
      }
    }),
  );
  return out.join('\n');
}

function asDataUrl(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error ?? new Error('Unreadable'));
    reader.readAsDataURL(blob);
  });
}
