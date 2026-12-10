import { createRequire } from 'node:module';
import { createHash } from 'node:crypto';
import { AsyncLocalStorage } from 'node:async_hooks';
import { appendFileSync, chmodSync, lstatSync, realpathSync, writeFileSync } from 'node:fs';
import { basename, dirname, join, resolve } from 'node:path';

const backendRoot = process.env.LUMINO_BACKEND_ROOT;
const readyFile = process.env.LUMINO_TEST_READY_FILE;
const diagnosticFile = process.env.LUMINO_TEST_DIAGNOSTIC_FILE;
const httpAuditFile = process.env.LUMINO_TEST_HTTP_AUDIT_FILE;
const routeRegistrationFile = process.env.LUMINO_TEST_ROUTE_REGISTRATION_FILE;
const authInvocationFile = process.env.LUMINO_TEST_AUTH_INVOCATION_FILE;
const authPipelineTraceFile = process.env.LUMINO_TEST_AUTH_PIPELINE_TRACE_FILE;
const backendCodeHash = process.env.LUMINO_TEST_BACKEND_CODE_HASH;
const runId = process.env.LUMINO_TEST_RUN_ID;
let stage = 'ENVIRONMENT';
let auditEventCount = 0;

function ownedByCurrentProcess(uid: number): boolean {
  return typeof process.getuid === 'function' && process.getuid() === uid;
}

function validateEvidenceChannel(): void {
  if (!backendRoot || !readyFile || !diagnosticFile || !httpAuditFile || !routeRegistrationFile
    || !authInvocationFile || !authPipelineTraceFile || !backendCodeHash
    || !/^[a-f0-9]{64}$/.test(backendCodeHash) || !runId || !/^[a-f0-9]{32}$/.test(runId)) {
    throw new Error('The isolated Schedule diagnostic channel is incomplete.');
  }
  const evidenceDirectory = dirname(readyFile);
  if (resolve(evidenceDirectory) !== evidenceDirectory || basename(evidenceDirectory) !== runId
    || dirname(diagnosticFile) !== evidenceDirectory || basename(diagnosticFile) !== 'backend-bootstrap-diagnostic.json') {
    throw new Error('The isolated Schedule diagnostic channel does not match this run.');
  }
  if (dirname(httpAuditFile) !== evidenceDirectory || basename(httpAuditFile) !== 'backend-http-audit.jsonl') {
    throw new Error('The isolated Backend HTTP audit channel does not match this run.');
  }
  if (dirname(routeRegistrationFile) !== evidenceDirectory || basename(routeRegistrationFile) !== 'backend-route-registration.json') {
    throw new Error('The isolated Backend route-registration channel does not match this run.');
  }
  if (dirname(authInvocationFile) !== evidenceDirectory || basename(authInvocationFile) !== 'backend-auth-invocations.jsonl') {
    throw new Error('The isolated Auth invocation channel does not match this run.');
  }
  if (dirname(authPipelineTraceFile) !== evidenceDirectory || basename(authPipelineTraceFile) !== 'backend-auth-pipeline-trace.jsonl') {
    throw new Error('The isolated Auth pipeline trace channel does not match this run.');
  }
  const stat = lstatSync(evidenceDirectory);
  if (stat.isSymbolicLink() || !stat.isDirectory() || !ownedByCurrentProcess(stat.uid)
    || (stat.mode & 0o777) !== 0o700 || realpathSync(evidenceDirectory) !== evidenceDirectory) {
    throw new Error('The isolated Schedule diagnostic directory failed verification.');
  }
}

