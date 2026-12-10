import assert from 'node:assert/strict';
import test from 'node:test';
import {
  parseInstrumentationLaunchDiagnostic,
  parseInstrumentationResult,
  parseSanitizedFailureMarker,
} from './ls-sp02-05-android-instrumentation-result.mjs';

test('accepts Android RESULT_OK only with one passing JUnit test', () => {
  const result = parseInstrumentationResult(
    'INSTRUMENTATION_STATUS: ls_sp02_05_receipt={"outcome":"accepted","status":200,"exceptionClass":null,"rejectionCode":null}\nINSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n',
    0,
  );

  assert.deepEqual(result, {
    instrumentationCode: -1,
    tests: 1,
    failures: 0,
    errors: 0,
    failure: null,
    receiptPublication: { outcome: 'accepted', status: 200, exceptionClass: null, rejectionCode: null },
    receiptShape: null,
    passed: true,
  });
});

test('captures bounded receipt counts and size bucket only', () => {
  const result = parseInstrumentationResult([
    'INSTRUMENTATION_STATUS: ls_sp02_05_receipt_shape={"eventCount":11,"phaseCount":32,"probeCount":1,"transportEventCount":54,"bodySizeBucket":"4_8k","withinBounds":false}',
    'INSTRUMENTATION_CODE: -1', 'OK (1 test)',
  ].join('\n'), 0);
  assert.deepEqual(result.receiptShape, {
    eventCount: 11, phaseCount: 32, probeCount: 1, transportEventCount: 54,
    bodySizeBucket: '4_8k', withinBounds: false,
  });
});

test('rejects JUnit failures, non-OK instrumentation status, and ADB errors', () => {
  const junitFailure = parseInstrumentationResult(
    'INSTRUMENTATION_CODE: -1\nFAILURES!!!\nTests run: 1, Failures: 1, Errors: 0\n',
    0,
  );
  const wrongInstrumentationStatus = parseInstrumentationResult(
    'INSTRUMENTATION_CODE: 0\nOK (1 test)\n',
    0,
  );
  const adbFailure = parseInstrumentationResult(
    'INSTRUMENTATION_CODE: -1\nOK (1 test)\n',
    1,
  );

  assert.equal(junitFailure.passed, false);
  assert.equal(wrongInstrumentationStatus.passed, false);
  assert.equal(adbFailure.passed, false);
});

test('captures only allowlisted JUnit exception class and app frame without retaining the message', () => {
  const output = [
    'INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: secret-canary-context',
    '    at com.wokant.luminostudy.offline.OfflineColdStartHiltTest.seedEncryptedSnapshotsForProcessRestart(OfflineColdStartHiltTest.kt:112)',
    'INSTRUMENTATION_STATUS: stack=    at org.junit.runners.model.FrameworkMethod.invokeExplosively(FrameworkMethod.java:56)',
    'INSTRUMENTATION_CODE: -1',
    'Tests run: 1, Failures: 1, Errors: 0',
  ].join('\n');
  const result = parseInstrumentationResult(output, 0);
  assert.deepEqual(result.failure, {
    phase: 'test_entered',
    exceptionClass: 'AssertionError',
    frame: {
      class: 'com.wokant.luminostudy.offline.OfflineColdStartHiltTest',
      method: 'seedEncryptedSnapshotsForProcessRestart',
      line: 112,
    },
  });
  assert.equal(JSON.stringify(result.failure).includes('secret-canary'), false);
  assert.equal(result.passed, false);
});

test('extracts only allowlisted failure phase, class, and app frame', () => {
  const result = parseSanitizedFailureMarker(
    'raw exception message must not escape\nLS_SP02_05_FAILURE:{"phase":"bridge_port_validated","exceptionClass":"AssertionError","frame":{"class":"com.wokant.luminostudy.offline.SubjectsScheduleBackendOfflineIntegrationTest","method":"liveSubjectsAndSchedulePersistEncryptedAndReadAfterRoomReopenWhenTransportFails","line":147}}',
  );
  assert.deepEqual(result, {
    phase: 'bridge_port_validated',
    exceptionClass: 'AssertionError',
    frame: {
      class: 'com.wokant.luminostudy.offline.SubjectsScheduleBackendOfflineIntegrationTest',
      method: 'liveSubjectsAndSchedulePersistEncryptedAndReadAfterRoomReopenWhenTransportFails',
      line: 147,
    },
  });
});

