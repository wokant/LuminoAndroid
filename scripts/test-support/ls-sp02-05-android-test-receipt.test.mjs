import assert from 'node:assert/strict';
import test from 'node:test';
import { parseSanitizedReceiptPublication } from './ls-sp02-05-android-test-receipt.mjs';

test('parses accepted and rejected bridge receipt outcomes without raw response data', () => {
  assert.deepEqual(parseSanitizedReceiptPublication(
    'INSTRUMENTATION_STATUS: ls_sp02_05_receipt={"outcome":"accepted","status":200,"exceptionClass":null,"rejectionCode":null}',
  ), { outcome: 'accepted', status: 200, exceptionClass: null, rejectionCode: null });
  assert.deepEqual(parseSanitizedReceiptPublication(
    'INSTRUMENTATION_STATUS: ls_sp02_05_receipt={"outcome":"rejected","status":400,"exceptionClass":null,"rejectionCode":"transport_shape/count"}',
  ), { outcome: 'rejected', status: 400, exceptionClass: null, rejectionCode: 'transport_shape/count' });
});

test('parses transport failure and rejects unknown classes or malformed outcomes', () => {
  assert.deepEqual(parseSanitizedReceiptPublication(
    'INSTRUMENTATION_STATUS: ls_sp02_05_receipt={"outcome":"transport_failure","status":null,"exceptionClass":"SocketTimeoutException","rejectionCode":null}',
  ), { outcome: 'transport_failure', status: null, exceptionClass: 'SocketTimeoutException', rejectionCode: null });
  assert.equal(parseSanitizedReceiptPublication(
    'INSTRUMENTATION_STATUS: ls_sp02_05_receipt={"outcome":"transport_failure","status":null,"exceptionClass":"SecretException","rejectionCode":null}',
  ), null);
  assert.equal(parseSanitizedReceiptPublication(
    'INSTRUMENTATION_STATUS: ls_sp02_05_receipt={"outcome":"accepted","status":400,"exceptionClass":null,"rejectionCode":null}',
  ), null);
  assert.equal(parseSanitizedReceiptPublication('raw response body'), null);
});
