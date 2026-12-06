const attendanceStageNames = new Set([
  'attendance-context-read',
  'attendance-session-restored',
  'attendance-dashboard-ready',
  'attendance-screen-ready',
  'attendance-period-selected',
  'attendance-refreshing',
  'attendance-503-visible',
  'attendance-retry-tapped',
  'attendance-recovered',
  'attendance-test-failed',
]);

const attendanceDiagnosticKeys = new Set([
  'runId', 'stage', 'events', 'selectedPeriodLabel', 'errorClass', 'errorFrames', 'causeClass', 'causeFrames',
]);

const frameFiles = new Set([
  'StudentAttendanceLiveUiTest.kt',
  'StudentAcademicScreens.kt',
  'StudentDashboardViewModel.kt',
]);

const safeIdentifier = /^[A-Za-z][A-Za-z0-9_$]{0,79}$/;
const safeFrameClass = /^[A-Za-z0-9_.$<>-]{1,180}$/;
const safeFrameMethod = /^[A-Za-z0-9_.$<>-]{1,100}$/;

export function validateAttendanceStage(value, expectedRunId, expectedPeriodLabel) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return 'stage-not-object';
  if (Object.keys(value).some((key) => !attendanceDiagnosticKeys.has(key))) return 'stage-unexpected-key';
  if (value.runId !== expectedRunId) return 'stage-run-id-mismatch';
  if (!attendanceStageNames.has(value.stage)) return 'stage-not-allowed';
  if (!Array.isArray(value.events) || value.events.length > 20
    || value.events.some((event) => typeof event !== 'string' || !/^[a-z0-9-]{1,64}$/.test(event))) {
    return 'stage-events-invalid';
  }
  if (value.selectedPeriodLabel !== undefined && value.selectedPeriodLabel !== expectedPeriodLabel) {
    return 'stage-period-invalid';
  }
  if (value.errorClass != null && !safeIdentifier.test(value.errorClass)) return 'stage-error-class-invalid';
  if (value.causeClass != null && !safeIdentifier.test(value.causeClass)) return 'stage-cause-class-invalid';
  for (const key of ['errorFrames', 'causeFrames']) {
    const frames = value[key];
    if (frames === undefined) continue;
    if (!Array.isArray(frames) || frames.length > 10 || frames.some((frame) => !isSafeFrame(frame))) {
      return key === 'errorFrames' ? 'stage-error-frames-invalid' : 'stage-cause-frames-invalid';
    }
  }
  return null;
}

export function sanitizeAttendanceJUnitFailure(output) {
  const lines = String(output).split(/\r?\n/);
  const failureMarker = lines.some((line) => /FAILURES!!!|INSTRUMENTATION_FAILED|There (?:was|were)\s+\d+\s+failures?/i.test(line));
  if (!failureMarker) return null;

  const exceptionLine = lines.find((line) => /(?:stack=|^\s*)([A-Za-z_$][A-Za-z0-9_$.]*(?:AssertionFailedError|AssertionError|Exception|Error|Failure))(?::|$)/.test(line));
  const qualifiedClass = exceptionLine?.match(/(?:stack=|^\s*)([A-Za-z_$][A-Za-z0-9_$.]*(?:AssertionFailedError|AssertionError|Exception|Error|Failure))(?::|$)/)?.[1];
  const exceptionClass = qualifiedClass?.split('.').at(-1);
  const category = exceptionClass && /Assertion(?:Failed)?Error|AssertionFailedError/.test(exceptionClass)
    ? 'ASSERTION_FAILURE'
    : exceptionClass && /Timeout/.test(exceptionClass) ? 'UI_TIMEOUT' : 'TEST_EXCEPTION';

  const sourceFrames = [];
  for (const line of lines) {
    const match = line.match(/^\s*at\s+[A-Za-z0-9_.$]+\(([^():]+):(\d+)\)\s*$/);
    if (!match || !frameFiles.has(match[1])) continue;
    const file = match[1];
    const lineNumber = Number(match[2]);
    if (!Number.isSafeInteger(lineNumber) || lineNumber < 1) continue;
    sourceFrames.push({ file, line: lineNumber });
    if (sourceFrames.length === 5) break;
  }

  return {
    code: category,
    exceptionClass: exceptionClass && safeIdentifier.test(exceptionClass) ? exceptionClass : 'UnknownFailure',
    sourceFrames,
  };
}

function isSafeFrame(frame) {
  return Boolean(frame && typeof frame === 'object' && !Array.isArray(frame)
    && Object.keys(frame).every((key) => ['className', 'methodName', 'lineNumber'].includes(key))
    && typeof frame.className === 'string' && safeFrameClass.test(frame.className)
    && typeof frame.methodName === 'string' && safeFrameMethod.test(frame.methodName)
    && (frame.lineNumber === null || Number.isInteger(frame.lineNumber)));
}
