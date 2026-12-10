import assert from 'node:assert/strict';
import test from 'node:test';
import { summarizeScheduleResponse, validateScheduleDiagnostic } from './ls-sp02-05-host-schedule-diagnostic.mjs';

const context = { runId: 'a'.repeat(32), correlationId: '0af7cd4c-f037-434e-9c2d-5c5a69ac4ca3' };

test('summarizes only response shape and approved synthetic time values', () => {
  const summary = summarizeScheduleResponse({
    ...context,
    status: 200,
    body: [{
      id: 'synthetic-id', dayOfWeek: 1, startsAt: '1970-01-01T08:00:00.000Z', endsAt: '1970-01-01T09:00:00.000Z',
      room: 'synthetic room', classroom: { id: 'synthetic-class' }, teachingAssignment: { id: 'synthetic-assignment' },
      unexpectedPersonalField: 'must not persist',
    }],
  });
  assert.deepEqual(summary, {
    ...context,
    status: 200,
    bodyShape: 'array',
    rowCount: 1,
    firstRowFields: ['classroom', 'dayOfWeek', 'endsAt', 'id', 'room', 'startsAt', 'teachingAssignment'],
    unexpectedFields: true,
    firstRowFieldTypes: { classroom: 'object', dayOfWeek: 'number', endsAt: 'string', room: 'string', startsAt: 'string', teachingAssignment: 'object' },
    dayOfWeek: 1,
    startsAt: '1970-01-01T08:00:00.000Z',
    endsAt: '1970-01-01T09:00:00.000Z',
    timeValuesValid: true,
  });
  assert.equal(validateScheduleDiagnostic(summary), false);
  assert.equal(JSON.stringify(summary).includes('synthetic-id'), false);
  assert.equal(JSON.stringify(summary).includes('must not persist'), false);
});

test('accepts the API civil-time form without persisting academic row data', () => {
  const summary = summarizeScheduleResponse({ ...context, status: 200, body: [{
    id: 'not-retained', dayOfWeek: 1, startsAt: '08:00', endsAt: '09:00', room: null,
    classroom: {}, teachingAssignment: {},
  }] });
  assert.equal(summary.startsAt, '08:00');
  assert.equal(summary.endsAt, '09:00');
  assert.equal(summary.unexpectedFields, false);
  assert.equal(validateScheduleDiagnostic(summary), true);
  assert.equal(JSON.stringify(summary).includes('not-retained'), false);
});

test('rejects unsafe response shape and non-canonical time values', () => {
  const invalid = summarizeScheduleResponse({ ...context, status: 200, body: [{
    dayOfWeek: 1, startsAt: '08:00-05:00', endsAt: '09:00-05:00',
  }] });
  assert.equal(invalid.timeValuesValid, false);
  assert.equal(invalid.startsAt, null);
  assert.equal(validateScheduleDiagnostic(invalid), false);
  const wrongShape = summarizeScheduleResponse({ ...context, status: 200, body: { startsAt: '08:00' } });
  assert.equal(wrongShape.bodyShape, 'other');
  assert.equal(validateScheduleDiagnostic(wrongShape), false);
});
