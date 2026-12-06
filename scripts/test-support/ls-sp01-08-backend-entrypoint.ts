import { createRequire } from 'node:module';
import { createHash } from 'node:crypto';
import { AsyncLocalStorage } from 'node:async_hooks';
import { appendFileSync, chmodSync, lstatSync, realpathSync, writeFileSync } from 'node:fs';
import { basename, dirname, join, resolve } from 'node:path';

const backendRoot = process.env.LUMINO_BACKEND_ROOT;
const readyFile = process.env.LUMINO_TEST_READY_FILE;
const diagnosticFile = process.env.LUMINO_TEST_DIAGNOSTIC_FILE;
const httpAuditFile = process.env.LUMINO_TEST_HTTP_AUDIT_FILE;
const runId = process.env.LUMINO_TEST_RUN_ID;
let stage = 'ENVIRONMENT';
let grades503Injected = false;
const requestCorrelation = new AsyncLocalStorage<string | null>();

function ownedByCurrentProcess(uid: number): boolean {
  return typeof process.getuid === 'function' && process.getuid() === uid;
}

function validateEvidenceChannel(): void {
  if (!backendRoot || !readyFile || !diagnosticFile || !httpAuditFile || !runId || !/^[a-f0-9]{32}$/.test(runId)) {
    throw new Error('The isolated Grades diagnostic channel is incomplete.');
  }
  const evidenceDirectory = dirname(readyFile);
  if (resolve(evidenceDirectory) !== evidenceDirectory || basename(evidenceDirectory) !== runId
    || dirname(diagnosticFile) !== evidenceDirectory || basename(diagnosticFile) !== 'backend-bootstrap-diagnostic.json'
    || dirname(httpAuditFile) !== evidenceDirectory || basename(httpAuditFile) !== 'backend-http-audit.jsonl') {
    throw new Error('The isolated Grades diagnostic channel does not match this run.');
  }
  const stat = lstatSync(evidenceDirectory);
  if (stat.isSymbolicLink() || !stat.isDirectory() || !ownedByCurrentProcess(stat.uid)
    || (stat.mode & 0o777) !== 0o700 || realpathSync(evidenceDirectory) !== evidenceDirectory) {
    throw new Error('The isolated Grades diagnostic directory failed verification.');
  }
  const auditStat = lstatSync(httpAuditFile);
  if (auditStat.isSymbolicLink() || !auditStat.isFile() || !ownedByCurrentProcess(auditStat.uid)
    || (auditStat.mode & 0o777) !== 0o600 || realpathSync(httpAuditFile) !== httpAuditFile) {
    throw new Error('The isolated Backend HTTP audit file failed verification.');
  }
}

function normalizedRoute(method: string, rawUrl: string): string {
  let pathname = '/';
  try { pathname = new URL(rawUrl, 'http://backend.local').pathname.replace(/^\/api\/v1/, '') || '/'; } catch { /* keep root */ }
  const route = `${method.toUpperCase()} ${pathname}`;
  return new Set([
    'GET /docs', 'POST /auth/mobile/login', 'POST /auth/refresh', 'GET /auth/me',
    'GET /student-portal/dashboard', 'GET /student-portal/grades', 'GET /student-portal/attendance',
  ]).has(route) ? route : 'UNCLASSIFIED';
}

function persistHttpAudit(record: Record<string, unknown>): void {
  validateEvidenceChannel();
  appendFileSync(httpAuditFile!, `${JSON.stringify(record)}\n`, { encoding: 'utf8', mode: 0o600 });
  chmodSync(httpAuditFile!, 0o600);
}

function auditLoginPhase(phase: string, status: 'started' | 'completed' | 'failed', startedAt?: bigint, extra: Record<string, unknown> = {}): void {
  const correlationId = requestCorrelation.getStore();
  if (!correlationId) return;
  persistHttpAudit({ runId, correlationId, method: 'POST', route: 'POST /auth/mobile/login',
    stage: `login-${phase}-${status}`,
    ...(startedAt ? { elapsedMs: Number(process.hrtime.bigint() - startedAt) / 1_000_000 } : {}),
    ...extra });
}

function instrumentAsyncMethod(target: Record<string, unknown>, name: string, phase: string, resultLabel?: string): void {
  const original = target[name];
  if (typeof original !== 'function') throw new Error('The synthetic auth diagnostic hook could not resolve a method.');
  target[name] = async function (this: unknown, ...args: unknown[]) {
    const startedAt = process.hrtime.bigint();
    auditLoginPhase(phase, 'started');
    try {
      const result = await original.apply(this, args);
      auditLoginPhase(phase, 'completed', startedAt,
        resultLabel ? { [resultLabel]: typeof result === 'boolean' ? result : null } : {});
      return result;
    } catch (error) {
      const candidate = error as { name?: unknown } | null;
      const errorClass = typeof candidate?.name === 'string' && /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(candidate.name)
        ? candidate.name : 'Error';
      auditLoginPhase(phase, 'failed', startedAt, { errorClass });
      throw error;
    }
  };
}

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
    throw new Error('The isolated Grades diagnostic record failed verification.');
  }
}

