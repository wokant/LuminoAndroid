import test from 'node:test';
import assert from 'node:assert/strict';
import { hostModeEntryPhase, selectRunMode } from './ls-sp02-05-android-run-mode.mjs';

test('host-only diagnostic skips bridge, ADB and instrumentation', () => {
  assert.deepEqual(selectRunMode(['node', 'runner.mjs', '--host-login-diagnostic-only']), {
    hostLoginDiagnosticOnly: true,
    hostLoginComparison: false,
    diagnosticCaptureOnly: false,
    productionOsConnectivityOnly: false,
    hostOsConnectivityOnly: false,
    hostLoginBeforeInstrumentation: true,
    runHostBridgeAuthPreflight: false,
    useAndroidDevice: false,
    useContextBridge: false,
    allowInstrumentation: false,
  });
});

test('normal focused run retains bridge and Android requirements', () => {
  assert.deepEqual(selectRunMode(['node', 'runner.mjs']), {
    hostLoginDiagnosticOnly: false,
    hostLoginComparison: false,
    diagnosticCaptureOnly: false,
    productionOsConnectivityOnly: false,
    hostOsConnectivityOnly: false,
    hostLoginBeforeInstrumentation: false,
    runHostBridgeAuthPreflight: false,
    useAndroidDevice: true,
    useContextBridge: true,
    allowInstrumentation: true,
  });
});

test('preflight-only remains a bridge and Android preflight without instrumentation', () => {
  assert.deepEqual(selectRunMode(['node', 'runner.mjs', '--preflight-only']), {
    hostLoginDiagnosticOnly: false,
    hostLoginComparison: false,
    diagnosticCaptureOnly: false,
    productionOsConnectivityOnly: false,
    hostOsConnectivityOnly: false,
    hostLoginBeforeInstrumentation: false,
    runHostBridgeAuthPreflight: true,
    useAndroidDevice: true,
    useContextBridge: true,
    allowInstrumentation: false,
  });
});

test('host-login comparison validates Backend through bridge and runs host then Android', () => {
  assert.deepEqual(selectRunMode(['node', 'runner.mjs', '--host-login-compare']), {
    hostLoginDiagnosticOnly: false,
    hostLoginComparison: true,
    diagnosticCaptureOnly: false,
    productionOsConnectivityOnly: false,
    hostOsConnectivityOnly: false,
    hostLoginBeforeInstrumentation: true,
    runHostBridgeAuthPreflight: true,
    useAndroidDevice: true,
    useContextBridge: true,
    allowInstrumentation: true,
  });
});

test('rejects mutually exclusive host-only and comparison modes', () => {
  assert.throws(() => selectRunMode(['node', 'runner.mjs', '--host-login-diagnostic-only', '--host-login-compare']), TypeError);
  assert.throws(() => selectRunMode(['node', 'runner.mjs', '--host-login-diagnostic-only', '--production-os-connectivity']), TypeError);
});

test('isolates diagnostic capture to instrumentation without host-login comparison', () => {
  const mode = selectRunMode(['node', 'runner.mjs', '--diagnostic-capture-only']);
  assert.equal(mode.diagnosticCaptureOnly, true);
  assert.equal(mode.hostLoginBeforeInstrumentation, false);
  assert.equal(mode.allowInstrumentation, true);
  assert.throws(() => selectRunMode(['--diagnostic-capture-only', '--host-login-compare']), TypeError);
});

test('production OS connectivity mode runs only the selected emulator instrumentation path', () => {
  const mode = selectRunMode(['node', 'runner.mjs', '--production-os-connectivity']);
  assert.equal(mode.productionOsConnectivityOnly, true);
  assert.equal(mode.hostOsConnectivityOnly, false);
  assert.equal(mode.useAndroidDevice, true);
  assert.equal(mode.useContextBridge, true);
  assert.equal(mode.allowInstrumentation, true);
  assert.equal(mode.hostLoginBeforeInstrumentation, false);
});

test('host OS callback uses device and bridge without instrumentation', () => {
  const mode = selectRunMode(['node', 'runner.mjs', '--host-os-connectivity']);
  assert.equal(mode.hostOsConnectivityOnly, true);
  assert.equal(mode.useAndroidDevice, true);
  assert.equal(mode.useContextBridge, true);
  assert.equal(mode.allowInstrumentation, false);
  assert.equal(hostModeEntryPhase(mode), 'HOST_OS_CONNECTIVITY_CALLBACK');
  assert.throws(() => selectRunMode(['--host-os-connectivity', '--production-os-connectivity']), TypeError);
});