test('parses structured Android instrumentation status for the fixed diagnostic sentinel', () => {
  const output = [
    'INSTRUMENTATION_STATUS: ls_sp02_05_failure={"phase":"diagnostic_sentinel","exceptionClass":"AssertionError","frame":{"class":"com.wokant.luminostudy.offline.SubjectsScheduleBackendOfflineIntegrationTest","method":"diagnosticCaptureSentinelFailure","line":123}}',
    'INSTRUMENTATION_STATUS_CODE: 0',
    'FAILURES!!!',
    'Tests run: 1, Failures: 1, Errors: 0',
    'INSTRUMENTATION_CODE: -1',
  ].join('\n');
  const result = parseInstrumentationResult(output, 0);
  assert.deepEqual(result.failure, {
    phase: 'diagnostic_sentinel',
    exceptionClass: 'AssertionError',
    frame: {
      class: 'com.wokant.luminostudy.offline.SubjectsScheduleBackendOfflineIntegrationTest',
      method: 'diagnosticCaptureSentinelFailure',
      line: 123,
    },
  });
  assert.equal(result.passed, false);
});

test('captures only allowlisted OS callback phase, exception class, and app frame', () => {
  const output = [
    'INSTRUMENTATION_STATUS: ls_sp02_05_failure={"phase":"os_api_url_validated","exceptionClass":"AssertionError","frame":{"class":"com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest","method":"validatedSystemNetworkRestorationRefreshesVisibleSchedule","line":61},"message":"secret-canary-token"}',
    'INSTRUMENTATION_STATUS_CODE: 0',
    'FAILURES!!!',
    'Tests run: 1, Failures: 1, Errors: 0',
    'INSTRUMENTATION_CODE: -1',
  ].join('\n');
  const result = parseInstrumentationResult(output, 0);
  assert.deepEqual(result.failure, {
    phase: 'os_api_url_validated',
    exceptionClass: 'AssertionError',
    frame: {
      class: 'com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest',
      method: 'validatedSystemNetworkRestorationRefreshesVisibleSchedule',
      line: 61,
    },
  });
  assert.equal(JSON.stringify(result.failure).includes('secret-canary'), false);
});

test('preserves sanitized auth phase and ClassCastException diagnostics', () => {
  const output = [
    'INSTRUMENTATION_STATUS: ls_sp02_05_failure={"phase":"os_auth_repository_resolving","exceptionClass":"ClassCastException","frame":{"class":"com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest","method":"restoreSyntheticSession","line":164},"message":"must-not-escape"}',
    'FAILURES!!!',
    'Tests run: 1, Failures: 1, Errors: 0',
    'INSTRUMENTATION_CODE: -1',
  ].join('\n');
  const result = parseInstrumentationResult(output, 0);
  assert.deepEqual(result.failure, {
    phase: 'os_auth_repository_resolving',
    exceptionClass: 'ClassCastException',
    frame: {
      class: 'com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest',
      method: 'restoreSyntheticSession',
      line: 164,
    },
  });
  assert.equal(JSON.stringify(result).includes('must-not-escape'), false);
});

test('preserves sanitized custom failure marker when instrumentation exits without a JUnit summary', () => {
  const output = [
    'INSTRUMENTATION_STATUS: ls_sp02_05_failure={"phase":"os_context_loaded","exceptionClass":"Exception","frame":{"class":"com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest","method":"readSyntheticContext","line":177},"message":"secret-canary-body"}',
    'INSTRUMENTATION_STATUS_CODE: 0',
    'INSTRUMENTATION_CODE: 0',
  ].join('\n');
  const result = parseInstrumentationResult(output, 0);
  assert.deepEqual(result.failure, {
    phase: 'os_context_loaded',
    exceptionClass: 'Exception',
    frame: {
      class: 'com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest',
      method: 'readSyntheticContext',
      line: 177,
    },
  });
  assert.equal(result.tests, null);
  assert.equal(result.instrumentationCode, 0);
  assert.equal(result.passed, false);
  assert.equal(JSON.stringify(result).includes('secret-canary'), false);
});

