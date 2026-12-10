import { androidTestPhases } from './ls-sp02-05-android-test-phase-contract.mjs';

const rejectionCodes = Object.freeze([
  'body_limit', 'run_id_mismatch', 'events_shape/count', 'phases_shape/count',
  'probe_shape', 'transport_shape/count', 'correlation_or_sequence', 'other',
]);
const correlationPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const paths = [
  '/auth/mobile/login', '/auth/me', '/student-portal/subjects', '/student-portal/schedule',
  '/bridge/active-session', '/bridge/health', '/bridge/backend-auth-probe',
];
const stages = [
  'dns_start', 'dns_end', 'connect_start', 'connect_end', 'connect_failed', 'tls_start', 'tls_end',
  'connection_acquired', 'request_headers_start', 'request_headers_end',
  'response_headers_start', 'response_headers_end', 'call_failed',
];
const exceptionCategories = [
  ['SocketTimeoutException', 'timeout'], ['UnknownHostException', 'dns_resolution'],
  ['ConnectException', 'connect_failure'], ['SSLException', 'tls_failure'],
  ['EOFException', 'connection_closed'], ['SocketException', 'socket_failure'], ['IOException', 'io_other'],
];
const failurePhases = ['before_login', 'backend_auth_probe'];
const categories = exceptionCategories.map(([, category]) => category);
const methods = ['GET', 'POST'];
const phaseCodes = new Map(androidTestPhases.map((phase, index) => [phase, index]));

export class ReceiptValidationError extends Error {
  constructor(code) {
    super('Receipt validation failed.');
    this.name = 'ReceiptValidationError';
    this.code = rejectionCodes.includes(code) ? code : 'other';
  }
}

const integer = (value, min, max) => Number.isInteger(value) && value >= min && value <= max;
const codeValue = (code, values) => values[code] ?? null;

function normalizeCompactFailure(value, correlations) {
  if (value === null) return null;
  if (!Array.isArray(value) || value.length !== 4) throw new Error();
  const [correlationIndex, phaseCode, exceptionCode, categoryCode] = value;
  if (![correlationIndex, phaseCode, exceptionCode, categoryCode].every(Number.isInteger)) throw new Error();
  const correlationId = correlations[correlationIndex];
  const exceptionClass = codeValue(exceptionCode, exceptionCategories.map(([name]) => name));
  const category = codeValue(categoryCode, categories);
  const phase = codeValue(phaseCode, failurePhases);
  if (!correlationId || !phase || !exceptionClass || !category
    || exceptionCategories[exceptionCode]?.[1] !== category) throw new Error();
  return { correlationId, phase, exceptionClass, category };
}

function validateSequence(events, probes, failure, probeFailure, transportEvents) {
  const allowedCorrelations = new Set([
    ...events.map((event) => event.correlationId), ...probes.map((probe) => probe.correlationId),
    ...(failure ? [failure.correlationId] : []), ...(probeFailure ? [probeFailure.correlationId] : []),
  ]);
  const sequences = new Map();
  const elapsed = new Map();
  return !transportEvents.some((event) => {
    if (!allowedCorrelations.has(event.correlationId)) return true;
    const next = (sequences.get(event.correlationId) ?? 0) + 1;
    const previousElapsed = elapsed.get(event.correlationId) ?? -1;
    sequences.set(event.correlationId, next);
    elapsed.set(event.correlationId, event.elapsedMs);
    return event.sequence !== next || event.elapsedMs < previousElapsed;
  });
}

