'use strict';

const RUN_ID_PATTERN = /^[a-f0-9]{32}$/;
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const STAGES = new Set([
  'request_context_middleware', 'jwt_auth_guard', 'rate_limit_guard', 'validation_pipe',
  'auth_controller_mobile_login', 'auth_service_authenticate', 'db_user_find_unique',
  'db_user_update', 'db_refresh_session_create', 'db_audit_log_create', 'http_exception_filter',
]);
const OUTCOMES = new Set(['entered', 'completed', 'exception']);
const EXCEPTION_CLASSES = new Set([
  'BadRequestException', 'UnauthorizedException', 'ForbiddenException', 'NotFoundException',
  'TooManyRequestsException', 'HttpException', 'Error',
]);
const STATUSES = new Set([400, 401, 403, 404, 429, 500, 503]);
const FAILURE_METADATA = Symbol.for('lumino.test.httpLifecycleHook.failureMetadata');

function sanitizeEvent(event, runId) {
  if (!RUN_ID_PATTERN.test(runId ?? '') || !event || event.runId !== runId
    || !UUID_PATTERN.test(event.correlationId ?? '') || !STAGES.has(event.stage)
    || !OUTCOMES.has(event.outcome)) return null;
  const safe = {
    runId,
    correlationId: event.correlationId.toLowerCase(),
    stage: event.stage,
    outcome: event.outcome,
  };
  if (event.outcome === 'exception') {
    safe.exceptionClass = EXCEPTION_CLASSES.has(event.exceptionClass) ? event.exceptionClass : 'Error';
    safe.status = STATUSES.has(event.status) ? event.status : null;
  }
  return safe;
}

function createAuthPipelineTrace({ runId, storage, writeEvent, metadataApi }) {
  if (!RUN_ID_PATTERN.test(runId ?? '') || typeof storage?.run !== 'function'
    || typeof storage?.getStore !== 'function' || typeof writeEvent !== 'function'
    || typeof metadataApi?.getMetadataKeys !== 'function'
    || typeof metadataApi?.getMetadata !== 'function'
    || typeof metadataApi?.defineMetadata !== 'function') {
    throw new TypeError('Invalid test-only Auth pipeline trace dependencies.');
  }

  function record(stage, outcome, error) {
    try {
      const correlationId = storage.getStore()?.correlationId;
      if (!UUID_PATTERN.test(correlationId ?? '')) return;
      const exceptionClass = typeof error?.name === 'string' ? error.name : 'Error';
      const status = typeof error?.getStatus === 'function' ? error.getStatus() : null;
      const event = sanitizeEvent({ runId, correlationId, stage, outcome, exceptionClass, status }, runId);
      if (event) {
        writeEvent(event);
        if (stage === 'http_exception_filter' && outcome === 'exception') {
          const request = storage.getStore()?.request;
          if (request && event.exceptionClass) {
            Object.defineProperty(request, FAILURE_METADATA, {
              value: { exceptionClass: event.exceptionClass, status: event.status },
              configurable: true,
            });
          }
        }
      }
    } catch {
      // Diagnostics must never change request behavior.
    }
  }

  function wrap(target, methodName, stage, exceptionArgumentIndex = -1) {
    if (!target || typeof target[methodName] !== 'function' || !STAGES.has(stage)) {
      throw new TypeError('Invalid test-only Auth pipeline trace target.');
    }
    const original = target[methodName];
    const wrapped = function (...args) {
      record(stage, 'entered');
      if (Number.isInteger(exceptionArgumentIndex) && exceptionArgumentIndex >= 0
        && args[exceptionArgumentIndex] instanceof Error) {
        record(stage, 'exception', args[exceptionArgumentIndex]);
      }
      let result;
      try {
        result = original.apply(this, args);
      } catch (error) {
        record(stage, 'exception', error);
        throw error;
      }
      if (result && typeof result.then === 'function') {
        result.then(() => record(stage, 'completed'), (error) => record(stage, 'exception', error));
      } else {
        record(stage, 'completed');
      }
      return result;
    };
    for (const key of metadataApi.getMetadataKeys(original)) {
      metadataApi.defineMetadata(key, metadataApi.getMetadata(key, original), wrapped);
    }
    target[methodName] = wrapped;
    return () => { target[methodName] = original; };
  }

  function requestContextMiddleware(request, _response, next) {
    const rawCorrelationId = request?.headers?.['x-correlation-id'];
    const correlationId = typeof rawCorrelationId === 'string' && UUID_PATTERN.test(rawCorrelationId)
      ? rawCorrelationId.toLowerCase() : undefined;
    storage.run(correlationId ? { correlationId, request } : undefined, () => {
      record('request_context_middleware', 'entered');
      try {
        next();
        record('request_context_middleware', 'completed');
      } catch (error) {
        record('request_context_middleware', 'exception', error);
        throw error;
      }
    });
  }

  function around(stage, operation) {
    if (!STAGES.has(stage) || typeof operation !== 'function') throw new TypeError('Invalid traced operation.');
    record(stage, 'entered');
    let result;
    try {
      result = operation();
    } catch (error) {
      record(stage, 'exception', error);
      throw error;
    }
    if (result && typeof result.then === 'function') {
      result.then(() => record(stage, 'completed'), (error) => record(stage, 'exception', error));
    } else {
      record(stage, 'completed');
    }
    return result;
  }

  return { requestContextMiddleware, wrap, around };
}

module.exports = { createAuthPipelineTrace, sanitizeEvent };
