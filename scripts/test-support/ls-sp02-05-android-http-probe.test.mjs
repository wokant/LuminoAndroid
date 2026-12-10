import assert from 'node:assert/strict';
import test from 'node:test';
import {
  bridgeAuthProbeArtifactName,
  classifyEmulatorHttpProbe,
  classifyTcpProbe,
  executeHttpProbe,
  parseHttpStatusLine,
  sanitizeBridgeProbeReceipt,
} from './ls-sp02-05-android-http-probe.mjs';

const runId = '79eef6d8d67a5488ea8949732f7c7138';

test('accepts both host-only probe identifiers with their expected request contracts', async () => {
  const auth = await executeHttpProbe({
    runId, probeId: 'backend_host_auth', url: 'http://local.invalid/api/v1/auth/me', expectedStatus: 401,
    headers: { 'X-Correlation-ID': 'f3b74ed4-cfa4-4d55-8e6a-eaa08cc9b4bf' },
    fetchImpl: async () => ({ status: 401, body: { cancel: async () => {} } }),
  });
  const loginValidation = await executeHttpProbe({
    runId, probeId: 'backend_host_login_route', url: 'http://local.invalid/api/v1/auth/mobile/login',
    expectedStatus: 400, method: 'POST', body: '{}',
    headers: {
      'Content-Type': 'application/json',
      'X-Correlation-ID': 'acaece39-b2d8-41b0-a121-5eaf1c34c04a',
    },
    fetchImpl: async () => ({ status: 400, body: { cancel: async () => {} } }),
  });

  assert.deepEqual(
    [auth.probeId, auth.expectedStatus, auth.actualStatus, auth.passed],
    ['backend_host_auth', 401, 401, true],
  );
  assert.deepEqual(
    [loginValidation.probeId, loginValidation.expectedStatus, loginValidation.actualStatus, loginValidation.passed],
    ['backend_host_login_route', 400, 400, true],
  );
});

test('classifies host HTTP expected and unexpected status with latency and run identity', async () => {
  const expected = await executeHttpProbe({
    runId, probeId: 'backend_host_auth', url: 'http://local.invalid/auth/me', expectedStatus: 401,
    fetchImpl: async () => ({ status: 401, body: { cancel: async () => {} } }),
  });
  const unexpected = await executeHttpProbe({
    runId, probeId: 'bridge_host_health', url: 'http://local.invalid/health', expectedStatus: 204,
    fetchImpl: async () => ({ status: 503, body: { cancel: async () => {} } }),
  });

  assert.equal(expected.actualStatus, 401);
  assert.equal(expected.category, 'expected_status');
  assert.equal(expected.passed, true);
  assert.equal(expected.runId, runId);
  assert.equal(Number.isInteger(expected.latencyMs), true);
  assert.equal(unexpected.actualStatus, 503);
  assert.equal(unexpected.category, 'unexpected_status');
  assert.equal(unexpected.passed, false);
});

test('controlled empty login-route probe sends only {} and persists the status, not its body', async () => {
  let observedRequest;
  const result = await executeHttpProbe({
    runId, probeId: 'backend_host_login_route', url: 'http://local.invalid/api/v1/auth/mobile/login',
    expectedStatus: 400, method: 'POST', body: '{}',
    fetchImpl: async (url, options) => {
      observedRequest = { url, method: options.method, body: options.body };
      return { status: 400, body: { cancel: async () => {} } };
    },
  });
  assert.equal(observedRequest.method, 'POST');
  assert.equal(observedRequest.body, '{}');
  assert.equal(result.actualStatus, 400);
  assert.equal(result.passed, true);
  assert.equal(Object.hasOwn(result, 'body'), false);
  assert.equal(JSON.stringify(result).includes('{}'), false);
});

test('rejects credentials or other bodies in the controlled login-route probe', async () => {
  await assert.rejects(() => executeHttpProbe({
    runId, probeId: 'backend_host_login_route', url: 'http://local.invalid/api/v1/auth/mobile/login',
    expectedStatus: 400, method: 'POST', body: '{"email":"fixture"}',
    fetchImpl: async () => ({ status: 400, body: { cancel: async () => {} } }),
  }), TypeError);
});

