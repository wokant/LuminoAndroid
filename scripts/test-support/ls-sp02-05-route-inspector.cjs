'use strict';

const RUN_ID_PATTERN = /^[a-f0-9]{32}$/;
const HASH_PATTERN = /^[a-f0-9]{64}$/;
const EXPECTED_AUTH_ME = '/api/v1/auth/me';
const EXPECTED_MOBILE_LOGIN = '/api/v1/auth/mobile/login';

function pathMatches(pathValue, expectedPath) {
  if (Array.isArray(pathValue)) return pathValue.some((value) => pathMatches(value, expectedPath));
  return typeof pathValue === 'string' && pathValue.replace(/\/$/, '') === expectedPath;
}

function methodMatches(methods, expectedMethod) {
  if (Array.isArray(methods)) return methods.some((method) => String(method).toLowerCase() === expectedMethod);
  if (typeof methods === 'string') return methods.toLowerCase() === expectedMethod;
  return Boolean(methods && typeof methods === 'object' && methods[expectedMethod] === true);
}

function inspectRouteStack(application) {
  const found = { authMe: false, mobileLogin: false };
  const pending = [
    application?.router?.stack,
    application?._router?.stack,
    application?.stack,
  ].filter(Array.isArray);
  const visited = new Set();
  while (pending.length > 0 && !(found.authMe && found.mobileLogin)) {
    const stack = pending.pop();
    if (!stack || visited.has(stack)) continue;
    visited.add(stack);
    for (const layer of stack) {
      const route = layer?.route;
      if (route) {
        if (pathMatches(route.path, EXPECTED_AUTH_ME) && methodMatches(route.methods, 'get')) found.authMe = true;
        if (pathMatches(route.path, EXPECTED_MOBILE_LOGIN) && methodMatches(route.methods, 'post')) found.mobileLogin = true;
      }
      if (Array.isArray(layer?.handle?.stack)) pending.push(layer.handle.stack);
      if (Array.isArray(layer?.router?.stack)) pending.push(layer.router.stack);
      if (Array.isArray(layer?.stack)) pending.push(layer.stack);
    }
  }
  return found;
}

function inspectAuthControllerMetadata(metadata, { getMethod, postMethod }) {
  const controller = metadata?.controller;
  const login = metadata?.mobileLogin;
  const authMe = metadata?.authMe;
  return {
    controllerMatches: controller?.path === 'auth',
    mobileLoginMatches: login?.path === 'mobile/login' && login.method === postMethod,
    authMeMatches: authMe?.path === 'me' && authMe.method === getMethod,
  };
}

function serializeRouteRegistration({ runId, backendCodeHash, routes, metadata }) {
  if (!RUN_ID_PATTERN.test(runId ?? '') || !HASH_PATTERN.test(backendCodeHash ?? '')
    || !routes || typeof routes.authMe !== 'boolean' || typeof routes.mobileLogin !== 'boolean'
    || !metadata || typeof metadata.controllerMatches !== 'boolean'
    || typeof metadata.mobileLoginMatches !== 'boolean' || typeof metadata.authMeMatches !== 'boolean') {
    throw new TypeError('Invalid sanitized route registration evidence.');
  }
  return {
    schemaVersion: 1,
    runId,
    backendCodeHash,
    authMeRouteRegistered: routes.authMe,
    mobileLoginRouteRegistered: routes.mobileLogin,
    authControllerMetadataValid: metadata.controllerMatches && metadata.mobileLoginMatches && metadata.authMeMatches,
  };
}

module.exports = { inspectRouteStack, inspectAuthControllerMetadata, serializeRouteRegistration };
