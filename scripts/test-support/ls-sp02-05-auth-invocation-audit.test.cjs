'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { AsyncLocalStorage } = require('node:async_hooks');
const { createAuthInvocationAudit, sanitizeInvocationEvent } = require('./ls-sp02-05-auth-invocation-audit.cjs');

const runId = 'eea1594dd3e086c536527c59b16fcd48';
const correlationId = '161ccbeb-c91a-41a7-8811-751724b67e7a';

function metadataApi() {
  const metadata = new WeakMap();
  return {
    getMetadataKeys(target) { return [...(metadata.get(target)?.keys() ?? [])]; },
    getMetadata(key, target) { return metadata.get(target)?.get(key); },
    defineMetadata(key, value, target) {
      const values = metadata.get(target) ?? new Map();
      values.set(key, value);
      metadata.set(target, values);
    },
  };
}

test('correlates method entry and return without recording args or results', async () => {
  const events = [];
  const storage = new AsyncLocalStorage();
  const audit = createAuthInvocationAudit({ runId, storage, writeEvent: (event) => events.push(event), metadataApi: metadataApi() });
  const secret = 'synthetic-secret-must-not-appear';
  const target = { async invoke(_input) { return { credential: secret }; } };
  audit.wrapMethod(target, 'invoke', 'auth_controller_mobile_login');
  const request = { headers: { 'x-correlation-id': correlationId } };
  let nextCalled = false;
  audit.requestContextMiddleware(request, {}, () => { nextCalled = true; });
  const result = await storage.run({ correlationId }, () => target.invoke({ credential: secret }));
  await Promise.resolve();

  assert.equal(nextCalled, true);
  assert.equal(result.credential, secret);
  assert.deepEqual(events.map(({ outcome }) => outcome), ['entered', 'returned']);
  assert.ok(events.every((event) => event.correlationId === correlationId));
  assert.equal(JSON.stringify(events).includes(secret), false);
  assert.ok(events.every((event) => Object.keys(event).sort().join(',') === 'component,correlationId,outcome,runId'));
});

test('records only allowlisted exception class and status, preserving rejection', async () => {
  const events = [];
  const storage = new AsyncLocalStorage();
  const audit = createAuthInvocationAudit({ runId, storage, writeEvent: (event) => events.push(event), metadataApi: metadataApi() });
  const originalError = Object.assign(new Error('sensitive body and password value'), {
    name: 'NotFoundException', getStatus: () => 404,
  });
  const originalPromise = Promise.reject(originalError);
  const target = { invoke() { return originalPromise; } };
  audit.wrapMethod(target, 'invoke', 'auth_service_authenticate');
  const resultPromise = storage.run({ correlationId }, () => target.invoke());
  assert.equal(resultPromise, originalPromise);
  await assert.rejects(resultPromise, (error) => error === originalError);
  await Promise.resolve();

  assert.equal(events[0].outcome, 'entered');
  assert.deepEqual(events[1], {
    runId, correlationId, component: 'auth_service_authenticate', outcome: 'exception',
    exceptionClass: 'NotFoundException', status: 404,
  });
  assert.equal(JSON.stringify(events).includes('sensitive'), false);
  assert.equal(JSON.stringify(events).includes('password'), false);
});

test('sanitizer rejects uncorrelated or non-allowlisted event data', () => {
  assert.equal(sanitizeInvocationEvent({
    runId, correlationId: 'bad', component: 'auth_service_authenticate', outcome: 'entered',
  }, runId), null);
  assert.equal(sanitizeInvocationEvent({
    runId, correlationId, component: 'arbitrary', outcome: 'entered', message: 'secret',
  }, runId), null);
  const unknown = sanitizeInvocationEvent({
    runId, correlationId, component: 'auth_service_authenticate', outcome: 'exception',
    exceptionClass: 'CredentialFailure', status: 418, message: 'secret',
  }, runId);
  assert.deepEqual(unknown, {
    runId, correlationId, component: 'auth_service_authenticate', outcome: 'exception',
    exceptionClass: 'Exception', status: null,
  });
});

test('copies handler metadata to the wrapped function without changing invocation result', async () => {
  const metadata = metadataApi();
  const events = [];
  const storage = new AsyncLocalStorage();
  const audit = createAuthInvocationAudit({ runId, storage, writeEvent: (event) => events.push(event), metadataApi: metadata });
  const target = { mobileLogin() { return Promise.resolve('unchanged-result'); } };
  metadata.defineMetadata('path', 'mobile/login', target.mobileLogin);
  metadata.defineMetadata('isPublic', true, target.mobileLogin);
  const original = target.mobileLogin;
  audit.wrapMethod(target, 'mobileLogin', 'auth_controller_mobile_login');

  assert.notEqual(target.mobileLogin, original);
  assert.equal(metadata.getMetadata('path', target.mobileLogin), 'mobile/login');
  assert.equal(metadata.getMetadata('isPublic', target.mobileLogin), true);
  assert.equal(await storage.run({ correlationId }, () => target.mobileLogin()), 'unchanged-result');
});
