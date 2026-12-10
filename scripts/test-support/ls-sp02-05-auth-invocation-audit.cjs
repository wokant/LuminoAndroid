'use strict';

const RUN_ID_PATTERN = /^[a-f0-9]{32}$/;
const CORRELATION_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const COMPONENTS = new Set(['auth_controller_mobile_login', 'auth_service_authenticate']);
const STATUSES = new Set([400, 401, 403, 404, 409, 429, 500, 503]);
const EXCEPTION_CLASSES = new Set([
  'BadRequestException', 'UnauthorizedException', 'ForbiddenException', 'NotFoundException',
  'ConflictException', 'TooManyRequestsException', 'HttpException', 'Error',
]);

function sanitizeInvocationEvent(event, runId) {
  if (!RUN_ID_PATTERN.test(runId ?? '') || !event || event.runId !== runId
    || !CORRELATION_PATTERN.test(event.correlationId ?? '')
    || !COMPONENTS.has(event.component)
    || !['entered', 'returned', 'exception'].includes(event.outcome)) return null;

  const sanitized = {
    runId,
    correlationId: event.correlationId.toLowerCase(),
    component: event.component,
    outcome: event.outcome,
  };
  if (event.outcome === 'exception') {
    sanitized.exceptionClass = EXCEPTION_CLASSES.has(event.exceptionClass) ? event.exceptionClass : 'Exception';
    sanitized.status = STATUSES.has(event.status) ? event.status : null;
  }
  return sanitized;
}

function createAuthInvocationAudit({ runId, storage, writeEvent, metadataApi }) {
  if (!RUN_ID_PATTERN.test(runId ?? '') || !storage || typeof storage.run !== 'function'
    || typeof storage.getStore !== 'function' || typeof writeEvent !== 'function'
    || !metadataApi || typeof metadataApi.getMetadataKeys !== 'function'
    || typeof metadataApi.getMetadata !== 'function' || typeof metadataApi.defineMetadata !== 'function') {
    throw new TypeError('Invalid auth invocation audit dependencies.');
  }

  const record = (component, outcome, error) => {
    try {
      const context = storage.getStore();
      if (!CORRELATION_PATTERN.test(context?.correlationId ?? '')) return;
      const exceptionName = typeof error?.name === 'string' ? error.name : 'Exception';
      const status = typeof error?.getStatus === 'function' ? error.getStatus() : null;
      const event = sanitizeInvocationEvent({
        runId,
        correlationId: context.correlationId,
        component,
        outcome,
        exceptionClass: exceptionName,
        status,
      }, runId);
      if (event) writeEvent(event);
    } catch {
      // Test-only audit must never change the request outcome.
    }
  };

  return {
    requestContextMiddleware(request, _response, next) {
      const correlationId = request?.headers?.['x-correlation-id'];
      const context = typeof correlationId === 'string' && CORRELATION_PATTERN.test(correlationId)
        ? { correlationId: correlationId.toLowerCase() }
        : undefined;
      let nextCalled = false;
      try {
        storage.run(context, () => {
          nextCalled = true;
          next();
        });
      } catch (error) {
        if (nextCalled) throw error;
        next();
      }
    },
    wrapMethod(target, methodName, component) {
      if (!target || typeof methodName !== 'string' || !COMPONENTS.has(component)
        || typeof target[methodName] !== 'function') throw new TypeError('Invalid auth method instrumentation target.');
      const original = target[methodName];
      const wrapped = function (...args) {
        record(component, 'entered');
        let result;
        try {
          result = original.apply(this, args);
        } catch (error) {
          record(component, 'exception', error);
          throw error;
        }
        if (result && typeof result.then === 'function') {
          result.then(
            () => record(component, 'returned'),
            (error) => record(component, 'exception', error),
          );
        } else {
          record(component, 'returned');
        }
        return result;
      };
      for (const key of metadataApi.getMetadataKeys(original)) {
        metadataApi.defineMetadata(key, metadataApi.getMetadata(key, original), wrapped);
      }
      target[methodName] = wrapped;
      return () => { target[methodName] = original; };
    },
  };
}

module.exports = { createAuthInvocationAudit, sanitizeInvocationEvent };