test('classifies host transport errors without persisting message or endpoint', async () => {
  const result = await executeHttpProbe({
    runId, probeId: 'backend_host_auth', url: 'http://local.invalid/auth/me', expectedStatus: 401,
    fetchImpl: async () => {
      const error = new TypeError('secret bearer and response content must not persist');
      error.cause = { code: 'ECONNREFUSED' };
      throw error;
    },
  });

  assert.equal(result.actualStatus, null);
  assert.equal(result.category, 'connection_refused');
  assert.equal(JSON.stringify(result).includes('secret'), false);
  assert.equal(JSON.stringify(result).includes('local.invalid'), false);
});

test('parses and classifies an emulator HTTP response using status only', () => {
  const output = 'HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n';
  const result = classifyEmulatorHttpProbe({
    runId, probeId: 'emulator_bridge_http_health', expectedStatus: 204,
    output, commandExitCode: 0, latencyMs: 17,
  });

  assert.equal(parseHttpStatusLine(output), 204);
  assert.deepEqual(result, {
    runId, probeId: 'emulator_bridge_http_health', phase: 'emulator_bridge_http_health',
    expectedStatus: 204, actualStatus: 204, latencyMs: 17,
    category: 'expected_status', passed: true,
  });
});

test('classifies missing emulator response and TCP reachability without raw output', () => {
  const missing = classifyEmulatorHttpProbe({
    runId, probeId: 'emulator_backend_auth', expectedStatus: 401,
    output: 'sensitive diagnostic text', commandExitCode: 1, latencyMs: 100,
  });
  const tcp = classifyTcpProbe({
    runId, probeId: 'emulator_bridge_tcp', commandExitCode: 0, latencyMs: 4,
  });

  assert.equal(missing.category, 'probe_command_failed');
  assert.equal(missing.actualStatus, null);
  assert.equal(JSON.stringify(missing).includes('sensitive'), false);
  assert.equal(tcp.actualStatus, 'reachable');
  assert.equal(tcp.passed, true);
});

test('rejects unknown probe identifiers', async () => {
  await assert.rejects(() => executeHttpProbe({
    runId, probeId: 'arbitrary', url: 'http://local.invalid', expectedStatus: 200,
  }), TypeError);
});

test('accepts only the sanitized bridge auth receipt shape', () => {
  const receipt = {
    runId,
    probeId: 'backend_auth_through_bridge',
    correlationId: 'f3b74ed4-cfa4-4d55-8e6a-eaa08cc9b4bf',
    phase: 'backend_auth_probe',
    expectedStatus: 401,
    actualStatus: 401,
    latencyMs: 42,
    category: 'expected_status',
  };
  assert.deepEqual(sanitizeBridgeProbeReceipt([receipt], runId), [receipt]);
  assert.throws(() => sanitizeBridgeProbeReceipt([{ ...receipt, message: 'secret' }], runId), TypeError);
  assert.throws(() => sanitizeBridgeProbeReceipt([{ ...receipt, actualStatus: null, category: 'expected_status' }], runId), TypeError);
});

test('uses a unique safe receipt filename for multiple bridge probes in one run', () => {
  const first = bridgeAuthProbeArtifactName('f3b74ed4-cfa4-4d55-8e6a-eaa08cc9b4bf');
  const second = bridgeAuthProbeArtifactName('acaece39-b2d8-41b0-a121-5eaf1c34c04a');
  assert.notEqual(first, second);
  assert.equal(first, 'bridge-backend-auth-probe-f3b74ed4-cfa4-4d55-8e6a-eaa08cc9b4bf.json');
  assert.equal(second, 'bridge-backend-auth-probe-acaece39-b2d8-41b0-a121-5eaf1c34c04a.json');
  assert.throws(() => bridgeAuthProbeArtifactName('../secret'), TypeError);
});
