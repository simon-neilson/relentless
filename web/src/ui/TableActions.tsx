import { useState } from 'react';
import { Copy, Download } from 'lucide-react';
import { isoDate } from '../lib/dates';
import { Button } from './Button';

interface Props {
  /** The table as text: tab-separated for the clipboard, comma-separated for a file. */
  text: (separator: '\t' | ',') => string;
  /** The file's name before the date, such as "relentless-trends". */
  fileName: string;
}

/** Copy a table to the clipboard, or save it as CSV (FR-WEB-10). */
export function TableActions({ text, fileName }: Props) {
  const [copied, setCopied] = useState(false);

  async function copy() {
    try {
      await navigator.clipboard.writeText(text('\t'));
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(false);
    }
  }

  function download() {
    // Saved only when asked, straight to a file: nothing is kept in the browser (FR-WEB-11).
    const blob = new Blob([text(',')], { type: 'text/csv' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `${fileName}-${isoDate(new Date())}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return (
    <>
      <Button icon={<Copy aria-hidden />} onClick={() => void copy()}>
        {copied ? 'Copied' : 'Copy'}
      </Button>
      <Button icon={<Download aria-hidden />} onClick={download}>
        Download CSV
      </Button>
    </>
  );
}
