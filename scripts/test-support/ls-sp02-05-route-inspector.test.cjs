'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const {
  inspectRouteStack,
  inspectAuthControllerMetadata,
  serializeRouteRegistration,
} = require('./ls-sp02-05-route-inspector.cjs');

const runId = 'd868875f0b00d8db0f64a68d247c1c70';
const backendCodeHash = '1774661920358f1c4ae385a74c02484e4094eeada95c6e978a9b6b2b10a46253';

test('finds exact GET and POST routes in the Express 5 router stack', () => {
  const app = { router: { stack: [
    { route: { path: '/api/v1/auth/me', methods: { get: true } } },
    { route: { path: '/api/v1/auth/mobile/login', methods: { post: true } } },
  ] } };
  assert.deepEqual(inspectRouteStack(app), { authMe: true, mobileLogin: true });
});

test('inspects nested stacks, route path arrays, and rejects wrong methods/paths', () => {
  const app = { router: { stack: [{ handle: { stack: [
    { route: { path: ['/api/v1/auth/me', '/other'], methods: { get: true } } },
    { route: { path: '/api/v1/auth/mobile/login', methods: { get: true } } },
    { route: { path: '/api/v1/auth/login', methods: { post: true } } },
  ] } }] } };
  assert.deepEqual(inspectRouteStack(app), { authMe: true, mobileLogin: false });
});

test('validates AuthController decorator metadata without exposing raw metadata', () => {
  const metadata = inspectAuthControllerMetadata({
    controller: { path: 'auth' },
    mobileLogin: { path: 'mobile/login', method: 1 },
    authMe: { path: 'me', method: 0 },
  }, { postMethod: 1, getMethod: 0 });
  assert.deepEqual(metadata, { controllerMatches: true, mobileLoginMatches: true, authMeMatches: true });
  assert.deepEqual(inspectAuthControllerMetadata({
    controller: { path: 'wrong' }, mobileLogin: { path: 'mobile/login', method: 0 }, authMe: { path: 'me', method: 1 },
  }, { postMethod: 1, getMethod: 0 }), {
    controllerMatches: false, mobileLoginMatches: false, authMeMatches: false,
  });
});

test('serializes only run identity, hash, and route/metadata flags', () => {
  const evidence = serializeRouteRegistration({
    runId, backendCodeHash,
    routes: { authMe: true, mobileLogin: false },
    metadata: { controllerMatches: true, mobileLoginMatches: true, authMeMatches: true },
  });
  assert.deepEqual(evidence, {
    schemaVersion: 1, runId, backendCodeHash,
    authMeRouteRegistered: true, mobileLoginRouteRegistered: false,
    authControllerMetadataValid: true,
  });
  assert.equal(JSON.stringify(evidence).includes('/api/v1'), false);
  assert.throws(() => serializeRouteRegistration({ runId, backendCodeHash, routes: { authMe: true }, metadata: {} }), TypeError);
});