type SanitizedAuditEvent = {
  runId: string;
  correlationId: string;
  method: string;
  path: string;
  status: number | null;
};
const { createSanitizedRequestAuditMiddleware } = require('./ls-sp02-05-http-lifecycle-hook.cjs') as {
  createSanitizedRequestAuditMiddleware(input: {
    runId: string;
    writeEvent: (event: SanitizedAuditEvent) => void;
  }): (request: unknown, response: unknown, next: () => void) => void;
};
const { inspectRouteStack, inspectAuthControllerMetadata, serializeRouteRegistration } = require('./ls-sp02-05-route-inspector.cjs') as {
  inspectRouteStack(application: unknown): { authMe: boolean; mobileLogin: boolean };
  inspectAuthControllerMetadata(metadata: unknown, methods: { getMethod: number; postMethod: number }): {
    controllerMatches: boolean; mobileLoginMatches: boolean; authMeMatches: boolean;
  };
  serializeRouteRegistration(input: {
    runId: string; backendCodeHash: string;
    routes: { authMe: boolean; mobileLogin: boolean };
    metadata: { controllerMatches: boolean; mobileLoginMatches: boolean; authMeMatches: boolean };
  }): {
    schemaVersion: number; runId: string; backendCodeHash: string;
    authMeRouteRegistered: boolean; mobileLoginRouteRegistered: boolean; authControllerMetadataValid: boolean;
  };
};
type AuthInvocationEvent = {
  runId: string;
  correlationId: string;
  component: 'auth_controller_mobile_login' | 'auth_service_authenticate';
  outcome: 'entered' | 'returned' | 'exception';
  exceptionClass?: string;
  status?: number | null;
};
type AuthPipelineTraceEvent = {
  runId: string;
  correlationId: string;
  stage: string;
  outcome: string;
  exceptionClass?: string;
  status?: number | null;
};
type ScheduleFaultRequest = {
  headers?: Record<string, string | string[] | undefined>;
  method?: string;
  path?: string;
};
type ScheduleFaultResponse = {
  status(code: number): ScheduleFaultResponse;
  end(): void;
};
type ScheduleFaultNext = (...args: unknown[]) => void;
const runtimeMetadataApi = Reflect as typeof Reflect & {
  getMetadata(metadataKey: string | symbol, target: object): unknown;
  getMetadataKeys(target: object): Array<string | symbol>;
  defineMetadata(metadataKey: string | symbol, metadataValue: unknown, target: object): void;
};
const { createAuthInvocationAudit } = require('./ls-sp02-05-auth-invocation-audit.cjs') as {
  createAuthInvocationAudit(input: {
    runId: string;
    storage: AsyncLocalStorage<{ correlationId: string } | undefined>;
    writeEvent: (event: AuthInvocationEvent) => void;
    metadataApi: typeof runtimeMetadataApi;
  }): {
    requestContextMiddleware: (request: unknown, response: unknown, next: () => void) => void;
    wrapMethod: (target: Record<string, unknown>, methodName: string, component: AuthInvocationEvent['component']) => () => void;
  };
};
type AuthInvocationAudit = {
  requestContextMiddleware: (request: unknown, response: unknown, next: () => void) => void;
  wrapMethod: (target: Record<string, unknown>, methodName: string, component: AuthInvocationEvent['component']) => () => void;
};
let authInvocationAudit: AuthInvocationAudit | undefined;
let authPipelineTrace: {
  requestContextMiddleware: (request: unknown, response: unknown, next: () => void) => void;
  wrap: (target: Record<string, unknown>, methodName: string, stage: string, exceptionArgumentIndex?: number) => () => void;
  around: <T>(stage: string, operation: () => T) => T;
} | undefined;
let traceEventCount = 0;

function persistSanitizedHttpAuditEvent(event: SanitizedAuditEvent): void {
  if (event.runId !== runId || !/^[a-f0-9]{8}-[a-f0-9-]{27}$/i.test(event.correlationId)
    || auditEventCount >= 100) return;
  const audit = {
    runId,
    backendCodeHash,
    correlationId: event.correlationId,
    method: event.method,
    path: event.path,
    status: event.status,
  };
  appendFileSync(httpAuditFile!, `${JSON.stringify(audit)}\n`, { encoding: 'utf8', mode: 0o600 });
  chmodSync(httpAuditFile!, 0o600);
  const written = lstatSync(httpAuditFile!);
  if (written.isSymbolicLink() || !written.isFile() || !ownedByCurrentProcess(written.uid)
    || (written.mode & 0o777) !== 0o600 || realpathSync(httpAuditFile!) !== httpAuditFile) return;
  auditEventCount += 1;
}

