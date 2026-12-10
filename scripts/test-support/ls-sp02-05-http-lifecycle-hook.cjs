'use strict';

const { appendFileSync, chmodSync, lstatSync, realpathSync, writeFileSync } = require('node:fs');
const { randomUUID } = require('node:crypto');
const { dirname, basename, resolve } = require('node:path');
const http = require('node:http');

const RUN_ID_PATTERN = /^[a-f0-9]{32}$/;
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const ALLOWED_ROUTES = new Set([
  'GET /api/v1/auth/me',
  'POST /api/v1/auth/mobile/login',
  'GET /api/v1/auth/mobile/offline-keys',
  'POST /api/v1/auth/mobile/offline-grants/challenge',
  'POST /api/v1/auth/mobile/offline-grants',
  'POST /api/v1/auth/mobile/offline-grants/status',
  'GET /api/v1/student-portal/subjects',
  'GET /api/v1/student-portal/schedule',
]);
const INSTALLED = Symbol.for('lumino.test.httpLifecycleHook.installed');
const FAILURE_METADATA = Symbol.for('lumino.test.httpLifecycleHook.failureMetadata');
const MAX_EVENTS = 200;
const ALLOWED_EXCEPTION_CLASSES = new Set([
  'BadRequestException', 'UnauthorizedException', 'ForbiddenException', 'NotFoundException',
  'ConflictException', 'TooManyRequestsException', 'HttpException', 'Error', 'Exception',
]);
const ALLOWED_EXCEPTION_STATUSES = new Set([400, 401, 403, 404, 409, 429, 500, 503]);

function requestPathInfo(request) {
  const rawUrl = typeof request?.url === 'string' ? request.url : '/';
  const queryPresent = rawUrl.includes('?');
  let rawPath;
  let decodedPath;
  try {
    rawPath = new URL(rawUrl, 'http://lumino.invalid').pathname;
    decodedPath = decodeURIComponent(rawPath);
  } catch {
    return null;
  }
  const encodedPath = /%[0-9a-f]{2}/i.test(rawPath);
  const trailingSlash = decodedPath.length > 1 && decodedPath.endsWith('/');
  const path = decodedPath.replace(/\/{2,}/g, '/').replace(/\/$/, '') || '/';
  const method = typeof request?.method === 'string' ? request.method.toUpperCase() : '';
  if (!ALLOWED_ROUTES.has(`${method} ${path}`)) return null;
  return {
    method,
    path,
    rawPathMatchesExpected: rawPath === path,
    queryPresent,
    encodedPathPresent: encodedPath,
    trailingSlash,
  };
}

function hostCategory(headers) {
  const host = headers?.host;
  if (typeof host !== 'string' || host.length === 0) return 'other';
  try {
    const hostname = new URL(`http://${host}`).hostname.toLowerCase();
    if (hostname === '127.0.0.1' || hostname === 'localhost' || hostname === '[::1]') return 'loopback';
    if (hostname === '10.0.2.2') return 'emulatorGateway';
    return 'other';
  } catch {
    return 'other';
  }
}

function headerCategory(headers, name) {
  const value = headers?.[name];
  return typeof value === 'string' ? value.toLowerCase() : '';
}