async function bootstrap(): Promise<void> {
  let app: { close(): Promise<void> } | undefined;
  try {
    validateEvidenceChannel();
    const backendRequire = createRequire(`${backendRoot}/package.json`);
    stage = 'IMPORT_REFLECT_METADATA';
    backendRequire('reflect-metadata');
    backendRequire('tsconfig-paths/register');
    stage = 'IMPORT_NEST_PACKAGES';
    const { ValidationPipe } = backendRequire('@nestjs/common');
    const { ConfigService } = backendRequire('@nestjs/config');
    const { NestFactory } = backendRequire('@nestjs/core');
    const { DocumentBuilder, SwaggerModule } = backendRequire('@nestjs/swagger');
    const { tap } = backendRequire('rxjs/operators');

    stage = 'IMPORT_APP_MODULE';
    const { AppModule } = backendRequire(`${backendRoot}/src/app.module.ts`) as { AppModule: new () => unknown };
    const { AuthService } = backendRequire(`${backendRoot}/src/modules/auth/auth.service.ts`) as { AuthService: new (...args: unknown[]) => unknown };
    stage = 'IMPORT_EXCEPTION_FILTER';
    const { HttpExceptionFilter } = backendRequire(`${backendRoot}/src/common/filters/http-exception.filter.ts`) as { HttpExceptionFilter: new () => unknown };
    stage = 'IMPORT_STRUCTURED_LOGGER';
    const { StructuredLogger } = backendRequire(`${backendRoot}/src/common/logging/structured.logger.ts`) as { StructuredLogger: new () => unknown };

    stage = 'NEST_CREATE';
    const nestApp = await NestFactory.create(AppModule, { logger: new StructuredLogger() });
    app = nestApp;
    stage = 'INSTALL_TEST_AUTH_DIAGNOSTICS';
    const authService = nestApp.get(AuthService) as Record<string, unknown>;
    const prisma = authService['prisma'] as Record<string, unknown>;
    const jwt = authService['jwt'] as Record<string, unknown>;
    instrumentAsyncMethod(authService, 'verifyPassword', 'password-verification', 'passwordAccepted');
    instrumentAsyncMethod(prisma, '$transaction', 'session-transaction');
    instrumentAsyncMethod(jwt, 'signAsync', 'access-token-signing');
    instrumentAsyncMethod(authService, 'mobileLogin', 'auth-service');
    stage = 'INSTALL_TEST_HTTP_AUDIT';
    nestApp.use((request: { method?: string; originalUrl?: string; url?: string; headers?: Record<string, unknown>; body?: unknown }, response: {
      statusCode?: number; once(event: string, listener: () => void): void;
      setHeader(name: string, value: string): void; end(body?: string): void;
    }, next: () => void) => {
      const started = process.hrtime.bigint();
      const method = typeof request.method === 'string' ? request.method : 'UNKNOWN';
      const route = normalizedRoute(method, request.originalUrl ?? request.url ?? '/');
      const suppliedCorrelation = request.headers?.['x-lumino-test-correlation-id'];
      const correlationId = typeof suppliedCorrelation === 'string' && /^[a-f0-9-]{36}$/.test(suppliedCorrelation)
        ? suppliedCorrelation : null;
      const contentLengthHeader = request.headers?.['content-length'];
      const contentLength = typeof contentLengthHeader === 'string' && /^\d{1,8}$/.test(contentLengthHeader)
        ? Number(contentLengthHeader) : null;
      const injectGrades503 = process.env.NODE_ENV === 'test'
        && process.env.LUMINO_TEST_GRADES_503_ONCE === 'true'
        && route === 'GET /student-portal/grades' && !grades503Injected;
      if (injectGrades503) grades503Injected = true;
      let academicPeriodId: string | null = null;
      try { academicPeriodId = new URL(request.originalUrl ?? request.url ?? '/', 'http://backend.local').searchParams.get('academicPeriodId'); }
      catch { academicPeriodId = null; }
      const bodyParsed = request.body !== undefined;
      const base = { runId, correlationId, method, route, contentLength, bodyParsed,
        ...(injectGrades503 ? { testFaultInjected: true } : {}),
        academicPeriodFilterPresent: ['GET /student-portal/grades', 'GET /student-portal/attendance'].includes(route) && Boolean(academicPeriodId),
        academicPeriodIdSha256: ['GET /student-portal/grades', 'GET /student-portal/attendance'].includes(route) && academicPeriodId
          ? createHash('sha256').update(academicPeriodId).digest('hex') : null };
      persistHttpAudit({ ...base, stage: 'backend-handler-entered', elapsedMs: 0 });
      let finished = false;
      response.once('finish', () => {
        finished = true;
        persistHttpAudit({ ...base, stage: 'backend-response-finished', status: response.statusCode ?? null,
          elapsedMs: Number(process.hrtime.bigint() - started) / 1_000_000 });
      });
      response.once('close', () => {
        if (!finished) persistHttpAudit({ ...base, stage: 'backend-response-closed-before-finish', status: response.statusCode ?? null,
          elapsedMs: Number(process.hrtime.bigint() - started) / 1_000_000 });
      });
      if (injectGrades503) {
        response.statusCode = 503;
        response.setHeader('content-type', 'application/json; charset=utf-8');
        response.end(JSON.stringify({ statusCode: 503, message: 'Synthetic temporary service unavailability' }));
        return;
      }
      requestCorrelation.run(correlationId, next);
    });
    nestApp.useGlobalInterceptors({
      intercept(context: { switchToHttp(): { getRequest(): { method?: string; originalUrl?: string; url?: string; headers?: Record<string, unknown>; body?: unknown }; getResponse(): { statusCode?: number } } }, next: { handle(): { pipe(...operators: unknown[]): unknown } }) {
        const http = context.switchToHttp();
        const request = http.getRequest();
        const response = http.getResponse();
        const method = typeof request.method === 'string' ? request.method : 'UNKNOWN';
        const route = normalizedRoute(method, request.originalUrl ?? request.url ?? '/');
        const suppliedCorrelation = request.headers?.['x-lumino-test-correlation-id'];
        const correlationId = typeof suppliedCorrelation === 'string' && /^[a-f0-9-]{36}$/.test(suppliedCorrelation)
          ? suppliedCorrelation : null;
        const body = request.body && typeof request.body === 'object' ? request.body as Record<string, unknown> : null;
        const base = { runId, correlationId, method, route,
          parsedObjectBody: body !== null,
          loginEmailFieldPresent: route === 'POST /auth/mobile/login' && typeof body?.email === 'string',
          loginPasswordFieldPresent: route === 'POST /auth/mobile/login' && typeof body?.password === 'string',
          loginEmailMatchesFixture: route === 'POST /auth/mobile/login' && typeof body?.email === 'string'
            && /^[a-f0-9]{64}$/.test(process.env.LUMINO_TEST_EXPECTED_EMAIL_SHA256 ?? '')
            && createHash('sha256').update(body.email).digest('hex') === process.env.LUMINO_TEST_EXPECTED_EMAIL_SHA256,
          loginPasswordMatchesFixture: route === 'POST /auth/mobile/login' && typeof body?.password === 'string'
            && /^[a-f0-9]{64}$/.test(process.env.LUMINO_TEST_EXPECTED_PASSWORD_SHA256 ?? '')
            && createHash('sha256').update(body.password).digest('hex') === process.env.LUMINO_TEST_EXPECTED_PASSWORD_SHA256 };
        persistHttpAudit({ ...base, stage: 'route-handler-entered' });
        return next.handle().pipe(tap({
          next: () => persistHttpAudit({ ...base, stage: 'route-handler-emitted', status: response.statusCode ?? null }),
          error: () => persistHttpAudit({ ...base, stage: 'route-handler-error', status: response.statusCode ?? null }),
        }));
      },
    });
    stage = 'CONFIGURE_APP';
    const config = nestApp.get(ConfigService) as { getOrThrow(key: string): unknown };
    const corsOriginValue = config.getOrThrow('corsOrigin');
    if (typeof corsOriginValue !== 'string') throw new Error('The isolated Backend CORS configuration is invalid.');
    nestApp.setGlobalPrefix('api/v1');
    nestApp.enableCors({ origin: corsOriginValue.split(',').map((origin) => origin.trim()) });
    nestApp.useGlobalPipes(new ValidationPipe({ whitelist: true, forbidNonWhitelisted: true, transform: true }));
    nestApp.useGlobalFilters(new HttpExceptionFilter());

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
      process.stderr.write('Isolated Grades bootstrap diagnostic could not be persisted.\n');
    }
    process.exitCode = 1;
  }
}

void bootstrap().catch((error: unknown) => {
  try {
    writeBootstrapDiagnostic(error);
  } catch {
    process.stderr.write('Isolated Grades bootstrap diagnostic could not be persisted.\n');
  }
  process.exitCode = 1;
});
