const RUN_ID_PATTERN = /^[a-f0-9]{32}$/;
const ALLOWED_SIGNALS = new Set(['SIGABRT', 'SIGINT', 'SIGKILL', 'SIGTERM']);

export function sanitizeBackendStartResult({ runId, exitCode, signal }) {
  if (!RUN_ID_PATTERN.test(runId ?? '')
    || !(exitCode === null || (Number.isInteger(exitCode) && exitCode >= 0 && exitCode <= 255))
    || !(signal === null || ALLOWED_SIGNALS.has(signal))) {
    throw new TypeError('Invalid Backend startup result.');
  }
  return {
    runId,
    phase: 'BACKEND_START',
    childExitCode: exitCode,
    childSignal: signal,
    category: 'child_exited_before_ready',
    rawOutputPersisted: false,
  };
}
