import { androidTestPhases } from './ls-sp02-05-android-test-phase-contract.mjs';
import { parseSanitizedReceiptPublication } from './ls-sp02-05-android-test-receipt.mjs';

const allowedFailurePhases = new Set(androidTestPhases);
const allowedExceptionClasses = new Set([
  'AssertionError', 'IOException', 'IllegalArgumentException', 'IllegalStateException', 'Exception',
  'RuntimeException', 'SecurityException', 'NullPointerException', 'ClassCastException', 'InvocationTargetException',
  'ClassNotFoundException', 'NoSuchMethodException', 'UnsupportedOperationException',
  'IllegalAccessException', 'NoClassDefFoundError', 'ExceptionInInitializerError', 'Error',
]);
const safeFrameClass = /^com\.wokant\.luminostudy\.[A-Za-z0-9_.$]{1,150}$/;
const safeFrameMethod = /^[A-Za-z0-9_$<>]{1,100}$/;
const receiptSizeBuckets = new Set(['0_2k', '2_4k', '4_8k', 'over_8k']);
const allowedLaunchCategories = new Set([
  'instrumentation_failed', 'instrumentation_aborted', 'process_crashed',
  'runner_not_registered', 'uncategorized_nonzero_exit',
]);
const allowedLaunchExceptionClasses = new Set([
  'AssertionError', 'ClassNotFoundException', 'Exception', 'IllegalArgumentException',
  'IllegalStateException', 'IOException', 'RuntimeException', 'SecurityException', 'ClassCastException',
]);
const safeLaunchFrameClass = /^com\.wokant\.luminostudy\.[A-Za-z0-9_.$]{1,150}$/;
const safeLaunchFrameMethod = /^[A-Za-z0-9_$<>]{1,100}$/;
const safeLaunchFrameLocation = /^([A-Za-z0-9_.$-]{1,120}\.kt):(\d+)$/;

export function parseInstrumentationLaunchDiagnostic(output, adbExitCode) {
  if (!Number.isInteger(adbExitCode) || adbExitCode === 0) return null;
  const lines = output.split(/\r?\n/);
  const category = lines.some((line) => line.startsWith('INSTRUMENTATION_FAILED:'))
    ? 'instrumentation_failed'
    : lines.some((line) => line.startsWith('INSTRUMENTATION_ABORTED:'))
      ? 'instrumentation_aborted'
      : lines.some((line) => /shortMsg=Process crashed\b/.test(line))
        ? 'process_crashed'
        : lines.some((line) => /(?:Unable to find instrumentation info|No instrumentation registered)\b/.test(line))
          ? 'runner_not_registered'
          : 'uncategorized_nonzero_exit';
  let exceptionClass = null;
  for (const line of lines) {
    const match = line.match(/^\s*(?:Caused by:\s*)?(?:[A-Za-z0-9_.$]+\.)?([A-Za-z_$][\w$]*(?:Exception|Error))(?::|$)/);
    if (match && allowedLaunchExceptionClasses.has(match[1])) {
      exceptionClass = match[1];
      break;
    }
  }
  let frame = null;
  for (const line of lines) {
    const match = line.match(/^\s*at\s+([A-Za-z0-9_.$]+)\(([^()]+)\)/);
    const methodSeparator = match?.[1]?.lastIndexOf('.') ?? -1;
    const className = methodSeparator > 0 ? match[1].slice(0, methodSeparator) : '';
    const methodName = methodSeparator > 0 ? match[1].slice(methodSeparator + 1) : '';
    const location = match?.[2] ? safeLaunchFrameLocation.exec(match[2]) : null;
    if (match && safeLaunchFrameClass.test(className) && safeLaunchFrameMethod.test(methodName) && location) {
      frame = { class: className, method: methodName, file: location[1], line: Number(location[2]) };
      break;
    }
  }
  return {
    category: allowedLaunchCategories.has(category) ? category : 'uncategorized_nonzero_exit',
    exceptionClass,
    frame,
  };
}

function parseReceiptShape(output) {
  const prefix = 'INSTRUMENTATION_STATUS: ls_sp02_05_receipt_shape=';
  const line = output.split(/\r?\n/).find((item) => item.startsWith(prefix));
  if (!line) return null;
  try {
    const marker = JSON.parse(line.slice(prefix.length));
    if (!marker || Object.keys(marker).sort().join(',') !== 'bodySizeBucket,eventCount,phaseCount,probeCount,transportEventCount,withinBounds'
      || ![marker.eventCount, marker.phaseCount, marker.probeCount, marker.transportEventCount].every(Number.isInteger)
      || marker.eventCount < 0 || marker.eventCount > 20 || marker.phaseCount < 0 || marker.phaseCount > 33
      || marker.probeCount < 0 || marker.probeCount > 1 || marker.transportEventCount < 0 || marker.transportEventCount > 100
      || !receiptSizeBuckets.has(marker.bodySizeBucket) || typeof marker.withinBounds !== 'boolean') return null;
    return {
      eventCount: marker.eventCount, phaseCount: marker.phaseCount, probeCount: marker.probeCount,
      transportEventCount: marker.transportEventCount, bodySizeBucket: marker.bodySizeBucket,
      withinBounds: marker.withinBounds,
    };
  } catch {
    return null;
  }
}