function normalizeCompactReceipt(payload, expectedRunId) {
  const keys = 'correlations,events,failure,phases,probeFailure,probes,runId,schemaVersion,transportGroups';
  if (!payload || Object.keys(payload).sort().join(',') !== keys || payload.schemaVersion !== 2
    || payload.runId !== expectedRunId) throw new ReceiptValidationError('run_id_mismatch');

  const correlations = payload.correlations;
  if (!Array.isArray(correlations) || correlations.length > 30
    || correlations.some((id) => typeof id !== 'string' || !correlationPattern.test(id))
    || new Set(correlations.map((id) => id.toLowerCase())).size !== correlations.length) {
    throw new ReceiptValidationError('correlation_or_sequence');
  }
  const correlationAt = (index) => integer(index, 0, correlations.length - 1) ? correlations[index].toLowerCase() : null;

  let events;
  try {
    if (!Array.isArray(payload.events) || payload.events.length > 20) throw new Error();
    events = payload.events.map((event) => {
      if (!Array.isArray(event) || event.length !== 4) throw new Error();
      const [correlationIndex, methodCode, pathCode, status] = event;
      const correlationId = correlationAt(correlationIndex);
      if (!correlationId || !methods[methodCode] || !paths[pathCode] || !integer(status, 100, 599)) throw new Error();
      return { correlationId, method: methods[methodCode], path: paths[pathCode], status };
    });
  } catch { throw new ReceiptValidationError('events_shape/count'); }

  let phases;
  try {
    if (!Array.isArray(payload.phases) || payload.phases.length > androidTestPhases.length
      || payload.phases.some((code) => !integer(code, 0, androidTestPhases.length - 1))
      || new Set(payload.phases).size !== payload.phases.length) throw new Error();
    phases = payload.phases.map((code) => androidTestPhases[code]);
  } catch { throw new ReceiptValidationError('phases_shape/count'); }

  let failure;
  let probeFailure;
  let probes;
  try {
    failure = normalizeCompactFailure(payload.failure, correlations);
    probeFailure = normalizeCompactFailure(payload.probeFailure, correlations);
    if (!Array.isArray(payload.probes) || payload.probes.length > 1) throw new Error();
    probes = payload.probes.map((probe) => {
      if (!Array.isArray(probe) || probe.length !== 5) throw new Error();
      const [correlationIndex, expectedStatus, actualStatus, latencyMs, categoryCode] = probe;
      if (![correlationIndex, expectedStatus, actualStatus, latencyMs, categoryCode].every(Number.isInteger)) throw new Error();
      const correlationId = correlationAt(correlationIndex);
      const category = codeValue(categoryCode, ['expected_status', 'unexpected_status', ...categories]);
      if (!correlationId || expectedStatus !== 401 || !(actualStatus === -1 || integer(actualStatus, 100, 599))
        || !integer(latencyMs, 0, Number.MAX_SAFE_INTEGER) || !category
        || (actualStatus === 401) !== (category === 'expected_status')
        || (actualStatus !== -1 && actualStatus !== 401 && category !== 'unexpected_status')) throw new Error();
      return {
        runId: expectedRunId, probeId: 'backend_auth_through_bridge', correlationId,
        phase: 'backend_auth_probe', expectedStatus, actualStatus: actualStatus === -1 ? null : actualStatus,
        latencyMs, category,
      };
    });
  } catch { throw new ReceiptValidationError('probe_shape'); }

  let transportEvents;
  try {
    if (!Array.isArray(payload.transportGroups) || payload.transportGroups.length > 30) throw new Error();
    const seenGroups = new Set();
    transportEvents = [];
    for (const group of payload.transportGroups) {
      if (!Array.isArray(group) || group.length !== 2 || !Array.isArray(group[1]) || group[1].length > 50) throw new Error();
      const correlationId = correlationAt(group[0]);
      if (!correlationId || seenGroups.has(correlationId)) throw new Error();
      seenGroups.add(correlationId);
      for (const event of group[1]) {
        if (!Array.isArray(event) || event.length !== 5) throw new Error();
        const [sequence, elapsedMs, stageCode, exceptionCode, categoryCode] = event;
        if (![sequence, elapsedMs, stageCode, exceptionCode, categoryCode].every(Number.isInteger)) throw new Error();
        const stage = codeValue(stageCode, stages);
        const exceptionClass = exceptionCode === -1 ? null : codeValue(exceptionCode, exceptionCategories.map(([name]) => name));
        const category = categoryCode === -1 ? null : codeValue(categoryCode, categories);
        if (!integer(sequence, 1, Number.MAX_SAFE_INTEGER) || !integer(elapsedMs, 0, Number.MAX_SAFE_INTEGER)
          || !stage || (stage === 'call_failed' || stage === 'connect_failed'
            ? !exceptionClass || !category || exceptionCategories[exceptionCode]?.[1] !== category
            : exceptionCode !== -1 || categoryCode !== -1)) throw new Error();
        transportEvents.push({ correlationId, sequence, elapsedMs, stage, exceptionClass, category });
      }
    }
  } catch { throw new ReceiptValidationError('transport_shape/count'); }
  if (!validateSequence(events, probes, failure, probeFailure, transportEvents)) {
    throw new ReceiptValidationError('correlation_or_sequence');
  }
  return { events, phases, failure, probeFailure, probes, transportEvents };
}

export function validateAndroidTestReceipt(raw, expectedRunId) {
  if (raw.length > 8192) throw new ReceiptValidationError('body_limit');
  let payload;
  try { payload = JSON.parse(raw); } catch { throw new ReceiptValidationError('other'); }
  return normalizeCompactReceipt(payload, expectedRunId);
}

export function handleAndroidTestReceipt(raw, expectedRunId) {
  try {
    return { status: 200, rejectionCode: null, receipt: validateAndroidTestReceipt(raw, expectedRunId) };
  } catch (error) {
    const rejectionCode = error instanceof ReceiptValidationError ? error.code : 'other';
    return { status: 400, rejectionCode, receipt: null };
  }
}