function persistSanitizedAuthInvocationEvent(event: AuthInvocationEvent): void {
  if (!authInvocationFile || event.runId !== runId || auditEventCount >= 100
    || !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(event.correlationId)
    || !['auth_controller_mobile_login', 'auth_service_authenticate'].includes(event.component)
    || !['entered', 'returned', 'exception'].includes(event.outcome)) return;
  const sanitized: AuthInvocationEvent = {
    runId,
    correlationId: event.correlationId.toLowerCase(),
    component: event.component,
    outcome: event.outcome,
  };
  if (event.outcome === 'exception') {
    const classes = ['BadRequestException', 'UnauthorizedException', 'ForbiddenException', 'NotFoundException',
      'ConflictException', 'TooManyRequestsException', 'HttpException', 'Error', 'Exception'];
    sanitized.exceptionClass = classes.includes(event.exceptionClass ?? '') ? event.exceptionClass : 'Exception';
    sanitized.status = [400, 401, 403, 404, 409, 429, 500, 503].includes(event.status ?? -1) ? event.status : null;
  }
  appendFileSync(authInvocationFile, `${JSON.stringify(sanitized)}\n`, { encoding: 'utf8', mode: 0o600 });
  chmodSync(authInvocationFile, 0o600);
  const written = lstatSync(authInvocationFile);
  if (written.isSymbolicLink() || !written.isFile() || !ownedByCurrentProcess(written.uid)
    || (written.mode & 0o777) !== 0o600 || realpathSync(authInvocationFile) !== authInvocationFile) return;
  auditEventCount += 1;
}

function persistSanitizedAuthPipelineTrace(event: AuthPipelineTraceEvent): void {
  const allowedStages = new Set([
    'request_context_middleware', 'jwt_auth_guard', 'rate_limit_guard', 'validation_pipe',
    'auth_controller_mobile_login', 'auth_service_authenticate', 'db_user_find_unique',
    'db_user_update', 'db_refresh_session_create', 'db_audit_log_create', 'http_exception_filter',
  ]);
  const allowedOutcomes = new Set(['entered', 'completed', 'exception']);
  if (!authPipelineTraceFile || event.runId !== runId || traceEventCount >= 200
    || !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(event.correlationId)
    || !allowedStages.has(event.stage) || !allowedOutcomes.has(event.outcome)) return;
  const safe: AuthPipelineTraceEvent = {
    runId,
    correlationId: event.correlationId.toLowerCase(),
    stage: event.stage,
    outcome: event.outcome,
  };
  if (event.outcome === 'exception') {
    const classes = ['BadRequestException', 'UnauthorizedException', 'ForbiddenException', 'NotFoundException',
      'TooManyRequestsException', 'HttpException', 'Error'];
    safe.exceptionClass = classes.includes(event.exceptionClass ?? '') ? event.exceptionClass : 'Error';
    safe.status = [400, 401, 403, 404, 429, 500, 503].includes(event.status ?? -1) ? event.status : null;
  }
  appendFileSync(authPipelineTraceFile, `${JSON.stringify(safe)}\n`, { encoding: 'utf8', mode: 0o600 });
  chmodSync(authPipelineTraceFile, 0o600);
  const written = lstatSync(authPipelineTraceFile);
  if (written.isSymbolicLink() || !written.isFile() || !ownedByCurrentProcess(written.uid)
    || (written.mode & 0o777) !== 0o600 || realpathSync(authPipelineTraceFile) !== authPipelineTraceFile) return;
  traceEventCount += 1;
}

const recordSanitizedHttpRequest = createSanitizedRequestAuditMiddleware({
  runId: runId!,
  writeEvent: persistSanitizedHttpAuditEvent,
});