function requestHeaderMetadata(request) {
  const headers = request?.headers ?? {};
  const contentType = headerCategory(headers, 'content-type');
  const mediaType = contentType.split(';', 1)[0].trim();
  const charsetMatch = /(?:^|;)\s*charset\s*=\s*["']?([^;"'\s]+)/i.exec(contentType);
  const charsetCategory = !charsetMatch ? 'missing'
    : ['utf-8', 'utf8'].includes(charsetMatch[1].toLowerCase()) ? 'utf8' : 'other';
  const accept = headerCategory(headers, 'accept');
  const transferEncoding = headerCategory(headers, 'transfer-encoding');
  const httpVersion = typeof request?.httpVersion === 'string' && ['1.0', '1.1', '2.0'].includes(request.httpVersion)
    ? request.httpVersion : 'other';
  return {
    hostCategory: hostCategory(headers),
    httpVersion,
    contentTypeCategory: contentType.length === 0 ? 'missing'
      : mediaType === 'application/json' ? 'application_json' : 'other',
    contentTypeCharsetCategory: charsetCategory,
    contentLengthPresent: Object.hasOwn(headers, 'content-length'),
    transferEncodingCategory: transferEncoding.length === 0 ? 'missing'
      : transferEncoding.split(',').some((value) => value.trim() === 'chunked') ? 'chunked' : 'other',
    acceptCategory: accept.length === 0 ? 'missing'
      : accept.includes('application/json') ? 'json'
        : accept.includes('*/*') ? 'wildcard' : 'other',
    authorizationPresent: Object.hasOwn(headers, 'authorization'),
    cookiePresent: Object.hasOwn(headers, 'cookie'),
    apiVersionPresent: Object.hasOwn(headers, 'x-api-version'),
  };
}

function routeResponseMetadata(request) {
  const route = request?.route;
  const routeMatched = route !== null && typeof route === 'object';
  const routePath = typeof route?.path === 'string' ? route.path : '';
  const baseUrl = typeof request?.baseUrl === 'string' ? request.baseUrl : '';
  let normalizedRoute = '';
  try {
    normalizedRoute = new URL(`${baseUrl}/${routePath}`, 'http://lumino.invalid').pathname
      .replace(/\/{2,}/g, '/').replace(/\/$/, '') || '/';
  } catch {}
  const failure = request?.[FAILURE_METADATA];
  const exceptionClass = ALLOWED_EXCEPTION_CLASSES.has(failure?.exceptionClass) ? failure.exceptionClass : null;
  const exceptionStatus = ALLOWED_EXCEPTION_STATUSES.has(failure?.status) ? failure.status : null;
  return {
    routeMatched,
    matchedRouteIsMobileLogin: routeMatched && request.method?.toUpperCase() === 'POST'
      && normalizedRoute === '/api/v1/auth/mobile/login',
    exceptionClass,
    exceptionStatus,
  };
}

function sanitizeRequestMetadata(request, runId) {
  if (!RUN_ID_PATTERN.test(runId ?? '')) return null;
  const correlation = request?.headers?.['x-correlation-id'];
  if (typeof correlation !== 'string' || !UUID_PATTERN.test(correlation)) return null;
  const pathInfo = requestPathInfo(request);
  if (!pathInfo) return null;
  return {
    runId,
    correlationId: correlation.toLowerCase(),
    ...pathInfo,
    ...requestHeaderMetadata(request),
  };
}

function createSanitizedRequestAuditMiddleware({ runId, writeEvent }) {
  if (typeof writeEvent !== 'function') throw new TypeError('Audit writer is required.');
  return function sanitizedRequestAuditMiddleware(request, response, next) {
    try {
      const metadata = sanitizeRequestMetadata(request, runId);
      if (metadata && response && typeof response.once === 'function') {
        response.once('finish', () => {
          try {
            writeEvent({
              ...metadata,
              status: Number.isInteger(response.statusCode) ? response.statusCode : null,
              ...routeResponseMetadata(request),
            });
          } catch {}
        });
      }
    } catch {
      // The test-only audit is best-effort and must not interrupt Nest routing.
    } finally {
      if (typeof next === 'function') next();
    }
  };
}

function installHttpLifecycleAudit(serverPrototype, { runId, writeEvent, monotonicNs }) {
  if (!serverPrototype || typeof serverPrototype.emit !== 'function' || typeof writeEvent !== 'function') {
    throw new TypeError('HTTP lifecycle observer dependencies are invalid.');
  }
  if (serverPrototype[INSTALLED]) return false;
  const originalEmit = serverPrototype.emit;
  let eventCount = 0;
  const record = (event) => {
    if (eventCount >= MAX_EVENTS) return;
    eventCount += 1;
    writeEvent(event);
  };
  Object.defineProperty(serverPrototype, INSTALLED, { value: true, configurable: false });
  serverPrototype.emit = function observedEmit(eventName, ...args) {
    if (eventName === 'request') {
      const [request, response] = args;
      const headers = request?.headers;
      const correlation = headers?.['x-correlation-id'];
      if (headers && (typeof correlation !== 'string' || !UUID_PATTERN.test(correlation))) {
        headers['x-correlation-id'] = randomUUID();
      }
      const metadata = sanitizeRequestMetadata(request, runId);
      if (metadata && response && typeof response.once === 'function') {
        try { record({ ...metadata, event: 'request_received', monotonicNs: monotonicNs() }); } catch {}
        response.once('finish', () => {
          try {
            record({
              ...metadata,
              event: 'response_finished',
              status: Number.isInteger(response.statusCode) ? response.statusCode : null,
              ...routeResponseMetadata(request),
              monotonicNs: monotonicNs(),
            });
          } catch {}
        });
      }
    }
    return originalEmit.call(this, eventName, ...args);
  };
  return true;
}

function privateRunPaths() {
  const runId = process.env.LUMINO_TEST_RUN_ID;
  const readyFile = process.env.LUMINO_TEST_READY_FILE;
  const lifecycleFile = process.env.LUMINO_TEST_HTTP_LIFECYCLE_FILE;
  const hookReadyFile = process.env.LUMINO_TEST_HTTP_LIFECYCLE_READY_FILE;
  if (!RUN_ID_PATTERN.test(runId ?? '') || !readyFile || !lifecycleFile || !hookReadyFile) {
    throw new Error('Run-owned HTTP lifecycle channel is incomplete.');
  }
  const directory = dirname(readyFile);
  if (resolve(directory) !== directory || basename(directory) !== runId
    || dirname(lifecycleFile) !== directory || basename(lifecycleFile) !== 'backend-http-lifecycle.jsonl'
    || dirname(hookReadyFile) !== directory || basename(hookReadyFile) !== 'backend-http-lifecycle-ready.json') {
    throw new Error('Run-owned HTTP lifecycle channel does not match this run.');
  }
  const stat = lstatSync(directory);
  if (stat.isSymbolicLink() || !stat.isDirectory() || (stat.mode & 0o777) !== 0o700
    || (typeof process.getuid === 'function' && process.getuid() !== stat.uid)
    || realpathSync(directory) !== directory) {
    throw new Error('Run-owned HTTP lifecycle directory failed verification.');
  }
  return { runId, directory, lifecycleFile, hookReadyFile };
}

function writePrivateEvent(path, directory, event) {
  appendFileSync(path, `${JSON.stringify(event)}\n`, { encoding: 'utf8', mode: 0o600 });
  chmodSync(path, 0o600);
  const stat = lstatSync(path);
  if (stat.isSymbolicLink() || !stat.isFile() || (stat.mode & 0o777) !== 0o600
    || (typeof process.getuid === 'function' && process.getuid() !== stat.uid)
    || dirname(realpathSync(path)) !== directory) {
    throw new Error('Run-owned HTTP lifecycle event file failed verification.');
  }
}

function installFromRunEnvironment() {
  const paths = privateRunPaths();
  installHttpLifecycleAudit(http.Server.prototype, {
    runId: paths.runId,
    monotonicNs: () => process.hrtime.bigint().toString(),
    writeEvent: (event) => writePrivateEvent(paths.lifecycleFile, paths.directory, event),
  });
  writeFileSync(paths.hookReadyFile, `${JSON.stringify({ runId: paths.runId, installed: true })}\n`, {
    encoding: 'utf8', flag: 'wx', mode: 0o600,
  });
  chmodSync(paths.hookReadyFile, 0o600);
  const stat = lstatSync(paths.hookReadyFile);
  if (stat.isSymbolicLink() || !stat.isFile() || (stat.mode & 0o777) !== 0o600
    || (typeof process.getuid === 'function' && process.getuid() !== stat.uid)
    || dirname(realpathSync(paths.hookReadyFile)) !== paths.directory) {
    throw new Error('Run-owned HTTP lifecycle readiness file failed verification.');
  }
}

if (process.env.LUMINO_TEST_HTTP_LIFECYCLE_FILE) installFromRunEnvironment();

module.exports = {
  sanitizeRequestMetadata,
  routeResponseMetadata,
  createSanitizedRequestAuditMiddleware,
  installHttpLifecycleAudit,
};
