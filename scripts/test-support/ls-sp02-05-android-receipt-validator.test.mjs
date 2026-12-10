import assert from 'node:assert/strict';
import test from 'node:test';
import { handleAndroidTestReceipt } from './ls-sp02-05-android-receipt-validator.mjs';
import { parseSanitizedReceiptPublication } from './ls-sp02-05-android-test-receipt.mjs';

const runId = '0123456789abcdef0123456789abcdef';
const correlation = (index) => `${String(index).padStart(8, '0')}-1111-4111-8111-111111111111`;
const validReceipt = () => ({
  schemaVersion: 2,
  runId,
  correlations: [correlation(1)],
  events: [[0, 0, 0, 200]],
  phases: [0],
  failure: null,
  probeFailure: null,
  probes: [],
  transportGroups: [],
});

test('accepts a valid compact receipt and expands its correlation references', () => {
  const result = handleAndroidTestReceipt(JSON.stringify(validReceipt()), runId);
  assert.equal(result.status, 200);
  assert.equal(result.rejectionCode, null);
  assert.deepEqual(result.receipt.events, [{
    correlationId: correlation(1), method: 'GET', path: '/auth/mobile/login', status: 200,
  }]);
  assert.deepEqual(result.receipt.phases, ['diagnostic_sentinel']);
});

test('categorizes each rejected compact receipt with fixed codes and no payload reflection', () => {
  const valid = validReceipt();
  const oversized = `${JSON.stringify(valid)}${' '.repeat(8193)}`;
  const cases = [
    ['body_limit', oversized],
    ['run_id_mismatch', JSON.stringify({ ...valid, runId: 'fedcba9876543210fedcba9876543210' })],
    ['events_shape/count', JSON.stringify({ ...valid, events: {} })],
    ['phases_shape/count', JSON.stringify({ ...valid, phases: [999] })],
    ['probe_shape', JSON.stringify({ ...valid, probes: [[]] })],
    ['transport_shape/count', JSON.stringify({ ...valid, transportGroups: [[]] })],
    ['correlation_or_sequence', JSON.stringify({
      ...valid,
      transportGroups: [[0, [[2, 4, 0, -1, -1]]]],
    })],
    ['other', '{'],
  ];
  for (const [expectedCode, raw] of cases) {
    const result = handleAndroidTestReceipt(raw, runId);
    assert.deepEqual({ status: result.status, rejectionCode: result.rejectionCode }, {
      status: 400, rejectionCode: expectedCode,
    });
    assert.equal(result.receipt, null);
    assert.equal(Object.hasOwn(result, 'raw'), false);
  }
});

test('accepts representative maximum receipt well below the byte cap and round-trips metadata', () => {
  const correlations = Array.from({ length: 11 }, (_, index) => correlation(index + 1));
  const receipt = {
    schemaVersion: 2,
    runId,
    correlations,
    events: Array.from({ length: 11 }, (_, index) => [index, index % 2, index % 7, 200]),
    phases: Array.from({ length: 32 }, (_, index) => index),
    failure: null,
    probeFailure: null,
    probes: [[0, 401, 401, 12, 0]],
    transportGroups: Array.from({ length: 5 }, (_, group) => [group, Array.from({ length: 8 }, (_, index) => [
      index + 1, (index + 1) * 2, [0, 1, 2, 3, 5, 6, 7, 8][index], -1, -1,
    ])]),
  };
  const serialized = JSON.stringify(receipt);
  assert.ok(serialized.length < 8192);
  const validated = handleAndroidTestReceipt(serialized, runId);
  assert.equal(validated.status, 200, validated.rejectionCode);
  assert.equal(validated.receipt.events.length, 11);
  assert.equal(validated.receipt.phases.length, 32);
  assert.equal(validated.receipt.probes.length, 1);
  assert.equal(validated.receipt.transportEvents.length, 40);
  assert.equal(validated.receipt.probes[0].correlationId, correlations[0]);
  assert.equal(validated.receipt.transportEvents[0].correlationId, correlations[0]);
});

test('captures a fixed categorized rejection through the instrumentation marker', () => {
  const rejected = handleAndroidTestReceipt(JSON.stringify({ ...validReceipt(), phases: [999] }), runId);
  const marker = JSON.stringify({
    outcome: 'rejected', status: rejected.status, exceptionClass: null, rejectionCode: rejected.rejectionCode,
  });
  assert.deepEqual(parseSanitizedReceiptPublication(`INSTRUMENTATION_STATUS: ls_sp02_05_receipt=${marker}`), {
    outcome: 'rejected', status: 400, exceptionClass: null, rejectionCode: 'phases_shape/count',
  });
});