const messageAllowlist = /^[A-Za-z][A-Za-z0-9 .,'()_-]{0,179}$/;
const messageDenylist = /(?:password|passwd|secret|token|authorization|cookie|credential|database[_ -]?url|postgres(?:ql)?|mongodb|bearer|api[_ -]?key)/i;

function scrubErrorMessage(message: string): string {
  let sanitized = message;
  for (const [key, value] of Object.entries(process.env)) {
    if (typeof value === 'string' && /(?:PASS(?:WORD)?|SECRET|TOKEN|DATABASE_URL|CONNECTION_STRING|API_KEY|CREDENTIAL)/i.test(key)
      && value.length >= 4) {
      sanitized = sanitized.split(value).join(' ');
    }
  }
  return sanitized
    .replace(/\b(?:postgres(?:ql)?|mysql|mariadb|mongodb(?:\+srv)?):\/\/[^\s"'<>]+/gi, ' ')
    .replace(/\b(?:https?|wss?):\/\/[^\s"'<>]+/gi, ' ')
    .replace(/\b(?:bearer|basic)\s+[A-Za-z0-9._~+/-]+=*/gi, ' ')
    .replace(/\beyJ[A-Za-z0-9_-]*\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\b/g, ' ')
    .replace(/\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b/gi, ' ')
    .replace(/\b(?:password|passwd|secret|token|authorization|cookie|api[_ -]?key)\s*[:=]\s*[^\s,;]+/gi, ' ')
    .replace(/\b[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\b/gi, ' ')
    .replace(/\b[A-Za-z]:\\(?:[^\\\s]+\\)*[^\\\s]*/g, ' ')
    .replace(/(?:^|\s)\/(?:[A-Za-z0-9._~!$&'()+,;=@%-]+\/?)+(?=\s|$)/g, ' ')
    .replace(/\b(?:[A-Za-z0-9._-]+\/)+[A-Za-z0-9._-]+\b/g, ' ')
    .replace(/\b[A-Za-z0-9+/_=-]{40,}\b/g, ' ')
    .replace(/[^\x20-\x7E]/g, ' ')
    .replace(/[^A-Za-z0-9 .,'()_-]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function safeErrorDetails(error: unknown): {
  exceptionClass: string;
  errorCode: string | null;
  missingPackage: string | null;
  category: string;
  errorFamily: string;
  errorMessageSanitized: string | null;
  errorMessageSha256: string | null;
} {
  const value = error as { name?: unknown; code?: unknown; message?: unknown } | null;
  const exceptionClass = typeof value?.name === 'string' && /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(value.name)
    ? value.name : 'Error';
  const rawCode = typeof value?.code === 'string' ? value.code : '';
  const errorCode = /^(?:ERR_[A-Z0-9_]+|MODULE_NOT_FOUND|E[A-Z0-9_]+|P[0-9]+)$/.test(rawCode) ? rawCode : null;
  const message = typeof value?.message === 'string' ? value.message : '';
  const candidate = message.match(/Cannot find (?:module|package) ['"]([^'"\r\n]+)['"]/i)?.[1] ?? null;
  const packagePattern = /^(?:@[a-z0-9][a-z0-9._-]*\/)?[a-z0-9][a-z0-9._-]*(?:\/[a-z0-9._-]+)*$/i;
  const missingPackage = candidate && packagePattern.test(candidate) ? candidate : null;
  let category = 'bootstrap';
  if (missingPackage || errorCode === 'MODULE_NOT_FOUND' || errorCode === 'ERR_MODULE_NOT_FOUND') category = 'module-resolution';
  else if (errorCode === 'EADDRINUSE' || /address already in use/i.test(message)) category = 'address-bind';
  else if (errorCode === 'ECONNREFUSED' || /P1001|P1000/.test(errorCode ?? '')) category = 'dependency-connectivity';
  else if (/configuration|validation/i.test(message)) category = 'configuration';
  const errorFamily = stage.startsWith('SWAGGER_') ? 'swagger_generation'
    : category === 'module-resolution' ? 'module_resolution'
      : category === 'database-connectivity' || category === 'dependency-connectivity' ? 'database_connectivity'
        : category === 'address-bind' ? 'address_bind'
          : category === 'configuration' ? 'configuration'
            : errorCode === 'EACCES' || errorCode === 'ENOENT' ? 'filesystem'
              : errorCode?.startsWith('E') ? 'network_or_transport' : 'bootstrap';
  const sanitizedCandidate = message ? scrubErrorMessage(message) : null;
  const errorMessageSanitized = sanitizedCandidate?.slice(0, 180) ?? null;
  const messageIsAllowlisted = errorMessageSanitized !== null && errorMessageSanitized.length > 0
    && messageAllowlist.test(errorMessageSanitized) && !messageDenylist.test(errorMessageSanitized);
  return {
    exceptionClass, errorCode, missingPackage, category, errorFamily,
    errorMessageSanitized: messageIsAllowlisted ? errorMessageSanitized!.slice(0, 180) : null,
    errorMessageSha256: messageIsAllowlisted || !message ? null : createHash('sha256').update(message).digest('hex'),
  };
}

function writeBootstrapDiagnostic(error: unknown): void {
  validateEvidenceChannel();
  const details = safeErrorDetails(error);
  const record = {
    schemaVersion: 1,
    runId,
    state: 'FAILED',
    stage,
    ...details,
    plannedProcessExitCode: 1,
    plannedSignal: null,
    rawMessagePersisted: false,
    stackPersisted: false,
    absolutePathsPersisted: false,
    recordedAt: new Date().toISOString(),
  };
  writeFileSync(diagnosticFile!, `${JSON.stringify(record)}\n`, { encoding: 'utf8', flag: 'wx', mode: 0o600 });
  chmodSync(diagnosticFile!, 0o600);
  const written = lstatSync(diagnosticFile!);
  if (written.isSymbolicLink() || !written.isFile() || !ownedByCurrentProcess(written.uid)
    || (written.mode & 0o777) !== 0o600 || realpathSync(diagnosticFile!) !== diagnosticFile) {
    throw new Error('The isolated Schedule diagnostic record failed verification.');
  }
}

async function bootstrap(): Promise<void> {
  let app: { close(): Promise<void> } | undefined;
  try {
    validateEvidenceChannel();
    const backendRequire = createRequire(`${backendRoot}/package.json`);
    stage = 'IMPORT_REFLECT_METADATA';
    backendRequire('reflect-metadata');
    const requestContextStorage = new AsyncLocalStorage<{ correlationId: string } | undefined>();
    authInvocationAudit = createAuthInvocationAudit({
      runId: runId!, storage: requestContextStorage,
      writeEvent: persistSanitizedAuthInvocationEvent, metadataApi: runtimeMetadataApi,
    });
    const { createAuthPipelineTrace } = require('./ls-sp02-05-auth-pipeline-trace.cjs') as {
      createAuthPipelineTrace(input: {
        runId: string;
        storage: AsyncLocalStorage<{ correlationId: string } | undefined>;
        writeEvent: (event: AuthPipelineTraceEvent) => void;
        metadataApi: typeof runtimeMetadataApi;
      }): typeof authPipelineTrace;
    };
    authPipelineTrace = createAuthPipelineTrace({
      runId: runId!, storage: requestContextStorage,
      writeEvent: persistSanitizedAuthPipelineTrace, metadataApi: runtimeMetadataApi,
    })!;
    stage = 'IMPORT_NEST_PACKAGES';
    const { ValidationPipe } = backendRequire('@nestjs/common');
    const { ConfigService } = backendRequire('@nestjs/config');
    const { NestFactory } = backendRequire('@nestjs/core');
    const { DocumentBuilder, SwaggerModule } = backendRequire('@nestjs/swagger');
    const { JwtAuthGuard } = await import(`${backendRoot}/src/common/auth/jwt-auth.guard.ts`) as {
      JwtAuthGuard: { prototype: Record<string, unknown> };
    };
    const { RateLimitGuard } = await import(`${backendRoot}/src/common/auth/rate-limit.guard.ts`) as {
      RateLimitGuard: { prototype: Record<string, unknown> };
    };
    const { DatabaseService } = await import(`${backendRoot}/src/database/database.service.ts`) as {
      DatabaseService: new (...args: never[]) => unknown;
    };

    stage = 'IMPORT_APP_MODULE';
    const { AppModule } = await import(`${backendRoot}/src/app.module.ts`) as { AppModule: new () => unknown };
    stage = 'IMPORT_AUTH_CONTROLLER_METADATA';
    const { AuthController } = await import(`${backendRoot}/src/modules/auth/auth.controller.ts`) as {
      AuthController: {
        new (): unknown;
        prototype: { mobileLogin: object; me: object };
      };
    };
    stage = 'IMPORT_AUTH_SERVICE';
    const { AuthService } = await import(`${backendRoot}/src/modules/auth/auth.service.ts`) as {
      AuthService: new (...args: never[]) => unknown;
    };
    const nestConstants = backendRequire('@nestjs/common/constants') as { PATH_METADATA: string; METHOD_METADATA: string };
    const nestCommon = backendRequire('@nestjs/common') as { RequestMethod: { GET: number; POST: number } };
    const metadataReflect = runtimeMetadataApi;
    const controllerMetadata = inspectAuthControllerMetadata({
      controller: { path: metadataReflect.getMetadata(nestConstants.PATH_METADATA, AuthController) },
      mobileLogin: {
        path: metadataReflect.getMetadata(nestConstants.PATH_METADATA, AuthController.prototype.mobileLogin),
        method: metadataReflect.getMetadata(nestConstants.METHOD_METADATA, AuthController.prototype.mobileLogin),
      },
      authMe: {
        path: metadataReflect.getMetadata(nestConstants.PATH_METADATA, AuthController.prototype.me),
        method: metadataReflect.getMetadata(nestConstants.METHOD_METADATA, AuthController.prototype.me),
      },
    }, { getMethod: nestCommon.RequestMethod.GET, postMethod: nestCommon.RequestMethod.POST });
    authInvocationAudit!.wrapMethod(
      AuthController.prototype as unknown as Record<string, unknown>,
      'mobileLogin', 'auth_controller_mobile_login',
    );
    authInvocationAudit!.wrapMethod(
      AuthService.prototype as unknown as Record<string, unknown>,
      'authenticate', 'auth_service_authenticate',
    );
    authPipelineTrace!.wrap(AuthController.prototype as unknown as Record<string, unknown>, 'mobileLogin', 'auth_controller_mobile_login');
    authPipelineTrace!.wrap(AuthService.prototype as unknown as Record<string, unknown>, 'authenticate', 'auth_service_authenticate');
    authPipelineTrace!.wrap(JwtAuthGuard.prototype, 'canActivate', 'jwt_auth_guard');
    authPipelineTrace!.wrap(RateLimitGuard.prototype, 'canActivate', 'rate_limit_guard');
    authPipelineTrace!.wrap(ValidationPipe.prototype as unknown as Record<string, unknown>, 'transform', 'validation_pipe');
    stage = 'IMPORT_EXCEPTION_FILTER';
    const { HttpExceptionFilter } = await import(`${backendRoot}/src/common/filters/http-exception.filter.ts`) as { HttpExceptionFilter: new () => unknown };
    stage = 'IMPORT_STRUCTURED_LOGGER';
    const { StructuredLogger } = await import(`${backendRoot}/src/common/logging/structured.logger.ts`) as { StructuredLogger: new () => unknown };

    stage = 'NEST_CREATE';
    const nestApp = await NestFactory.create(AppModule, { logger: new StructuredLogger() });
    app = nestApp;
    stage = 'CONFIGURE_APP';
    nestApp.use(authPipelineTrace!.requestContextMiddleware);
    nestApp.use(recordSanitizedHttpRequest);
    // Test-bootstrap-only one-shot 503 for exercising the real Compose retry path.
    // The marker is never recorded; production Backend sources are not changed.
    let schedule503Injected = false;
    nestApp.use((request: ScheduleFaultRequest, response: ScheduleFaultResponse, next: ScheduleFaultNext) => {
      const faultMarker = request.headers?.['x-lumino-test-fault'];
      if (!schedule503Injected && request.method === 'GET'
        && request.path === '/api/v1/student-portal/schedule'
        && faultMarker === 'schedule-503-once') {
        schedule503Injected = true;
        response.status(503).end();
        return;
      }
      next();
    });
    const config = nestApp.get(ConfigService) as { getOrThrow(key: string): unknown };
    const corsOriginValue = config.getOrThrow('corsOrigin');
    if (typeof corsOriginValue !== 'string') throw new Error('The isolated Backend CORS configuration is invalid.');
    nestApp.setGlobalPrefix('api/v1');
    nestApp.enableCors({ origin: corsOriginValue.split(',').map((origin) => origin.trim()) });
    const validationPipe = new ValidationPipe({ whitelist: true, forbidNonWhitelisted: true, transform: true });
    const exceptionFilter = new HttpExceptionFilter();
    authPipelineTrace!.wrap(exceptionFilter as unknown as Record<string, unknown>, 'catch', 'http_exception_filter', 0);
    nestApp.useGlobalPipes(validationPipe);
    nestApp.useGlobalFilters(exceptionFilter);

    const database = nestApp.get(DatabaseService) as unknown as {
      _request?: (request: { model?: string; action?: string }) => Promise<unknown>;
    };
    if (typeof database._request !== 'function') throw new Error('Test-only repository phase tracing is unavailable.');
    const prismaRequest = database._request;
    database._request = function (request) {
      const stageByOperation: Record<string, string> = {
        'User.findUnique': 'db_user_find_unique',
        'User.update': 'db_user_update',
        'RefreshSession.create': 'db_refresh_session_create',
        'AuditLog.create': 'db_audit_log_create',
      };
      const operation = request.model && request.action ? `${request.model}.${request.action}` : '';
      const tracedStage = stageByOperation[operation];
      return tracedStage
        ? authPipelineTrace!.around(tracedStage, () => prismaRequest.call(this, request))
        : prismaRequest.call(this, request);
    };

    stage = 'SWAGGER_DOCUMENT_BUILD';
    const swaggerConfig = new DocumentBuilder()
      .setTitle('Lumino Study API')
      .setDescription('Infraestructura inicial de la API de Lumino Study')
      .setVersion('1.0.0')
      .addBearerAuth()
      .build();
    stage = 'SWAGGER_CREATE_DOCUMENT';
    const document = SwaggerModule.createDocument(nestApp, swaggerConfig);
    stage = 'SWAGGER_SETUP';
    SwaggerModule.setup('api/v1/docs', nestApp, document);

    const configuredPort = config.getOrThrow('port');
    if (typeof configuredPort !== 'number' || !Number.isInteger(configuredPort) || configuredPort < 1 || configuredPort > 65_535) {
      throw new Error('The isolated Backend port configuration is invalid.');
    }
    const port = configuredPort;
    stage = 'LISTEN';
    await nestApp.listen(port, '127.0.0.1');
    stage = 'VERIFY_LOOPBACK';
    const address = nestApp.getHttpServer().address();
    if (typeof address === 'string' || !address || address.address !== '127.0.0.1' || address.port !== port) {
      throw new Error('The isolated Backend did not bind exclusively to loopback.');
    }

    stage = 'ROUTE_REGISTRATION_INSPECTION';
    const routeRegistration = serializeRouteRegistration({
      runId: runId!,
      backendCodeHash: backendCodeHash!,
      routes: inspectRouteStack(nestApp.getHttpAdapter().getInstance()),
      metadata: controllerMetadata,
    });
    writeFileSync(routeRegistrationFile!, `${JSON.stringify(routeRegistration)}\n`, {
      encoding: 'utf8', flag: 'wx', mode: 0o600,
    });
    chmodSync(routeRegistrationFile!, 0o600);
    const routeStat = lstatSync(routeRegistrationFile!);
    if (routeStat.isSymbolicLink() || !routeStat.isFile() || !ownedByCurrentProcess(routeStat.uid)
      || (routeStat.mode & 0o777) !== 0o600 || realpathSync(routeRegistrationFile!) !== routeRegistrationFile) {
      throw new Error('The isolated Backend route registration evidence failed verification.');
    }

    stage = 'WRITE_READY';
    writeFileSync(readyFile!, `${JSON.stringify({ runId, address: address.address, port: address.port })}\n`, { encoding: 'utf8', flag: 'wx', mode: 0o600 });
    chmodSync(readyFile!, 0o600);
    const readyStat = lstatSync(readyFile!);
    if (readyStat.isSymbolicLink() || !readyStat.isFile() || !ownedByCurrentProcess(readyStat.uid)
      || (readyStat.mode & 0o777) !== 0o600 || realpathSync(readyFile!) !== readyFile) {
      throw new Error('The isolated Backend readiness proof failed verification.');
    }
  } catch (error) {
    await app?.close().catch(() => undefined);
    try {
      writeBootstrapDiagnostic(error);
    } catch {
      process.stderr.write('Isolated Schedule bootstrap diagnostic could not be persisted.\n');
    }
    process.exitCode = 1;
  }
}

void bootstrap().catch((error: unknown) => {
  try {
    writeBootstrapDiagnostic(error);
  } catch {
    process.stderr.write('Isolated Schedule bootstrap diagnostic could not be persisted.\n');
  }
  process.exitCode = 1;
});
