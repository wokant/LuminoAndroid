import assert from 'node:assert/strict';
import test from 'node:test';
import { sanitizeBackendChildDiagnostic } from './ls-sp02-05-backend-child-diagnostic.mjs';

const roots = {
  backendRoot: '/lumino/backend',
  harnessRoot: '/lumino/android/scripts/test-support',
};

test('sanitizes class, category, relative allowlisted frame and exit code without retaining messages', () => {
  const secret = 'synthetic-password-SHOULD-NOT-PERSIST';
  const output = `TypeError: ${secret}\n    at bootstrap (/lumino/android/scripts/test-support/ls-sp02-05-android-backend-entrypoint.ts:391:15)\n    at outside (/private/tmp/private-file.js:4:2)`;
  const result = sanitizeBackendChildDiagnostic({
    runId: 'a'.repeat(32), exitCode: 1, signal: null,
    stdout: '', stderr: output, stdoutBytes: 0, stderrBytes: Buffer.byteLength(output),
    outputTruncated: false, ...roots,
  });
  assert.deepEqual(result, {
    schemaVersion: 1,
    runId: 'a'.repeat(32),
    phase: 'BACKEND_START',
    childExitCode: 1,
    childSignal: null,
    category: 'bootstrap_exception',
    exceptionClass: 'TypeError',
    frames: [{ source: 'harness', path: 'ls-sp02-05-android-backend-entrypoint.ts', line: 391, column: 15 }],
    typescriptDiagnostics: [],
    stdoutBytes: 0,
    stderrBytes: Buffer.byteLength(output),
    outputTruncated: false,
    rawOutputPersisted: false,
  });
  assert.equal(JSON.stringify(result).includes(secret), false);
  assert.equal(JSON.stringify(result).includes('/private/tmp'), false);
});

test('classifies missing modules without persisting the missing package name', () => {
  const output = "Error: Cannot find module 'private-package-name'";
  const result = sanitizeBackendChildDiagnostic({
    runId: 'b'.repeat(32), exitCode: 1, signal: null,
    stdout: '', stderr: output, stdoutBytes: 0, stderrBytes: output.length,
    outputTruncated: false, ...roots,
  });
  assert.equal(result.category, 'module_resolution');
  assert.equal(result.exceptionClass, 'Error');
  assert.deepEqual(result.typescriptDiagnostics, []);
  assert.equal(JSON.stringify(result).includes('private-package-name'), false);
});

test('records a child exit without exposing arbitrary output', () => {
  const output = 'random-output bearer=synthetic-secret';
  const result = sanitizeBackendChildDiagnostic({
    runId: 'c'.repeat(32), exitCode: 1, signal: null,
    stdout: output, stderr: '', stdoutBytes: output.length, stderrBytes: 0,
    outputTruncated: false, ...roots,
  });
  assert.equal(result.category, 'child_exit_without_exception_record');
  assert.equal(result.exceptionClass, null);
  assert.deepEqual(result.frames, []);
  assert.deepEqual(result.typescriptDiagnostics, []);
  assert.equal(JSON.stringify(result).includes('synthetic-secret'), false);
});

test('extracts only TypeScript codes and Backend-relative source positions', () => {
  const secret = 'synthetic-diagnostic-message-must-not-persist';
  const output = [
    'TSError: ⨯ Unable to compile TypeScript:',
    `/lumino/backend/src/auth/auth.service.ts(42,7): error TS2322: ${secret}`,
    '/private/tmp/untrusted.ts(9,3): error TS9999: outside-root diagnostic',
  ].join('\n');
  const result = sanitizeBackendChildDiagnostic({
    runId: 'd'.repeat(32), exitCode: 1, signal: null,
    stdout: '', stderr: output, stdoutBytes: 0, stderrBytes: Buffer.byteLength(output),
    outputTruncated: false, ...roots,
  });
  assert.deepEqual(result.typescriptDiagnostics, [{
    code: 'TS2322', source: 'backend', path: 'src/auth/auth.service.ts', line: 42, column: 7,
  }]);
  assert.equal(JSON.stringify(result).includes(secret), false);
  assert.equal(JSON.stringify(result).includes('/private/tmp'), false);
  assert.equal(result.category, 'typescript_bootstrap');
  assert.equal(result.exceptionClass, 'TSError');
});

test('caps TypeScript diagnostic metadata and excludes messages and outside-root locations', () => {
  const output = Array.from({ length: 12 }, (_, index) =>
    `/lumino/backend/src/file${index}.ts(${index + 1},1): error TS${String(2300 + index)}: synthetic-secret-${index}`,
  ).join('\n');
  const result = sanitizeBackendChildDiagnostic({
    runId: 'e'.repeat(32), exitCode: 1, signal: null,
    stdout: '', stderr: output, stdoutBytes: 0, stderrBytes: Buffer.byteLength(output),
    outputTruncated: false, ...roots,
  });
  assert.equal(result.typescriptDiagnostics.length, 8);
  assert.equal(JSON.stringify(result).includes('synthetic-secret'), false);
  assert.equal(JSON.stringify(result).includes('/lumino/backend'), false);
});

test('accepts a five-digit TypeScript code and a backend-root-relative diagnostic path', () => {
  const output = 'src/module.ts(5,2): error TS18048: secret';
  const result = sanitizeBackendChildDiagnostic({
    runId: 'f'.repeat(32), exitCode: 1, signal: null,
    stdout: '', stderr: output, stdoutBytes: 0, stderrBytes: Buffer.byteLength(output),
    outputTruncated: false, ...roots,
  });
  assert.deepEqual(result.typescriptDiagnostics, [{
    code: 'TS18048', source: 'backend', path: 'src/module.ts', line: 5, column: 2,
  }]);
  assert.equal(JSON.stringify(result).includes('secret'), false);
});
