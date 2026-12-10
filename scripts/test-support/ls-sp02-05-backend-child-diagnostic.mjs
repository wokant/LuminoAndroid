import { relative, resolve, sep } from 'node:path';

const runIdPattern = /^[a-f0-9]{32}$/;
const allowedSignals = new Set(['SIGABRT', 'SIGINT', 'SIGKILL', 'SIGTERM']);
const allowedExceptionClasses = new Set([
  'AggregateError', 'Error', 'EvalError', 'RangeError', 'ReferenceError',
  'SyntaxError', 'TSError', 'TypeError', 'URIError',
]);
const maximumCapturedBytes = 64 * 1024;

function relativeFrame(line, roots) {
  const match = line.match(/^\s*at\s+(?:[^()]*\s+\()?(.+?):(\d+):(\d+)\)?\s*$/);
  if (!match) return null;
  const location = match[1].replace(/^file:\/\//, '');
  const absoluteLocation = resolve(location);
  for (const root of roots) {
    const absoluteRoot = resolve(root.path);
    const path = relative(absoluteRoot, absoluteLocation);
    if (!path || path === '..' || path.startsWith(`..${sep}`) || path.startsWith(sep)) continue;
    return {
      source: root.name,
      path: path.split(sep).join('/').slice(0, 240),
      line: Number(match[2]),
      column: Number(match[3]),
    };
  }
  return null;
}

function relativeDiagnosticLocation(pathname, line, column, roots) {
  const normalizedPath = pathname.trim().replace(/^file:\/\//, '');
  for (const root of roots) {
    const absoluteRoot = resolve(root.path);
    const candidates = [resolve(normalizedPath), resolve(absoluteRoot, normalizedPath)];
    for (const candidate of candidates) {
      const path = relative(absoluteRoot, candidate);
      if (!path || path === '..' || path.startsWith(`..${sep}`) || path.startsWith(sep)) continue;
      return {
        source: root.name,
        path: path.split(sep).join('/').slice(0, 240),
        line: Number(line),
        column: Number(column),
      };
    }
  }
  return null;
}

function classify(text, exceptionClass) {
  if (/\bMODULE_NOT_FOUND\b|Cannot find module/.test(text)) return 'module_resolution';
  if (/\bERR_MODULE_NOT_FOUND\b|Cannot find package/.test(text)) return 'package_resolution';
  if (/\bEACCES\b|\bEPERM\b/.test(text)) return 'permission';
  if (/\bENOENT\b/.test(text)) return 'file_resolution';
  if (exceptionClass === 'TSError' || /diagnostic code\d+/i.test(text)) return 'typescript_bootstrap';
  if (exceptionClass === 'SyntaxError') return 'syntax';
  if (exceptionClass) return 'bootstrap_exception';
  return 'child_exit_without_exception_record';
}

/** Keeps process output transient; returns only allowlisted failure metadata. */
export function sanitizeBackendChildDiagnostic({
  runId, exitCode, signal, stdout, stderr, stdoutBytes, stderrBytes, outputTruncated,
  backendRoot, harnessRoot,
}) {
  if (!runIdPattern.test(runId ?? '')
    || !(exitCode === null || Number.isInteger(exitCode) && exitCode >= 0 && exitCode <= 255)
    || !(signal === null || allowedSignals.has(signal))
    || typeof stdout !== 'string' || typeof stderr !== 'string'
    || !Number.isInteger(stdoutBytes) || stdoutBytes < 0
    || !Number.isInteger(stderrBytes) || stderrBytes < 0
    || typeof outputTruncated !== 'boolean'
    || typeof backendRoot !== 'string' || typeof harnessRoot !== 'string') {
    throw new TypeError('Invalid Backend child diagnostic input.');
  }
  const text = `${stderr}\n${stdout}`.slice(0, maximumCapturedBytes);
  const exceptionMatch = text.match(/^\s*(AggregateError|EvalError|RangeError|ReferenceError|SyntaxError|TSError|TypeError|URIError|Error):/m);
  const exceptionClass = exceptionMatch && allowedExceptionClasses.has(exceptionMatch[1])
    ? exceptionMatch[1] : null;
  const roots = [{ name: 'backend', path: backendRoot }, { name: 'harness', path: harnessRoot }];
  const frames = text.split(/\r?\n/)
    .map((line) => relativeFrame(line, roots))
    .filter(Boolean)
    .slice(0, 8);
  const typescriptDiagnostics = [];
  const diagnosticPattern = /^(.+?)\((\d+),(\d+)\):\s+error\s+TS(\d{4,5}):/gm;
  for (const match of text.matchAll(diagnosticPattern)) {
    const location = relativeDiagnosticLocation(match[1], match[2], match[3], roots);
    if (location) typescriptDiagnostics.push({ code: `TS${match[4]}`, ...location });
    if (typescriptDiagnostics.length === 8) break;
  }
  return {
    schemaVersion: 1,
    runId,
    phase: 'BACKEND_START',
    childExitCode: exitCode,
    childSignal: signal,
    category: classify(text, exceptionClass),
    exceptionClass,
    frames,
    typescriptDiagnostics,
    stdoutBytes,
    stderrBytes,
    outputTruncated: outputTruncated || stdoutBytes + stderrBytes > maximumCapturedBytes,
    rawOutputPersisted: false,
  };
}
