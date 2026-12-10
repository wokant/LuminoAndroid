const PROBE_IDS = new Set([
  'backend_host_auth', 'bridge_host_health', 'emulator_bridge_tcp',
  'emulator_bridge_http_health', 'emulator_backend_tcp', 'emulator_backend_auth', 'bridge_backend_auth',
  'backend_host_login_route',
]);
const RUN_ID_PATTERN = /^[a-f0-9]{32}$/;
const CORRELATION_ID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

export function bridgeAuthProbeArtifactName(correlationId) {
  if (typeof correlationId !== 'string' || !CORRELATION_ID_PATTERN.test(correlationId)) {
    throw new TypeError('Invalid probe correlation id.');
  }
  return `bridge-backend-auth-probe-${correlationId.toLowerCase()}.json`;
}

function transportCategory(error) {
  const name = error?.name;
  const code = error?.cause?.code;

  if (name === 'AbortError' || name === 'TimeoutError'
    || code === 'ETIMEDOUT' || code === 'UND_ERR_CONNECT_TIMEOUT') return 'timeout';
  if (code === 'ECONNREFUSED') return 'connection_refused';
  if (code === 'ENOTFOUND' || code === 'EAI_AGAIN') return 'dns_failure';
  if (['ECONNRESET', 'EHOSTUNREACH', 'ENETUNREACH'].includes(code)) return 'connectivity_failure';
  return 'transport_other';
}

function result({ runId, probeId, expectedStatus, actualStatus, latencyMs, category }) {
  if (!RUN_ID_PATTERN.test(runId) || !PROBE_IDS.has(probeId)) throw new TypeError('Invalid probe metadata.');
  return {
    runId,
    probeId,
    phase: probeId,
    expectedStatus,
    actualStatus,
    latencyMs: Number.isFinite(latencyMs) && latencyMs >= 0 ? Math.round(latencyMs) : 0,
    category,
    passed: category === 'expected_status' || category === 'reachable',
  };
}

export async function executeHttpProbe({
  runId, probeId, url, expectedStatus, headers = {}, fetchImpl = fetch, method = 'GET', body,
}) {
  if (!['backend_host_auth', 'bridge_host_health', 'bridge_backend_auth'].includes(probeId)
    && probeId !== 'backend_host_login_route') {
    throw new TypeError('Invalid HTTP probe definition.');
  }
  if (!Number.isInteger(expectedStatus)
    || (probeId === 'backend_host_login_route' && (method !== 'POST' || expectedStatus !== 400 || body !== '{}'))
    || (probeId !== 'backend_host_login_route' && (method !== 'GET' || body !== undefined))) {
    throw new TypeError('Invalid HTTP probe definition.');
  }
  const startedAt = performance.now();
  try {
    const response = await fetchImpl(url, {
      method, headers, signal: AbortSignal.timeout(5000), ...(body === undefined ? {} : { body }),
    });
    await response.body?.cancel();
    const actualStatus = Number.isInteger(response.status) && response.status >= 100 && response.status <= 599
      ? response.status
      : null;
    return result({
      runId, probeId, expectedStatus, actualStatus,
      latencyMs: performance.now() - startedAt,
      category: actualStatus === expectedStatus ? 'expected_status' : 'unexpected_status',
    });
  } catch (error) {
    return result({
      runId, probeId, expectedStatus, actualStatus: null,
      latencyMs: performance.now() - startedAt,
      category: transportCategory(error),
    });
  }
}

export function parseHttpStatusLine(output) {
  const match = /^HTTP\/1\.[01]\s+([1-5]\d\d)\b/m.exec(output);
  return match ? Number(match[1]) : null;
}

export function classifyEmulatorHttpProbe({ runId, probeId, expectedStatus, output, commandExitCode, latencyMs }) {
  if (!['emulator_bridge_http_health', 'emulator_backend_auth'].includes(probeId)
    || !Number.isInteger(expectedStatus)) throw new TypeError('Invalid emulator HTTP probe definition.');
  const actualStatus = parseHttpStatusLine(output);
  const category = actualStatus === expectedStatus
    ? 'expected_status'
    : actualStatus !== null
      ? 'unexpected_status'
      : commandExitCode === 0 ? 'response_missing' : 'probe_command_failed';
  return result({ runId, probeId, expectedStatus, actualStatus, latencyMs, category });
}

export function classifyTcpProbe({ runId, probeId, commandExitCode, latencyMs }) {
  if (!['emulator_bridge_tcp', 'emulator_backend_tcp'].includes(probeId)) {
    throw new TypeError('Invalid TCP probe definition.');
  }
  const reachable = commandExitCode === 0;
  return result({
    runId, probeId, expectedStatus: 'reachable', actualStatus: reachable ? 'reachable' : 'unreachable',
    latencyMs, category: reachable ? 'reachable' : 'tcp_unreachable',
  });
}

export function sanitizeBridgeProbeReceipt(value, runId) {
  const allowedCategories = new Set([
    'expected_status', 'unexpected_status', 'timeout', 'dns_resolution', 'connect_failure',
    'tls_failure', 'connection_closed', 'socket_failure', 'io_other',
  ]);
  if (!RUN_ID_PATTERN.test(runId) || !Array.isArray(value) || value.length > 1) {
    throw new TypeError('Invalid bridge probe receipt.');
  }
  return value.map((probe) => {
    if (!probe || Object.keys(probe).sort().join(',') !== 'actualStatus,category,correlationId,expectedStatus,latencyMs,phase,probeId,runId'
      || probe.runId !== runId || probe.probeId !== 'backend_auth_through_bridge'
      || !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(probe.correlationId)
      || probe.phase !== 'backend_auth_probe' || probe.expectedStatus !== 401
      || !(probe.actualStatus === null || (Number.isInteger(probe.actualStatus) && probe.actualStatus >= 100 && probe.actualStatus <= 599))
      || !Number.isSafeInteger(probe.latencyMs) || probe.latencyMs < 0 || !allowedCategories.has(probe.category)
      || (probe.actualStatus === 401) !== (probe.category === 'expected_status')
      || (probe.actualStatus !== null && probe.actualStatus !== 401 && probe.category !== 'unexpected_status')) {
      throw new TypeError('Invalid bridge probe receipt metadata.');
    }
    return { ...probe, correlationId: probe.correlationId.toLowerCase() };
  });
}
