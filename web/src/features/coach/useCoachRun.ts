import { useCallback, useEffect, useRef, useState } from 'react';
import type { CoachOutput } from '../../api/types';
import { CoachProblem, type CoachEvent } from './stream';

/** A coaching run as a screen shows it: the text so far, then the output, or why it stopped. */
export interface CoachRun {
  text: string;
  phase?: string;
  output?: CoachOutput;
  failure?: { code: string; message: string };
  problem?: CoachProblem;
  running: boolean;
}

const IDLE: CoachRun = { text: '', running: false };

/** Folds one event into the run. */
export function step(run: CoachRun, event: CoachEvent): CoachRun {
  switch (event.type) {
    case 'phase':
      return { ...run, phase: event.phase };
    case 'text':
      return { ...run, text: run.text + event.delta };
    case 'reset':
      return { ...run, text: '' };
    case 'done':
      return { ...run, output: event.output, text: event.output.bodyMd ?? run.text, running: false };
    case 'error':
      return { ...run, failure: { code: event.code, message: event.message }, running: false };
  }
}

/** Runs a stream and follows it; a new run or leaving the screen stops the one before. */
export function useCoachRun(onDone?: (output: CoachOutput) => void) {
  const [run, setRun] = useState<CoachRun>(IDLE);
  const controller = useRef<AbortController | null>(null);
  const done = useRef(onDone);
  useEffect(() => {
    done.current = onDone;
  }, [onDone]);

  useEffect(() => () => controller.current?.abort(), []);

  const start = useCallback(async (open: (signal: AbortSignal) => AsyncGenerator<CoachEvent>) => {
    controller.current?.abort();
    const mine = new AbortController();
    controller.current = mine;
    let current: CoachRun = { text: '', running: true };
    setRun(current);
    try {
      for await (const event of open(mine.signal)) {
        if (mine.signal.aborted) return;
        current = step(current, event);
        setRun(current);
        if (event.type === 'done') done.current?.(event.output);
      }
      if (current.running && !mine.signal.aborted) {
        setRun({ ...current, running: false, failure: { code: 'FAILED', message: '' } });
      }
    } catch (error) {
      if (mine.signal.aborted) return;
      const problem = error instanceof CoachProblem ? error : new CoachProblem('OFFLINE', 0);
      setRun({ ...current, running: false, problem });
    }
  }, []);

  const reset = useCallback(() => {
    controller.current?.abort();
    setRun(IDLE);
  }, []);

  return { run, start, reset };
}
