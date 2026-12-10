'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { EventEmitter } = require('node:events');
const {
  sanitizeRequestMetadata,
  routeResponseMetadata,
  createSanitizedRequestAuditMiddleware,
  installHttpLifecycleAudit,
} = require('./ls-sp02-05-http-lifecycle-hook.cjs');

const runId = 'd6df155541faeb957afc2a39815cbe7a';
const correlationId = '4f4482bc-72da-4948-a6b1-1124fc047235';

test('sanitizes allowlisted request metadata and strips query data', () => {
  const result = sanitizeRequestMetadata({
    method: 'get',
    url: '/api/v1/auth/me?private=value',
    httpVersion: '1.1',
    headers: {
      host: '127.0.0.1:3215',
      'x-correlation-id': correlationId,
      authorization: 'not-copied',
      cookie: 'private-cookie',
      'x-api-version': 'private-version',
      accept: 'application/json',
      'content-type': 'application/json; charset=utf-8',
      'content-length': '123',
    },
  }, runId);
  assert.deepEqual(result, {
    runId, correlationId, method: 'GET', path: '/api/v1/auth/me',
    rawPathMatchesExpected: true, queryPresent: true, encodedPathPresent: false, trailingSlash: false,
    hostCategory: 'loopback', httpVersion: '1.1', contentTypeCategory: 'application_json',
    contentTypeCharsetCategory: 'utf8', contentLengthPresent: true,
    transferEncodingCategory: 'missing', acceptCategory: 'json',
    authorizationPresent: true, cookiePresent: true, apiVersionPresent: true,
  });
  assert.equal(JSON.stringify(result).includes('private'), false);
  assert.equal(JSON.stringify(result).includes('not-copied'), false);
  assert.equal(JSON.stringify(result).includes('private-cookie'), false);
  assert.equal(JSON.stringify(result).includes('123'), false);
  assert.equal(JSON.stringify(result).includes('utf-8'), false);
});

test('classifies emulator gateway and path variants without retaining raw path or headers', () => {
  const result = sanitizeRequestMetadata({
    method: 'post', url: '/api/v1/auth/mobile/%6cogin/?ignored=secret', httpVersion: '1.1',
    headers: {
      host: '10.0.2.2:3215', 'x-correlation-id': correlationId,
      'content-type': 'application/json; charset="utf-8"',
      'transfer-encoding': 'chunked', accept: '*/*',
    },
  }, runId);
  assert.deepEqual(result, {
    runId, correlationId, method: 'POST', path: '/api/v1/auth/mobile/login',
    rawPathMatchesExpected: false, queryPresent: true, encodedPathPresent: true, trailingSlash: true,
    hostCategory: 'emulatorGateway', httpVersion: '1.1', contentTypeCategory: 'application_json',
    contentTypeCharsetCategory: 'utf8', contentLengthPresent: false,
    transferEncodingCategory: 'chunked', acceptCategory: 'wildcard',
    authorizationPresent: false, cookiePresent: false, apiVersionPresent: false,
  });
  assert.equal(JSON.stringify(result).includes('ignored'), false);
  assert.equal(JSON.stringify(result).includes('10.0.2.2'), false);
});

test('rejects malformed, uncorrelated, and non-allowlisted requests', () => {
  assert.equal(sanitizeRequestMetadata({ method: 'GET', url: '/api/v1/auth/me', headers: {} }, runId), null);
  assert.equal(sanitizeRequestMetadata({ method: 'GET', url: '/api/v1/other', headers: { 'x-correlation-id': correlationId } }, runId), null);
  assert.equal(sanitizeRequestMetadata({ method: 'GET', url: '/api/v1/auth/me', headers: { 'x-correlation-id': correlationId } }, 'bad'), null);
});

test('records request_received and response_finished with sanitized metadata only', () => {
  class FakeServer extends EventEmitter {}
  const captured = [];
  let tick = 0;
  installHttpLifecycleAudit(FakeServer.prototype, {
    runId,
    monotonicNs: () => String(++tick),
    writeEvent: (event) => captured.push(event),
  });
  const server = new FakeServer();
  const response = new EventEmitter();
  response.statusCode = 401;
  const request = {
    method: 'GET', url: '/api/v1/auth/me?x=redacted', httpVersion: '1.1',
    headers: {
      host: '127.0.0.1:3215', 'x-correlation-id': correlationId,
      authorization: 'redacted', cookie: 'redacted', accept: '*/*',
    },
    baseUrl: '/api/v1/auth', route: { path: 'me', methods: { get: true } },
  };
  server.emit('request', request, response);
  response.emit('finish');
  assert.deepEqual(captured.map((event) => event.event), ['request_received', 'response_finished']);
  assert.deepEqual(captured.map((event) => event.monotonicNs), ['1', '2']);
  assert.equal(captured[1].status, 401);
  assert.equal(captured[1].routeMatched, true);
  assert.equal(captured[1].matchedRouteIsMobileLogin, false);
  assert.equal(captured[1].exceptionClass, null);
  assert.equal(JSON.stringify(captured).includes('redacted'), false);
});

