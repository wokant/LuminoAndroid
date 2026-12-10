import assert from 'node:assert/strict';
import test from 'node:test';
import { sanitizeBackendStartResult } from './ls-sp02-05-backend-start-result.mjs';

const runId = 'e2bd76f79b3b48a82aee192bcc444776';

test('persists only allowlisted Backend child exit code and signal', () => {
  assert.deepEqual(sanitizeBackendStartResult({ runId, exitCode: 1, signal: null }), {
    runId,
    phase: 'BACKEND_START',
    childExitCode: 1,
    childSignal: null,
    category: 'child_exited_before_ready',
    rawOutputPersisted: false,
  });
  assert.equal(sanitizeBackendStartResult({ runId, exitCode: null, signal: 'SIGTERM' }).childSignal, 'SIGTERM');
});

test('rejects untrusted startup diagnostics', () => {
  assert.throws(() => sanitizeBackendStartResult({ runId, exitCode: 1, signal: 'SIGUSR1' }), TypeError);
  assert.throws(() => sanitizeBackendStartResult({ runId, exitCode: -1, signal: null }), TypeError);
  assert.throws(() => sanitizeBackendStartResult({ runId: 'bad', exitCode: 1, signal: null }), TypeError);
});