test('bounds cause-chain diagnostics to allowlisted frames and never promotes missing JUnit to PASS', () => {
  const safeFrame = (method, line) => ({
    class: 'com.wokant.luminostudy.MainActivity', method, line,
  });
  const output = [
    `INSTRUMENTATION_STATUS: ls_sp02_05_failure=${JSON.stringify({
      phase: 'test_entered',
      exceptionClass: 'IllegalStateException',
      frame: safeFrame('onCreate', 26),
      causes: [
        { exceptionClass: 'IllegalStateException', frames: [safeFrame('onCreate', 26), { class: 'android.app.Activity', method: 'performCreate', line: 100 }] },
        { exceptionClass: 'InvocationTargetException', frames: [safeFrame('newApplication', 44)] },
        ...Array.from({ length: 6 }, (_, index) => ({ exceptionClass: 'RuntimeException', frames: [safeFrame(`cause${index}`, index + 1)] })),
      ],
      message: 'secret-canary-message',
      url: 'https://secret-canary.invalid',
      args: ['secret-canary-arg'],
    })}`,
    'INSTRUMENTATION_CODE: 0',
  ].join('\n');
  const result = parseInstrumentationResult(output, 0);
  assert.equal(result.tests, null);
  assert.equal(result.passed, false);
  assert.equal(result.failure.exceptionClass, 'IllegalStateException');
  assert.equal(result.failure.causes.length, 5);
  assert.deepEqual(result.failure.causes[0].frames, [safeFrame('onCreate', 26)]);
  assert.equal(JSON.stringify(result).includes('secret-canary'), false);
});

test('extracts only allowlisted app stack details from an unreconciled instrumentation terminal', () => {
  const output = [
    'INSTRUMENTATION_STATUS: stack=java.lang.Exception: secret-canary-message',
    'INSTRUMENTATION_STATUS: stack=    at com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest.readSyntheticContext(ConnectivityOsCallbackInstrumentedTest.kt:177)',
    'INSTRUMENTATION_CODE: 0',
  ].join('\n');
  const result = parseInstrumentationResult(output, 0);
  assert.deepEqual(result.failure, {
    phase: 'test_entered',
    exceptionClass: 'Exception',
    frame: {
      class: 'com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest',
      method: 'readSyntheticContext',
      line: 177,
    },
  });
  assert.equal(result.tests, null);
  assert.equal(result.instrumentationCode, 0);
  assert.equal(result.passed, false);
  assert.equal(JSON.stringify(result).includes('secret-canary'), false);
});

test('rejects non-allowlisted phase/class and strips foreign frames', () => {
  assert.equal(parseSanitizedFailureMarker(
    'LS_SP02_05_FAILURE:{"phase":"secret","exceptionClass":"AssertionError","frame":null}',
  ), null);
  assert.equal(parseSanitizedFailureMarker(
    'LS_SP02_05_FAILURE:{"phase":"test_entered","exceptionClass":"SecretException","frame":null}',
  ), null);
  assert.deepEqual(parseSanitizedFailureMarker(
    'LS_SP02_05_FAILURE:{"phase":"test_entered","exceptionClass":"Exception","frame":{"class":"java.lang.String","method":"x","line":1}}',
  ), { phase: 'test_entered', exceptionClass: 'Exception', frame: null });
});

test('sanitizes launcher failure class and app frame without retaining message canaries', () => {
  const output = [
    'INSTRUMENTATION_FAILED: process crashed with secret-canary-token',
    'java.lang.SecurityException: secret-canary-password',
    '    at com.wokant.luminostudy.offline.OfflineColdStartHiltTest.injectBindings(OfflineColdStartHiltTest.kt:91)',
    '    at java.lang.reflect.Method.invoke(Method.java:566)',
  ].join('\n');
  const diagnostic = parseInstrumentationLaunchDiagnostic(output, 1);
  assert.deepEqual(diagnostic, {
    category: 'instrumentation_failed',
    exceptionClass: 'SecurityException',
    frame: {
      class: 'com.wokant.luminostudy.offline.OfflineColdStartHiltTest',
      method: 'injectBindings',
      file: 'OfflineColdStartHiltTest.kt',
      line: 91,
    },
  });
  assert.equal(JSON.stringify(diagnostic).includes('secret-canary'), false);
  assert.equal(parseInstrumentationLaunchDiagnostic(output, 0), null);
});

test('uses fixed launch categories and rejects non-app frames and arbitrary classes', () => {
  const output = [
    'INSTRUMENTATION_ABORTED: secret-canary-message',
    'com.example.SecretFailure: secret-canary-body',
    '    at java.lang.String.valueOf(String.java:123)',
  ].join('\n');
  assert.deepEqual(parseInstrumentationLaunchDiagnostic(output, 1), {
    category: 'instrumentation_aborted', exceptionClass: null, frame: null,
  });
  assert.deepEqual(parseInstrumentationLaunchDiagnostic('opaque stderr secret-canary', 1), {
    category: 'uncategorized_nonzero_exit', exceptionClass: null, frame: null,
  });
});