test('assigns a synthetic correlation id to app requests that do not send one', () => {
  class FakeServer extends EventEmitter {}
  const captured = [];
  let tick = 0;
  installHttpLifecycleAudit(FakeServer.prototype, {
    runId,
    monotonicNs: () => String(++tick),
    writeEvent: (event) => captured.push(event),
  });
  const server = new FakeServer();
  const response = new EventEmitter();
  response.statusCode = 200;
  const request = {
    method: 'GET', url: '/api/v1/student-portal/subjects', httpVersion: '1.1',
    headers: { host: '127.0.0.1:3216', accept: 'application/json' },
  };
  server.emit('request', request, response);
  response.emit('finish');
  const assigned = request.headers['x-correlation-id'];
  assert.match(assigned, /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i);
  assert.deepEqual(captured.map((event) => event.correlationId), [assigned, assigned]);
  assert.deepEqual(captured.map((event) => event.event), ['request_received', 'response_finished']);
  assert.equal(captured[1].status, 200);
});

test('audit middleware always continues routing and audits only correlated allowlisted requests', () => {
  const auditEvents = [];
  const middleware = createSanitizedRequestAuditMiddleware({ runId, writeEvent: (event) => auditEvents.push(event) });
  const makeResponse = () => {
    const response = new EventEmitter();
    response.statusCode = 401;
    return response;
  };
  for (const request of [
    { method: 'GET', url: '/api/v1/auth/me', headers: { 'x-correlation-id': correlationId } },
    { method: 'GET', url: '/api/v1/auth/me?x=secret', headers: {} },
    { method: 'GET', url: '/api/v1/not-allowlisted', headers: { 'x-correlation-id': correlationId } },
    { method: 'GET', url: '/api/v1/auth/me', headers: { 'x-correlation-id': 'invalid' } },
  ]) {
    const response = makeResponse();
    let nextCount = 0;
    middleware(request, response, () => { nextCount += 1; });
    assert.equal(nextCount, 1);
    response.emit('finish');
  }
  assert.equal(auditEvents.length, 1);
  assert.deepEqual(auditEvents[0], {
    runId, correlationId, method: 'GET', path: '/api/v1/auth/me',
    rawPathMatchesExpected: true, queryPresent: false, encodedPathPresent: false, trailingSlash: false,
    hostCategory: 'other', httpVersion: 'other', contentTypeCategory: 'missing',
    contentTypeCharsetCategory: 'missing', contentLengthPresent: false,
    transferEncodingCategory: 'missing', acceptCategory: 'missing',
    authorizationPresent: false, cookiePresent: false, apiVersionPresent: false,
    status: 401, routeMatched: false, matchedRouteIsMobileLogin: false,
    exceptionClass: null, exceptionStatus: null,
  });
});

test('identifies only the mobile login route and allowlisted exception metadata', () => {
  const request = {
    method: 'POST', baseUrl: '/api/v1/auth',
    route: { path: 'mobile/login', methods: { post: true } },
  };
  assert.deepEqual(routeResponseMetadata(request), {
    routeMatched: true, matchedRouteIsMobileLogin: true, exceptionClass: null, exceptionStatus: null,
  });
  Object.defineProperty(request, Symbol.for('lumino.test.httpLifecycleHook.failureMetadata'), {
    value: { exceptionClass: 'NotFoundException', status: 404 }, configurable: true,
  });
  assert.deepEqual(routeResponseMetadata(request), {
    routeMatched: true, matchedRouteIsMobileLogin: true,
    exceptionClass: 'NotFoundException', exceptionStatus: 404,
  });
  Object.defineProperty(request, Symbol.for('lumino.test.httpLifecycleHook.failureMetadata'), {
    value: { exceptionClass: 'SensitiveError', status: 418, message: 'secret' }, configurable: true,
  });
  assert.deepEqual(routeResponseMetadata(request), {
    routeMatched: true, matchedRouteIsMobileLogin: true, exceptionClass: null, exceptionStatus: null,
  });
});

test('audit writer failure does not prevent routing continuation', () => {
  const middleware = createSanitizedRequestAuditMiddleware({ runId, writeEvent: () => { throw new Error('ignored'); } });
  const response = new EventEmitter();
  response.statusCode = 401;
  let nextCount = 0;
  middleware({ method: 'GET', url: '/api/v1/auth/me', headers: { 'x-correlation-id': correlationId } }, response,
    () => { nextCount += 1; });
  response.emit('finish');
  assert.equal(nextCount, 1);
});