export function parseSanitizedFailureMarker(output) {
  const markerPrefix = 'LS_SP02_05_FAILURE:';
  const lines = output.split(/\r?\n/);
  const direct = lines.find((line) => line.includes(markerPrefix));
  const status = lines.find((line) => line.startsWith('INSTRUMENTATION_STATUS: ls_sp02_05_failure='));
  if (!direct && !status) return null;
  const raw = direct
    ? direct.slice(direct.indexOf(markerPrefix) + markerPrefix.length)
    : status.slice('INSTRUMENTATION_STATUS: ls_sp02_05_failure='.length);
  try {
    const value = JSON.parse(raw);
    if (!value || !allowedFailurePhases.has(value.phase)
      || !allowedExceptionClasses.has(value.exceptionClass)) return null;
    const sanitizeFrame = (item) => item && safeFrameClass.test(item.class)
      && safeFrameMethod.test(item.method)
      && (item.line === null || Number.isInteger(item.line) && item.line > 0)
      ? { class: item.class, method: item.method, line: item.line }
      : null;
    const frame = sanitizeFrame(value.frame);
    const failure = { phase: value.phase, exceptionClass: value.exceptionClass, frame };
    if (Array.isArray(value.causes)) {
      failure.causes = value.causes.slice(0, 5).flatMap((cause) => {
        if (!cause || !allowedExceptionClasses.has(cause.exceptionClass) || !Array.isArray(cause.frames)) return [];
        return [{
          exceptionClass: cause.exceptionClass,
          frames: cause.frames.slice(0, 5).map(sanitizeFrame).filter(Boolean),
        }];
      });
    }
    return failure;
  } catch {
    return null;
  }
}

function parseSanitizedJunitFailureDiagnostic(output) {
  const lines = output.split(/\r?\n/);
  const stackPrefix = 'INSTRUMENTATION_STATUS: stack=';
  const statusStack = lines
    .filter((line) => line.startsWith(stackPrefix))
    .map((line) => line.slice(stackPrefix.length));
  const diagnosticLines = statusStack.length > 0 ? statusStack : lines;

  let exceptionClass = null;
  for (const line of diagnosticLines) {
    const match = line.match(/(?:Caused by:\s*)?(?:[A-Za-z0-9_.$]+\.)?((?:[A-Za-z_$][\w$]*(?:Exception|Error))|Exception|Error)(?::|$)/);
    if (match && allowedExceptionClasses.has(match[1])) {
      exceptionClass = match[1];
      break;
    }
  }
  if (!exceptionClass) return null;

  let frame = null;
  for (const rawLine of lines) {
    const line = rawLine.startsWith(stackPrefix) ? rawLine.slice(stackPrefix.length) : rawLine;
    const match = line.replace(/\\t/g, '\t').match(/(?:^|\s)at\s+([A-Za-z0-9_.$]+)\(([^()]+)\)/);
    const methodSeparator = match?.[1]?.lastIndexOf('.') ?? -1;
    const className = methodSeparator > 0 ? match[1].slice(0, methodSeparator) : '';
    const methodName = methodSeparator > 0 ? match[1].slice(methodSeparator + 1) : '';
    const location = match?.[2] ? safeLaunchFrameLocation.exec(match[2]) : null;
    if (match && safeFrameClass.test(className) && safeFrameMethod.test(methodName) && location) {
      frame = { class: className, method: methodName, line: Number(location[2]) };
      break;
    }
  }
  const phase = frame?.method === 'injectBindings' || frame?.method === '<init>'
    ? 'test_setup'
    : 'test_entered';
  return { phase, exceptionClass, frame };
}

export function parseInstrumentationResult(output, adbExitCode) {
  const instrumentationCode = Number(output.match(/INSTRUMENTATION_CODE:\s*(-?\d+)/)?.[1] ?? NaN);
  const junitSummary = output.match(/Tests run:\s*(\d+),\s*Failures:\s*(\d+)(?:,\s*Errors:\s*(\d+))?/);
  const successSummary = output.match(/\bOK\s*\((\d+)\s+tests?\)/);
  const tests = Number(junitSummary?.[1] ?? successSummary?.[1] ?? NaN);
  const failures = Number(junitSummary?.[2] ?? (successSummary ? 0 : NaN));
  const errors = Number(junitSummary ? (junitSummary[3] ?? 0) : (successSummary ? 0 : NaN));
  const terminalUnreconciled = adbExitCode !== 0 || instrumentationCode !== -1
    || !Number.isFinite(tests) || !Number.isFinite(failures) || !Number.isFinite(errors);

  return {
    instrumentationCode: Number.isFinite(instrumentationCode) ? instrumentationCode : null,
    tests: Number.isFinite(tests) ? tests : null,
    failures: Number.isFinite(failures) ? failures : null,
    errors: Number.isFinite(errors) ? errors : null,
    failure: parseSanitizedFailureMarker(output)
      ?? (failures > 0 || terminalUnreconciled ? parseSanitizedJunitFailureDiagnostic(output) : null),
    receiptPublication: parseSanitizedReceiptPublication(output),
    receiptShape: parseReceiptShape(output),
    passed: adbExitCode === 0 && instrumentationCode === -1
      && tests === 1 && failures === 0 && errors === 0,
  };
}
