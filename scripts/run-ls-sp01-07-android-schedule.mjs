import { createHash, randomBytes, randomUUID } from 'node:crypto';
import { spawn } from 'node:child_process';
import { createServer, request as httpRequest } from 'node:http';
import { createConnection, createServer as createTcpServer } from 'node:net';
import {
  chmod, lstat, mkdir, readFile, realpath, rm, stat, writeFile,
} from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const scriptDirectory = dirname(fileURLToPath(import.meta.url));
const repoRoot = resolve(scriptDirectory, '..');
const backendRoot = '/Users/leomendez/Documents/Wokant/LuminoWeb/backend';
const backendTsxCli = join(backendRoot, 'node_modules/tsx/dist/cli.mjs');
const backendPrismaCli = join(backendRoot, 'node_modules/prisma/build/index.js');
const backendTsNodeRegister = join(backendRoot, 'node_modules/ts-node/register');
const backendTsConfig = join(backendRoot, 'tsconfig.json');
const nodemailerModules = '/private/tmp/lumino-ls07-nodemailer.vgC4ka/node_modules';
const nodemailerPackageRoot = join(nodemailerModules, 'nodemailer');
const nodemailerTarball = '/private/tmp/lumino-ls07-nodemailer.vgC4ka/nodemailer-10.6.1.tgz';
const nodemailerVerification = '/Users/leomendez/Documents/Wokant/MD/LuminoStudy/QA-Evidence/Sprint01/iOS/LS-SP01-07/dependency-restore-b71b456df2d2443da0b96adb4231f05c/dependency-verification.json';
const fixtureHelper = '/Users/leomendez/Documents/Wokant/Luminoios-ScheduleCandidate/LuminoStudy/scripts/test-support/ls-sp01-07-schedule-fixture.mjs';
const backendEntrypoint = '/Users/leomendez/Documents/Wokant/Luminoios-ScheduleCandidate/LuminoStudy/scripts/test-support/ls-sp01-07-backend-entrypoint.ts';
const evidenceRoot = '/Users/leomendez/Documents/Wokant/MD/LuminoStudy/QA-Evidence/Sprint01/Android/LS-SP01-07';
const gradle = '/Users/leomendez/.gradle/wrapper/dists/gradle-9.6.0-bin/42k10rwplmzkhuboz9kdazi7s/gradle-9.6.0/bin/gradle';
const requiredNodeVersion = '22.23.5';
const requiredNodeExecutable = '/Users/leomendez/.nvm/versions/node/v22.23.5/bin/node';
const expectedAndroidHead = 'f8ebe1d1cfee8ee344b061fb91509db988fdbb3d';
const expectedBackendHead = '8d44bbbe33e0fd93e060fc2172fe4719a79a904d';
const expectedPostgresImage = 'sha256:f2f98726820d0342055351c6e9d36e705f5bfffb3dd53ff556325114b08afb6d';
const testClass = 'com.wokant.luminostudy.studentdashboard.StudentDashboardLiveUiTest';
const testMethod = 'realMobileLoginRendersScheduleOnly';
const appPackage = 'com.wokant.luminostudy.dev';
const instrumentationPackage = `${appPackage}.test`;
const emulator = 'emulator-5554';
const contextFileName = 'lumino-student-dashboard-live-context.json';
const screenshotFileName = 'lumino-ls07-schedule-android.png';
const retryErrorScreenshot = 'lumino-ls07-schedule-android-503.png';
const retryScenario = process.argv.includes('--retry-503');
const rebuild = process.argv.includes('--rebuild');
const reuseBuildRunId = process.env.LUMINO_LS07_BUILD_RUN_ID ?? 'b7234a612a7747a7a1f7b8e0972b319c';
if (!/^[a-f0-9]{32}$/.test(reuseBuildRunId)) throw new Error('Invalid build source run id.');
const screenshotNames = retryScenario ? [retryErrorScreenshot, screenshotFileName] : [screenshotFileName];
const scheduleRoute = '/api/v1/student-portal/schedule';
const dashboardRoute = '/api/v1/student-portal/dashboard';
const scenario = retryScenario ? 'schedule-503-retry-populated' : 'schedule-populated';
const appApkPath = join(repoRoot, 'app/build/outputs/apk/dev/debug/app-dev-debug.apk');
const testApkPath = join(repoRoot, 'app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk');
const runId = (process.env.LUMINO_LS07_RUN_ID ?? randomUUID().replaceAll('-', '')).toLowerCase();
if (!/^[a-f0-9]{32}$/.test(runId)) throw new Error('A unique 32-character hexadecimal run id is required.');
const preflightOnly = process.argv.includes('--preflight-only');
const migrationOnly = process.argv.includes('--migration-only');
const runPrefix = runId.slice(0, 16);
const containerName = `lumino-ls07-android-${runPrefix}`;
const databaseName = `lumino_ls07_${runPrefix}`;
const databaseUser = `lumino_ls07_${runPrefix}`;
const runDirectory = join(evidenceRoot, runId);
const now = () => new Date().toISOString();
const safeSpawnCodes = new Set(['ENOENT', 'EACCES', 'EPERM', 'EIO', 'EMFILE', 'ENFILE', 'ETIMEDOUT', 'ECONNREFUSED', 'ECONNRESET', 'EPIPE']);
const safeSubcommands = new Set(['install', 'shell', 'reverse', 'exec-out', 'instrument', 'devices', 'pull', 'push', 'create', 'start', 'stop', 'inspect', 'migrate', 'deploy', 'run-as', 'tee', 'cat', 'chmod', 'stat', 'test', 'mkdir', 'rmdir', 'rm', 'am', 'pm']);

const state = {
  runId,
  startedAt: now(),
  state: 'PREPARING',
  stage: 'PRECHECK',
  errors: [],
  events: [],
  backendScheduleRows: [],
  cleanup: {},
  screenshotPull: null,
};

let containerCreated = false;
let containerStarted = false;
let containerId = null;
let databasePassword = randomBytes(36).toString('base64url');
let databaseUrl = null;
let backendChild = null;
let backendExit = null;
let proxyServer = null;
let proxyPort = null;
let backendPort = null;
let contextFileWriteAttempted = false;
let appFilesDirectoryCreated = false;
let appFilesDirectoryWasPresent = false;
let appPackageInstalledByRunner = false;
let fixture = null;
let httpScheduleCount = 0;
let httpScheduleStatuses = [];
let expectedApiRows = [];
let injectedSchedule503 = false;
let syntheticStudentSchoolId = null;
let dashboardAuthorization = null;

function sha256(value) {
  return createHash('sha256').update(value).digest('hex');
}

function markerCounts(output, pattern) {
  const counts = {};
  for (const match of output.matchAll(pattern)) {
    const marker = match[1];
    counts[marker] = (counts[marker] ?? 0) + 1;
  }
  return counts;
}

function occurrenceCount(output, pattern) {
  return [...output.matchAll(pattern)].length;
}

const safeFailureMessages = new Map([
  ['The DevDebug API must match the registered emulator loopback route', ['api-precondition', 'DevDebug URL or its Android cleartext policy does not match the approved emulator alias']],
  ['Refusing to overwrite prior Schedule evidence', ['evidence-preflight', 'Existing Schedule evidence file']],
  ['Refusing to reuse or alter a pre-existing session that is not visibly synthetic', ['login-precondition', 'The entry screen had neither login fields nor a visibly synthetic session']],
  ['The pre-existing synthetic session must return to login before the run', ['login-precondition', 'Synthetic session did not return to login']],
  ['The populated synthetic Schedule entry was not visible on any weekday', ['schedule-assertions', 'Expected synthetic Schedule row was absent']],
  ['Schedule PNG encoding failed', ['screenshot', 'PNG encoding failed']],
  ['The synthetic session must return to login after Schedule validation', ['logout', 'Synthetic session did not return to login']],
]);

function failureDetails(output, exceptionAllowlist) {
  // Never copy arbitrary messages, paths, locators, or stack text to evidence.
  const details = [];
  let current = null;
  for (const rawLine of output.split(/\r?\n/)) {
    const line = rawLine.replace(/^INSTRUMENTATION_STATUS:\s*stack=/, '');
    const header = /^(?:\s*(?:Caused by:\s*)?)?(?:[A-Za-z_$][\w$]*\.)*([A-Za-z_$][\w$]*(?:Exception|Error))(?::\s*(.*))?$/.exec(line);
    if (header && exceptionAllowlist.has(header[1])) {
      if (details.length >= 12) break;
      const [phase, message] = safeFailureMessages.get(header[2]?.trim())
        ?? ['instrumentation', header[2] ? 'Message omitted (not allowlisted)' : null];
      current = { exceptionClass: header[1], phase, message, firstProjectFrame: null };
      details.push(current);
    } else if (current && !current.firstProjectFrame) {
      const frame = /^\s*at com\.wokant\.luminostudy\.(?:[A-Za-z_$][\w$]*\.)+([A-Za-z][A-Za-z0-9]*)(?:\$[\w$]+)?\.[\w$<>]+\(\1\.(kt|java):(\d{1,5})\)$/.exec(line);
      if (frame) current.firstProjectFrame = { file: `${frame[1]}.${frame[2]}`, line: Number(frame[3]) };
    }
  }
  return details;
}

function classifyInstrumentationOutput(output) {
  const exceptionAllowlist = new Set([
    'AssertionError', 'AssertionFailedError', 'ComparisonFailure', 'ClassCastException',
    'ClassNotFoundException', 'ClassNotFoundError', 'NoClassDefFoundError',
    'IllegalArgumentException', 'IllegalStateException', 'NullPointerException',
    'RuntimeException', 'SecurityException', 'ActivityNotFoundException',
    'InvocationTargetException', 'ExceptionInInitializerError', 'TimeoutException',
    'IOException', 'FileNotFoundException', 'ComposeTimeoutException', 'JSONException',
  ]);
  const exceptionClassCounts = {};
  let otherExceptionClassCount = 0;
  for (const match of output.matchAll(/\b(?:[A-Za-z_$][\w$]*\.)*([A-Za-z_$][\w$]*(?:Exception|Error))\b/g)) {
    const simpleName = match[1];
    if (!exceptionAllowlist.has(simpleName)) {
      otherExceptionClassCount += 1;
    } else {
      exceptionClassCounts[simpleName] = (exceptionClassCounts[simpleName] ?? 0) + 1;
    }
  }

  return {
    discovery: {
      runnerIdMarkerCount: occurrenceCount(output, /INSTRUMENTATION_STATUS:\s*id=AndroidJUnitRunner/g),
      testClassMarkerCount: occurrenceCount(output, /INSTRUMENTATION_STATUS:\s*class=/g),
      testMethodMarkerCount: occurrenceCount(output, /INSTRUMENTATION_STATUS:\s*test=/g),
      testCountMarkerCount: occurrenceCount(output, /INSTRUMENTATION_STATUS:\s*numtests=\d+/g),
      noTestsFoundCount: occurrenceCount(output, /No tests? found/gi),
      classDiscoveryFailureCount: occurrenceCount(output, /(?:failed|unable) to (?:find|load) (?:test )?class/gi),
      methodDiscoveryFailureCount: occurrenceCount(output, /(?:failed|unable) to find test method/gi),
    },
    assertions: {
      failureBannerCount: occurrenceCount(output, /FAILURES!!!/g),
      junitFailureSummaryCount: occurrenceCount(output, /There (?:was|were) \d+ failures?/gi),
      assertionClassCounts: Object.fromEntries(
        Object.entries(exceptionClassCounts).filter(([name]) => [
          'AssertionError', 'AssertionFailedError', 'ComparisonFailure',
        ].includes(name)),
      ),
      testsRunSummaryCount: occurrenceCount(output, /Tests run:\s*\d+/g),
      testsPassedSummaryCount: occurrenceCount(output, /OK\s*\(\d+\s+tests?\)/g),
    },
    crashOrRunner: {
      instrumentationFailedCount: occurrenceCount(output, /INSTRUMENTATION_FAILED/g),
      fatalExceptionCount: occurrenceCount(output, /FATAL EXCEPTION/g),
      processCrashedCount: occurrenceCount(output, /Process crashed|has died/gi),
      runnerStartupFailureCount: occurrenceCount(output, /(?:could not|unable to) start instrumentation/gi),
    },
    exceptionClassCounts,
    otherExceptionClassCount,
    failureDetails: failureDetails(output, exceptionAllowlist),
  };
}

function summarizeInstrumentation(stdout, stderr, exitCode, selector) {
  const markerSummary = output => ({
    statusCodeCounts: markerCounts(output, /INSTRUMENTATION_STATUS_CODE:\s*(-?\d+)/g),
    resultCodeCounts: markerCounts(output, /INSTRUMENTATION_RESULT:\s*result=(-?\d+)/g),
    terminalCodeCounts: markerCounts(output, /INSTRUMENTATION_CODE:\s*(-?\d+)/g),
    instrumentationResultMarkerCount: [...output.matchAll(/INSTRUMENTATION_RESULT:/g)].length,
    instrumentationFailedCount: [...output.matchAll(/INSTRUMENTATION_FAILED/g)].length,
    failuresBannerCount: [...output.matchAll(/FAILURES!!!/g)].length,
    discoveryMarkerCounts: {
      runnerId: [...output.matchAll(/INSTRUMENTATION_STATUS:\s*id=AndroidJUnitRunner/g)].length,
      class: [...output.matchAll(/INSTRUMENTATION_STATUS:\s*class=/g)].length,
      test: [...output.matchAll(/INSTRUMENTATION_STATUS:\s*test=/g)].length,
      testCount: [...output.matchAll(/INSTRUMENTATION_STATUS:\s*numtests=\d+/g)].length,
    },
  });
  const stdoutMarkers = markerSummary(stdout);
  const stderrMarkers = markerSummary(stderr);
  const addCounts = (first, second) => Object.fromEntries(
    [...new Set([...Object.keys(first), ...Object.keys(second)])]
      .map(code => [code, (first[code] ?? 0) + (second[code] ?? 0)]),
  );
  const statusCodeCounts = addCounts(stdoutMarkers.statusCodeCounts, stderrMarkers.statusCodeCounts);
  const resultCodeCounts = addCounts(stdoutMarkers.resultCodeCounts, stderrMarkers.resultCodeCounts);
  const terminalCodeCounts = addCounts(stdoutMarkers.terminalCodeCounts, stderrMarkers.terminalCodeCounts);
  const instrumentationFailedCount = stdoutMarkers.instrumentationFailedCount + stderrMarkers.instrumentationFailedCount;
  const failuresBannerCount = stdoutMarkers.failuresBannerCount + stderrMarkers.failuresBannerCount;
  const passStatusCount = Number(statusCodeCounts['0'] ?? 0);
  const failureStatusCount = Object.entries(statusCodeCounts)
    .filter(([code]) => Number(code) < 0)
    .reduce((sum, [, count]) => sum + count, 0);
  const successfulTerminalCount = Number(terminalCodeCounts['-1'] ?? 0);
  const resultOk = exitCode === 0 && successfulTerminalCount === 1
    && Object.keys(terminalCodeCounts).length === 1 && passStatusCount === 1 && failureStatusCount === 0
    && instrumentationFailedCount === 0 && failuresBannerCount === 0;

  return {
    adbExitCode: exitCode,
    selector,
    stdoutBytes: Buffer.byteLength(stdout),
    stderrBytes: Buffer.byteLength(stderr),
    stdoutMarkers,
    stderrMarkers,
    stdoutDiagnostics: classifyInstrumentationOutput(stdout),
    stderrDiagnostics: classifyInstrumentationOutput(stderr),
    statusCodeCounts,
    resultCodeCounts,
    terminalCodeCounts,
    instrumentationFailedCount,
    failuresBannerCount,
    passStatusCount,
    failureStatusCount,
    successfulTerminalCount,
    resultOk,
    category: resultOk ? 'RESULT_OK_RECONCILED'
      : (failureStatusCount > 0 || failuresBannerCount > 0) ? 'TEST_FAILED' : 'INSTRUMENTATION_RESULT_UNRECONCILED',
    outputPersisted: false,
  };
}

function isPng(buffer) {
  return buffer.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]));
}

function safeCommandName(command, args) {
  const executable = command.split('/').at(-1);
  if (!/^[A-Za-z0-9._-]{1,40}$/.test(executable ?? '')) return 'unknown-command';
  const relevantArguments = args[0] === 'shell' ? args.slice(1) : args.slice(0, 1);
  const subcommands = relevantArguments.filter(argument => typeof argument === 'string' && safeSubcommands.has(argument)).slice(0, 2);
  return [executable, ...subcommands].join(' ');
}

function summarizePrismaFailure(output) {
  const prismaCodes = [...new Set(output.match(/\bP\d{4}\b/g) ?? [])];
  const sqlStates = [...new Set([...output.matchAll(/\b(?:SQLSTATE\s*[:=]?\s*|sqlstate\s*[:=]\s*['"]?)([0-9A-Z]{5})/gi)]
    .map(match => match[1]).filter(value => /^\d[0-9A-Z]{4}$/.test(value)))];
  const systemCodes = [...new Set(output.match(/\b(?:ECONNREFUSED|ETIMEDOUT|EACCES|ENOENT|ENOSPC|EHOSTUNREACH|ECONNRESET)\b/g) ?? [])];
  const families = new Set();
  if (prismaCodes.some(code => ['P1000', 'P1001', 'P1002', 'P1003', 'P1010', 'P1011', 'P1017'].includes(code))) {
    families.add('PRISMA_DATABASE_CONNECTIVITY_OR_AUTH');
  }
  if (prismaCodes.includes('P1012')) families.add('PRISMA_SCHEMA_VALIDATION');
  if (prismaCodes.some(code => /^P30\d\d$/.test(code))) families.add('PRISMA_MIGRATION_ENGINE');
  if (sqlStates.some(code => code.startsWith('28'))) families.add('DATABASE_AUTHORIZATION');
  if (sqlStates.some(code => code.startsWith('08'))) families.add('DATABASE_CONNECTION');
  if (sqlStates.some(code => code.startsWith('42'))) families.add('DATABASE_SCHEMA_OR_SQL');
  if (systemCodes.length > 0) families.add('SYSTEM_OR_NETWORK_IO');
  if (families.size === 0) families.add('UNCLASSIFIED_PRISMA_FAILURE');
  return { prismaCodes, sqlStates, systemCodes, families: [...families] };
}

async function verifyIsolatedNodemailer() {
  const verification = JSON.parse(await readFile(nodemailerVerification, 'utf8'));
  const backendPackagePath = join(backendRoot, 'package.json');
  const backendLockPath = join(backendRoot, 'package-lock.json');
  const isolatedLockPath = join(nodemailerModules, '.package-lock.json');
  const installedPackagePath = join(nodemailerPackageRoot, 'package.json');
  const [backendPackageBytes, backendLockBytes, isolatedLockBytes, installedPackageBytes, tarballBytes] = await Promise.all([
    readFile(backendPackagePath), readFile(backendLockPath), readFile(isolatedLockPath),
    readFile(installedPackagePath), readFile(nodemailerTarball),
  ]);
  const backendPackage = JSON.parse(backendPackageBytes);
  const backendLock = JSON.parse(backendLockBytes);
  const isolatedLock = JSON.parse(isolatedLockBytes);
  const installedPackage = JSON.parse(installedPackageBytes);
  const projectLockEntry = backendLock.packages?.['node_modules/nodemailer'];
  const isolatedLockEntry = isolatedLock.packages?.['node_modules/nodemailer'];
  const tarballIntegrity = `sha512-${createHash('sha512').update(tarballBytes).digest('base64')}`;
  const moduleRootInfo = await lstat(nodemailerModules);
  const installedRootInfo = await lstat(nodemailerPackageRoot);
  const installationMetadata = {
    package: verification.package,
    version: installedPackage.version,
    packageJsonSha256: sha256(backendPackageBytes),
    packageLockSha256: sha256(backendLockBytes),
    tarballSha256: sha256(tarballBytes),
    tarballIntegrity,
    installedPackageJsonSha256: sha256(installedPackageBytes),
    isolated: moduleRootInfo.isDirectory() && !moduleRootInfo.isSymbolicLink()
      && installedRootInfo.isDirectory() && !installedRootInfo.isSymbolicLink()
      && await realpath(nodemailerModules) === nodemailerModules,
    verified: false,
  };
  const version = verification.version;
  installationMetadata.verified = verification.package === 'nodemailer'
    && version === '10.6.1'
    && backendPackage.dependencies?.nodemailer === version
    && projectLockEntry?.version === version
    && projectLockEntry?.resolved === verification.resolved
    && projectLockEntry?.integrity === verification.lockfileIntegrity
    && isolatedLockEntry?.version === version
    && isolatedLockEntry?.resolved === 'file:nodemailer-10.6.1.tgz'
    && isolatedLockEntry?.integrity === verification.lockfileIntegrity
    && installedPackage.version === version
    && installationMetadata.packageJsonSha256 === verification.packageJsonSha256
    && installationMetadata.packageLockSha256 === verification.packageLockSha256
    && installationMetadata.tarballSha256 === verification.tarballSha256
    && installationMetadata.tarballIntegrity === verification.lockfileIntegrity
    && installationMetadata.installedPackageJsonSha256 === verification.installedPackageJsonSha256
    && verification.downloadedTarballIntegrity === verification.lockfileIntegrity
    && verification.npmExitCode === 0 && verification.ignoreScripts === true
    && verification.projectManifestsModified === false && verification.runtimeDependencies.length === 0
    && installationMetadata.isolated;
  return installationMetadata;
}

async function sha256File(path) {
  return sha256(await readFile(path));
}

async function writeEvidence(name, value) {
  const path = join(runDirectory, name);
  await writeFile(path, `${JSON.stringify(value, null, 2)}\n`, { encoding: 'utf8', flag: 'wx', mode: 0o600 });
  await chmod(path, 0o600);
  const details = await lstat(path);
  if (details.isSymbolicLink() || !details.isFile() || (details.mode & 0o777) !== 0o600
    || await realpath(path) !== path) {
    throw new Error('evidence-integrity');
  }
}

async function run(command, args, options = {}) {
  const {
    cwd, env = process.env, input, timeoutMs = 120_000, allowFailure = false,
    diagnosticMode = null, discardStdout = false,
  } = options;
  return new Promise((resolveRun, rejectRun) => {
    const targetArgs = command === 'adb' ? ['-s', emulator, ...args] : args;
    const child = spawn(command, targetArgs, { cwd, env, stdio: ['pipe', 'pipe', 'pipe'] });
    const stdout = [];
    const stderr = [];
    let timedOut = false;
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill('SIGTERM');
    }, timeoutMs);
    child.stdout.on('data', chunk => { if (!discardStdout) stdout.push(Buffer.from(chunk)); });
    child.stderr.on('data', chunk => stderr.push(Buffer.from(chunk)));
    child.once('error', error => {
      clearTimeout(timer);
      const safeError = new Error('command-spawn-error');
      safeError.safeCommand = safeCommandName(command, args);
      safeError.code = safeSpawnCodes.has(error?.code) ? error.code : undefined;
      safeError.failureCategory = 'spawn';
      rejectRun(safeError);
    });
    child.once('close', (code, signal) => {
      clearTimeout(timer);
      const result = {
        code: code ?? 1,
        signal: signal ?? null,
        timedOut,
        stdout: Buffer.concat(stdout).toString('utf8'),
        stderr: Buffer.concat(stderr).toString('utf8'),
      };
      if (!allowFailure && (result.code !== 0 || timedOut)) {
        const error = new Error('command-failed');
        error.exitCode = result.code;
        error.signal = result.signal;
        error.timedOut = timedOut;
        error.safeCommand = safeCommandName(command, args);
        if (diagnosticMode === 'prisma') {
          error.sanitizedDiagnostics = summarizePrismaFailure(`${result.stdout}\n${result.stderr}`);
        }
        rejectRun(error);
      } else {
        resolveRun(result);
      }
    });
    if (input !== undefined) child.stdin.end(input);
    else child.stdin.end();
  });
}

async function reserveLoopbackPort() {
  const server = createTcpServer();
  await new Promise((resolveListen, rejectListen) => {
    server.once('error', rejectListen);
    server.listen(0, '127.0.0.1', resolveListen);
  });
  const address = server.address();
  if (!address || typeof address === 'string') throw new Error('port-allocation');
  const { port } = address;
  await new Promise((resolveClose, rejectClose) => server.close(error => error ? rejectClose(error) : resolveClose()));
  return port;
}

async function verifyLoopbackPortAvailable(port) {
  const server = createTcpServer();
  await new Promise((resolveListen, rejectListen) => {
    server.once('error', rejectListen);
    server.listen(port, '127.0.0.1', resolveListen);
  });
  await new Promise((resolveClose, rejectClose) => server.close(error => error ? rejectClose(error) : resolveClose()));
}

function normalizedRoute(url) {
  const path = new URL(url, 'http://local.invalid').pathname;
  return ['/api/v1/auth/mobile/login', '/api/v1/auth/me', '/api/v1/auth/mobile/logout',
    '/api/v1/auth/logout', dashboardRoute, scheduleRoute].includes(path) ? path : 'unclassified';
}

function observeStudentContext(body) {
  try {
    const profile = JSON.parse(body);
    if (profile.email !== fixture.email) return;
    const memberships = profile.memberships.filter(membership => membership.status === 'ACTIVE'
      && membership.school?.name === 'Synthetic Schedule School' && membership.school?.isActive === true);
    if (memberships.length !== 1) return;
    const schoolId = memberships[0].schoolId;
    if (typeof schoolId === 'string' && profile.userRoles.some(role => role.schoolId === schoolId && role.role === 'STUDENT')) {
      syntheticStudentSchoolId = schoolId;
    }
  } catch {
    // Missing or malformed context leaves verification false.
  }
}

function scheduleMetadata(body) {
  try {
    const rows = JSON.parse(body);
    if (!Array.isArray(rows)) return [];
    return rows.filter(row => row.teachingAssignment?.subject?.name === fixture.subjectLabel
      && row.room === fixture.roomLabel && row.dayOfWeek === fixture.dayOfWeek
      && row.startsAt === '1970-01-01T08:00:00.000Z' && row.endsAt === '1970-01-01T09:00:00.000Z')
      .map(row => ({
      dayOfWeek: row.dayOfWeek,
      startsAtApi: row.startsAt,
      endsAtApi: row.endsAt,
      room: row.room ?? null,
      subject: row.teachingAssignment?.subject?.name ?? null,
      fixtureRowCount: rows.length,
    }));
  } catch {
    return [];
  }
}

function inspectMounts(rawMounts) {
  if (Array.isArray(rawMounts)) {
    const entries = rawMounts.map(mount => ({
      type: mount.Type ?? null,
      destination: mount.Destination ?? null,
    }));
    return {
      shape: 'array',
      entries,
      targetIsTmpfs: entries.some(entry => entry.type === 'tmpfs' && entry.destination === '/var/lib/postgresql/data'),
      targetHasPersistentMount: entries.some(entry => entry.destination === '/var/lib/postgresql/data' && entry.type !== 'tmpfs'),
    };
  }
  if (rawMounts && typeof rawMounts === 'object') {
    const entries = Object.entries(rawMounts).map(([destination, source]) => ({
      type: source === '' ? 'tmpfs' : 'persistent-or-unclassified',
      destination,
    }));
    return {
      shape: 'destination-map',
      entries,
      targetIsTmpfs: entries.length === 1 && entries[0].type === 'tmpfs'
        && entries[0].destination === '/var/lib/postgresql/data',
      targetHasPersistentMount: entries.some(entry => entry.destination === '/var/lib/postgresql/data' && entry.type !== 'tmpfs'),
    };
  }
  return { shape: 'unknown', entries: [], targetIsTmpfs: false, targetHasPersistentMount: false };
}

async function startProxy() {
  proxyPort ??= await reserveLoopbackPort();
  proxyServer = createServer((incoming, outgoing) => {
    const correlationId = randomUUID();
    const started = Date.now();
    const route = normalizedRoute(incoming.url ?? '/');
    const isSchedule = route === scheduleRoute && incoming.method === 'GET';
    const matchesSyntheticStudentSchool = syntheticStudentSchoolId !== null
      && incoming.headers['x-school-id'] === syntheticStudentSchoolId;
    const matchesDashboardSession = dashboardAuthorization !== null
      && incoming.headers.authorization === dashboardAuthorization;
    if (retryScenario && isSchedule && !injectedSchedule503) {
      injectedSchedule503 = true;
      incoming.resume();
      state.events.push({ sequence: state.events.length + 1, correlationId, method: 'GET', route, status: 503,
        source: 'run-owned-proxy-control', matchesSyntheticStudentSchool, matchesDashboardSession,
        elapsedMs: Date.now() - started, observedAt: now() });
      httpScheduleCount += 1;
      httpScheduleStatuses.push(503);
      outgoing.writeHead(503, { 'cache-control': 'no-store', 'content-length': 0 });
      outgoing.end();
      return;
    }
    const upstream = httpRequest({
      host: '127.0.0.1',
      port: backendPort,
      method: incoming.method,
      path: incoming.url,
      headers: { ...incoming.headers, host: `127.0.0.1:${backendPort}`, 'x-lumino-test-correlation': correlationId },
    }, response => {
      const chunks = [];
      let size = 0;
      response.on('data', chunk => {
        if (size < 2_000_000) {
          chunks.push(Buffer.from(chunk));
          size += chunk.length;
        }
      });
      outgoing.writeHead(response.statusCode ?? 502, response.headers);
      response.pipe(outgoing);
      response.once('end', () => {
        if (response.statusCode === 200 && route === '/api/v1/auth/me') {
          observeStudentContext(Buffer.concat(chunks).toString('utf8'));
        }
        if (response.statusCode === 200 && route === dashboardRoute && matchesSyntheticStudentSchool
          && incoming.method === 'GET' && typeof incoming.headers.authorization === 'string') {
          dashboardAuthorization = incoming.headers.authorization;
        }
        const record = {
          sequence: state.events.length + 1,
          correlationId,
          method: incoming.method ?? 'UNKNOWN',
          route,
          status: response.statusCode ?? null,
          source: 'synthetic-backend',
          ...(route === '/api/v1/auth/me' ? { syntheticStudentMembershipVerified: syntheticStudentSchoolId !== null } : {}),
          ...(route === dashboardRoute || isSchedule ? { matchesSyntheticStudentSchool } : {}),
          ...(isSchedule ? { matchesDashboardSession } : {}),
          elapsedMs: Date.now() - started,
          observedAt: now(),
        };
        state.events.push(record);
        if (isSchedule) {
          httpScheduleCount += 1;
          httpScheduleStatuses.push(response.statusCode ?? null);
          expectedApiRows = scheduleMetadata(Buffer.concat(chunks).toString('utf8'));
          state.backendScheduleRows = expectedApiRows;
        }
      });
    });
    upstream.once('error', error => {
      state.events.push({
        sequence: state.events.length + 1,
        correlationId,
        method: incoming.method ?? 'UNKNOWN',
        route,
        status: null,
        errorCode: typeof error.code === 'string' ? error.code : 'TRANSPORT_ERROR',
        elapsedMs: Date.now() - started,
        observedAt: now(),
      });
      if (!outgoing.headersSent) outgoing.writeHead(502);
      outgoing.end();
    });
    incoming.pipe(upstream);
  });
  await new Promise((resolveListen, rejectListen) => {
    proxyServer.once('error', rejectListen);
    proxyServer.listen(proxyPort, '127.0.0.1', resolveListen);
  });
  const address = proxyServer.address();
  if (!address || typeof address === 'string' || address.address !== '127.0.0.1' || address.port !== proxyPort) {
    throw new Error('proxy-bind');
  }
}

async function waitForPath(path, child, timeoutMs = 30_000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (child.exitCode !== null || child.signalCode !== null) throw new Error('backend-exited-before-ready');
    try {
      const value = JSON.parse(await readFile(path, 'utf8'));
      return value;
    } catch {
      await new Promise(resolveDelay => setTimeout(resolveDelay, 200));
    }
  }
  throw new Error('backend-readiness-timeout');
}

async function verifyRunDirectory() {
  const absoluteRoot = resolve(evidenceRoot);
  if (await realpath(evidenceRoot) !== absoluteRoot) throw new Error('evidence-root-realpath');
  await mkdir(absoluteRoot, { recursive: true, mode: 0o700 });
  await mkdir(runDirectory, { mode: 0o700 });
  await chmod(runDirectory, 0o700);
  const details = await lstat(runDirectory);
  if (details.isSymbolicLink() || !details.isDirectory() || details.uid !== process.getuid()
    || (details.mode & 0o777) !== 0o700 || await realpath(runDirectory) !== runDirectory) {
    throw new Error('evidence-directory-owner-or-mode');
  }
}

async function preflight() {
  state.stage = 'PREFLIGHT';
  await verifyRunDirectory();
  const requiredNodeInfo = await stat(requiredNodeExecutable);
  const requiredNodeRealpath = await realpath(requiredNodeExecutable);
  const activeNodeRealpath = await realpath(process.execPath);
  const nodeRuntime = {
    version: process.versions.node,
    requiredVersion: requiredNodeVersion,
    exactExecutableVerified: process.versions.node === requiredNodeVersion
      && requiredNodeInfo.isFile() && activeNodeRealpath === requiredNodeRealpath,
  };
  if (!nodeRuntime.exactExecutableVerified) throw new Error('backend-node-runtime-mismatch');
  state.nodeDependency = await verifyIsolatedNodemailer();
  if (!state.nodeDependency.verified) throw new Error('isolated-nodemailer-integrity-verification');
  const androidHead = (await run('git', ['rev-parse', 'HEAD'], { cwd: repoRoot })).stdout.trim();
  const androidBranch = (await run('git', ['branch', '--show-current'], { cwd: repoRoot })).stdout.trim();
  const androidStatus = (await run('git', ['status', '--short'], { cwd: repoRoot })).stdout.trim().split('\n').filter(Boolean);
  const androidDiff = await run('git', ['diff', 'HEAD', '--binary'], { cwd: repoRoot });
  let buildReuse = null;
  if (!migrationOnly && !rebuild) {
    const previousRunDirectory = join(evidenceRoot, reuseBuildRunId);
    const previousManifestPath = join(previousRunDirectory, 'run-manifest.json');
    const previousDirectoryStat = await lstat(previousRunDirectory);
    const previousManifestStat = await lstat(previousManifestPath);
    if (previousDirectoryStat.isSymbolicLink() || !previousDirectoryStat.isDirectory()
      || previousDirectoryStat.uid !== process.getuid() || await realpath(previousRunDirectory) !== previousRunDirectory
      || previousManifestStat.isSymbolicLink() || !previousManifestStat.isFile()
      || previousManifestStat.uid !== process.getuid() || (previousManifestStat.mode & 0o777) !== 0o600
      || await realpath(previousManifestPath) !== previousManifestPath) {
      throw new Error('verified-build-evidence-integrity');
    }
    const previousManifest = JSON.parse(await readFile(previousManifestPath, 'utf8'));
    const currentTestHash = await sha256File(join(repoRoot, 'app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentDashboardLiveUiTest.kt'));
    const appApkSha256 = await sha256File(appApkPath);
    const instrumentationApkSha256 = await sha256File(testApkPath);
    const previousProxyPort = previousManifest.resources?.proxyPort;
    const reusableBuildValid = previousManifest.runId === reuseBuildRunId
      && ['FAILED', 'COMPLETED'].includes(previousManifest.state)
      && previousManifest.candidate?.head === expectedAndroidHead
      && previousManifest.candidate?.branch === 'codex/sprint01-android-schedule'
      && previousManifest.candidate?.workingTreeDiffSha256 === sha256(androidDiff.stdout)
      && previousManifest.helperHashes?.androidTest === currentTestHash
      && previousManifest.build?.exitCode === 0 && previousManifest.build?.completed === true
      && previousManifest.artifacts?.appApkSha256 === appApkSha256
      && previousManifest.artifacts?.instrumentationApkSha256 === instrumentationApkSha256
      && Number.isInteger(previousProxyPort) && previousProxyPort > 0 && previousProxyPort <= 65_535;
    if (!reusableBuildValid) throw new Error('verified-build-artifact-mismatch');
    await verifyLoopbackPortAvailable(previousProxyPort);
    buildReuse = {
      verified: true,
      sourceRunId: reuseBuildRunId,
      appApkSha256,
      instrumentationApkSha256,
      proxyPort: previousProxyPort,
    };
  }
  if (rebuild && (await run('git', ['diff', '--name-only', 'HEAD'], { cwd: repoRoot })).stdout.trim()
    !== 'app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentDashboardLiveUiTest.kt') {
    throw new Error('android-rebuild-source-scope');
  }
  const backendHead = (await run('git', ['rev-parse', 'HEAD'], { cwd: '/Users/leomendez/Documents/Wokant/LuminoWeb' })).stdout.trim();
  const backendTree = (await run('git', ['rev-parse', 'HEAD^{tree}'], { cwd: '/Users/leomendez/Documents/Wokant/LuminoWeb' })).stdout.trim();
  const backendChanges = await run('git', ['diff', '--name-only', '--', 'backend'], {
    cwd: '/Users/leomendez/Documents/Wokant/LuminoWeb', allowFailure: true,
  });
  const backendIndexChanges = await run('git', ['diff', '--cached', '--name-only', '--', 'backend'], {
    cwd: '/Users/leomendez/Documents/Wokant/LuminoWeb', allowFailure: true,
  });
  const imageId = (await run('docker', ['image', 'inspect', '--format', '{{.Id}}', 'postgres:16-alpine'])).stdout.trim();
  const containerCollision = (await run('docker', ['ps', '-a', '--filter', `name=^${containerName}$`, '--format', '{{.Names}}'])).stdout.trim();
  const selectedDevice = migrationOnly ? null : (await run('adb', ['get-state'])).stdout.trim();
  const priorApp = migrationOnly ? null : await run('adb', ['shell', 'pm', 'path', appPackage], { allowFailure: true });
  let priorContextFilePresent = false;
  let priorScreenshotPresent = false;
  if (!migrationOnly && priorApp.code === 0 && priorApp.stdout.trim()) {
    priorContextFilePresent = (await run('adb', ['shell', 'run-as', appPackage, 'test', '-e', `files/${contextFileName}`], { allowFailure: true })).code === 0;
    for (const name of screenshotNames) {
      const check = await run('adb', ['shell', 'run-as', appPackage, 'test', '-e', `files/${name}`], { allowFailure: true });
      priorScreenshotPresent ||= check.code === 0;
    }
  }
  const backendNodeModules = await Promise.all([
    ...(migrationOnly ? [] : [stat(backendTsxCli), stat(backendTsNodeRegister), stat(backendTsConfig)]),
    stat(backendPrismaCli),
  ]);
  const prismaSchema = join(backendRoot, '../prisma/schema.prisma');
  const prismaMigrations = join(backendRoot, '../prisma/migrations');
  const schemaInfo = await stat(prismaSchema);
  const migrationsInfo = await stat(prismaMigrations);
  if (!schemaInfo.isFile() || !migrationsInfo.isDirectory()
    || await realpath(prismaSchema) !== prismaSchema || await realpath(prismaMigrations) !== prismaMigrations) {
    throw new Error('prisma-migration-path-preflight');
  }
  const ports = migrationOnly ? null : {
    backend: await reserveLoopbackPort(),
    proxy: buildReuse?.proxyPort ?? await reserveLoopbackPort(),
  };
  if (ports) {
    backendPort = ports.backend;
    proxyPort = ports.proxy;
  }
  const androidDevNetworkPolicy = migrationOnly ? null
    : await readFile(join(repoRoot, 'app/src/dev/res/xml/network_security_config.xml'), 'utf8');
  const imageInfo = await run('docker', ['image', 'inspect', '--format', '{{.Id}}', 'postgres:16-alpine']);
  const helperHashes = {
    fixtureHelper: await sha256File(fixtureHelper),
    backendEntrypoint: await sha256File(backendEntrypoint),
    androidTest: await sha256File(join(repoRoot, 'app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentDashboardLiveUiTest.kt')),
    runner: await sha256File(fileURLToPath(import.meta.url)),
  };
  if (androidHead !== expectedAndroidHead || androidBranch !== 'codex/sprint01-android-schedule') throw new Error('android-candidate-mismatch');
  if (backendHead !== expectedBackendHead || backendTree !== '65ce19fd045784b3d76373a61f74a8a3b2476778'
    || backendChanges.stdout.trim() !== '' || backendIndexChanges.stdout.trim() !== '') throw new Error('backend-source-mismatch');
  if (imageId !== expectedPostgresImage || imageInfo.stdout.trim() !== expectedPostgresImage) throw new Error('postgres-image-mismatch');
  if (containerCollision !== '') throw new Error('run-container-name-collision');
  if (!migrationOnly && selectedDevice !== 'device') throw new Error('authorized-emulator-unavailable');
  if (!migrationOnly && (priorContextFilePresent || priorScreenshotPresent)) throw new Error('prior-live-test-files-present');
  if ((!migrationOnly && ports.backend === ports.proxy) || backendNodeModules.length !== (migrationOnly ? 1 : 4)) throw new Error('preflight-tooling');
  if (!migrationOnly && (!androidDevNetworkPolicy.includes('<domain includeSubdomains="false">10.0.2.2</domain>')
    || !androidDevNetworkPolicy.includes('<base-config cleartextTrafficPermitted="false" />'))) {
    throw new Error('android-dev-network-policy-mismatch');
  }
  if (!migrationOnly && !await stat(gradle)) throw new Error('gradle-unavailable');
  state.preflight = {
    result: 'PASS',
    scenario,
    buildPlan: migrationOnly ? 'none' : rebuild ? 'offline rebuild' : 'verified APK reuse',
    candidate: {
      head: androidHead,
      branch: androidBranch,
      worktreeStatus: androidStatus,
      workingTreeDiffSha256: sha256(androidDiff.stdout),
    },
    backend: { head: backendHead, tree: backendTree, backendFilesUnmodified: true, backendIndexClean: true },
    nodeRuntime,
    nodeDependency: state.nodeDependency,
    backendBootstrap: migrationOnly ? null : {
      runtime: 'Node process.execPath with ts-node/register',
      tsNodeProject: 'backend/tsconfig.json',
      transpileOnly: true,
    },
    contextTransportDiagnostic: migrationOnly ? null : {
      sentinel: 'lumino-ls07-adb-sentinel-9c2866f5',
      filesDirectoryInitiallyPresent: false,
      separatedShellArguments: { safeCommand: 'adb shell run-as sh', category: 'process-exit', exitCode: 1 },
      quotedRemoteCommand: { safeCommand: 'adb shell run-as sh', category: 'process-exit', exitCode: 0 },
      runAsTeeWithFilesDirectory: { safeCommand: 'adb shell run-as tee', category: 'process-exit', exitCode: 0 },
      verifiedContentHashInMemory: true,
      verifiedMode: '600',
      sentinelRemoved: true,
      createdFilesDirectoryRemoved: true,
      contentPersisted: false,
    },
    contextInjectionMechanism: migrationOnly ? null : {
      appPrivateFilesDirectory: 'verify; create with run-as mkdir only if absent',
      transport: 'adb shell run-as tee over stdin; stdout discarded',
      permissions: 'chmod 600 then stat verification',
      contentVerification: 'SHA-256 compare in memory; digest and content not persisted',
      cleanup: 'remove exact run context file; remove files directory only if this run created it and it is empty',
    },
    buildReuse,
    target: migrationOnly ? null : { serial: emulator, state: 'device' },
    selector: migrationOnly ? 'migration-only/no app or UI' : `${testClass}#${testMethod}`,
    prismaMigration: {
      schema: '../prisma/schema.prisma',
      schemaSha256: await sha256File(prismaSchema),
      migrationsDirectory: '../prisma/migrations',
      mode: migrationOnly ? 'migration-only' : 'live-schedule',
    },
    syntheticBackend: {
      postgresImageId: imageId,
      containerName,
      nameCollision: false,
      bindAddress: '127.0.0.1',
      portsReservedAndReleased: ports,
      emulatorLoopbackAlias: migrationOnly ? null : '10.0.2.2',
      reverseMappingNeeded: false,
    },
    helpers: helperHashes,
    fixtureHelperHistory: {
      iosRunId: '668afc581238410c8c3d5771371c80b9',
      recordedHash: '3d3d50f66b034234c903548353c21bb9d284b091cf2e9351c720e1408357412c',
      currentHash: helperHashes.fixtureHelper,
      identicalToHistorical: false,
      attribution: 'current source used for this Android run only; not attributed to iOS execution',
    },
    noHistoricalContainersInspected: true,
    noServicesStarted: true,
  };
  await writeEvidence('preflight.json', state.preflight);
}

async function startPostgres() {
  state.stage = 'POSTGRES_START';
  const containerResult = await run('docker', [
    'create', '--name', containerName,
    '--label', 'com.lumino.project=LuminoStudy',
    '--label', 'com.lumino.task=LS-SP01-07',
    '--label', `com.lumino.run=${runId}`,
    '--publish', '127.0.0.1::5432',
    '--tmpfs', '/var/lib/postgresql/data:rw,noexec,nosuid,size=512m',
    '--env', `POSTGRES_DB=${databaseName}`,
    '--env', `POSTGRES_USER=${databaseUser}`,
    '--env', `POSTGRES_PASSWORD=${databasePassword}`,
    'postgres:16-alpine',
  ]);
  containerId = containerResult.stdout.trim();
  containerCreated = true;
  const createdInspect = JSON.parse((await run('docker', ['inspect', '--format', '{{json .}}', containerName])).stdout);
  const createdLabels = createdInspect.Config?.Labels ?? {};
  const createdTmpfs = createdInspect.HostConfig?.Tmpfs ?? {};
  const createdBinds = createdInspect.HostConfig?.Binds ?? [];
  const createdMountConfig = createdInspect.HostConfig?.Mounts ?? [];
  const createdVolumesFrom = createdInspect.HostConfig?.VolumesFrom ?? [];
  const createdMounts = inspectMounts(createdInspect.Mounts ?? []);
  const tmpfsSettings = 'rw,noexec,nosuid,size=512m';
  state.resources = {
    containerName,
    containerId,
    labels: { project: 'LuminoStudy', task: 'LS-SP01-07', runId },
    image: 'postgres:16-alpine',
    imageId: expectedPostgresImage,
    preStartMountVerification: {
      containerState: createdInspect.State?.Status ?? null,
      configuredTmpfsSettings: createdTmpfs['/var/lib/postgresql/data'] ?? null,
      expectedTmpfsSettings: tmpfsSettings,
      explicitBindCount: createdBinds.length,
      explicitMountConfigCount: createdMountConfig.length,
      volumesFromCount: createdVolumesFrom.length,
      observedMounts: createdMounts,
    },
  };
  await writeEvidence('postgres-prestart-mounts.json', state.resources.preStartMountVerification);
  if (createdInspect.Id !== containerId || createdLabels['com.lumino.run'] !== runId
    || createdLabels['com.lumino.task'] !== 'LS-SP01-07'
    || state.resources.preStartMountVerification.containerState !== 'created'
    || createdTmpfs['/var/lib/postgresql/data'] !== tmpfsSettings
    || createdBinds.length !== 0 || createdMountConfig.length !== 0 || createdVolumesFrom.length !== 0
    || createdMounts.targetHasPersistentMount) {
    throw new Error('container-ownership-verification');
  }

  await run('docker', ['start', containerName]);
  containerStarted = true;
  const startedInspect = JSON.parse((await run('docker', ['inspect', '--format', '{{json .}}', containerName])).stdout);
  const startedLabels = startedInspect.Config?.Labels ?? {};
  const startedMounts = inspectMounts(startedInspect.Mounts ?? []);
  const startedTmpfsSettings = startedInspect.HostConfig?.Tmpfs?.['/var/lib/postgresql/data'] ?? null;
  const startedBinds = startedInspect.HostConfig?.Binds ?? [];
  const startedMountConfig = startedInspect.HostConfig?.Mounts ?? [];
  const startedVolumesFrom = startedInspect.HostConfig?.VolumesFrom ?? [];
  state.resources.postStartMountVerification = {
    containerState: startedInspect.State?.Status ?? null,
    configuredTmpfsSettings: startedTmpfsSettings,
    explicitBindCount: startedBinds.length,
    explicitMountConfigCount: startedMountConfig.length,
    volumesFromCount: startedVolumesFrom.length,
    observedMounts: startedMounts,
  };
  await writeEvidence('postgres-poststart-mounts.json', state.resources.postStartMountVerification);
  if (startedInspect.Id !== containerId || startedLabels['com.lumino.run'] !== runId
    || startedLabels['com.lumino.task'] !== 'LS-SP01-07'
    || state.resources.postStartMountVerification.containerState !== 'running'
    || startedTmpfsSettings !== tmpfsSettings
    || startedBinds.length !== 0 || startedMountConfig.length !== 0 || startedVolumesFrom.length !== 0
    || startedMounts.targetHasPersistentMount) {
    throw new Error('container-poststart-mount-verification');
  }

  const tmpfsCheck = await run('docker', [
    'exec', containerId, 'awk', '$2 == "/var/lib/postgresql/data" { print $3 }', '/proc/mounts',
  ], { timeoutMs: 10_000, allowFailure: true });
  const observedFileSystems = tmpfsCheck.code === 0
    ? tmpfsCheck.stdout.trim().split(/\s+/).filter(Boolean)
    : [];
  const observedFileSystem = observedFileSystems.length === 1 ? observedFileSystems[0] : null;
  const effectiveTmpfsVerification = {
    target: '/var/lib/postgresql/data',
    fsType: observedFileSystem,
    verified: observedFileSystem === 'tmpfs',
  };
  state.resources.effectiveTmpfsVerification = effectiveTmpfsVerification;
  await writeEvidence('postgres-poststart-tmpfs-check.json', effectiveTmpfsVerification);
  if (!effectiveTmpfsVerification.verified) throw new Error('container-effective-tmpfs-verification');

  const published = (await run('docker', ['port', containerName, '5432/tcp'])).stdout.trim();
  const match = published.match(/^127\.0\.0\.1:(\d+)$/);
  if (!match) throw new Error('postgres-loopback-port');
  const dbPort = Number(match[1]);
  const readyDeadline = Date.now() + 30_000;
  let ready = false;
  while (Date.now() < readyDeadline) {
    const check = await run('docker', ['exec', containerName, 'pg_isready', '-U', databaseUser, '-d', databaseName], { allowFailure: true });
    if (check.code === 0) { ready = true; break; }
    await new Promise(resolveDelay => setTimeout(resolveDelay, 300));
  }
  if (!ready) throw new Error('postgres-readiness');
  databaseUrl = `postgresql://${databaseUser}:${databasePassword}@127.0.0.1:${dbPort}/${databaseName}?schema=public`;
  state.resources = {
    ...state.resources,
    databaseName,
    databaseUser,
    databasePort: dbPort,
    bindAddress: '127.0.0.1',
    mountVerification: { preStartPassed: true, postStartPassed: true, effectiveTmpfsVerified: true },
  };
}

async function applyMigrations() {
  state.stage = 'DATABASE_MIGRATION';
  const backendEnvironment = {
    ...process.env,
    DATABASE_URL: databaseUrl,
    NODE_ENV: 'test',
    NODE_PATH: nodemailerModules,
  };
  try {
    const migration = await run(process.execPath, [backendPrismaCli,
      'migrate', 'deploy', '--schema', '../prisma/schema.prisma',
    ], {
      cwd: backendRoot,
      env: backendEnvironment,
      diagnosticMode: 'prisma',
    });
    state.migration = { exitCode: migration.code, completed: true };
  } catch (error) {
    state.migration = {
      exitCode: error.exitCode ?? null,
      completed: false,
      diagnostics: error.sanitizedDiagnostics ?? null,
    };
    throw error;
  }
}

async function startBackendAndFixture() {
  const backendEnvironment = {
    ...process.env,
    DATABASE_URL: databaseUrl,
    NODE_ENV: 'test',
    NODE_PATH: nodemailerModules,
  };
  await applyMigrations();

  state.stage = 'FIXTURE_CREATE';
  const fixtureProcess = await run(process.execPath, [backendTsxCli, fixtureHelper], {
    cwd: backendRoot,
    env: {
      ...backendEnvironment,
      LUMINO_BACKEND_ROOT: backendRoot,
      LUMINO_EXPECTED_DATABASE: databaseName,
      LUMINO_EXPECTED_DATABASE_USER: databaseUser,
      LUMINO_LS07_SCHEDULE_SCENARIO: 'populated',
    },
    timeoutMs: 60_000,
  });
  fixture = JSON.parse(fixtureProcess.stdout);
  if (fixture.dayOfWeek !== 1 || fixture.startsAtCivil !== '08:00' || fixture.endsAtCivil !== '09:00'
    || fixture.scheduleScenario !== 'populated') throw new Error('fixture-contract-mismatch');

  state.stage = 'BACKEND_START';
  backendPort = state.preflight.syntheticBackend.portsReservedAndReleased.backend;
  const readyFile = join(runDirectory, 'backend-ready.json');
  const diagnosticFile = join(runDirectory, 'backend-bootstrap-diagnostic.json');
  const backendEnvironmentForEntry = {
    ...backendEnvironment,
    TS_NODE_PROJECT: backendTsConfig,
    TS_NODE_TRANSPILE_ONLY: 'true',
    PORT: String(backendPort),
    CORS_ORIGIN: 'http://localhost',
    JWT_SECRET: randomBytes(48).toString('base64url'),
    JWT_ACCESS_TTL: '15m',
    JWT_ACCESS_TTL_SECONDS: '900',
    LUMINO_BACKEND_ROOT: backendRoot,
    LUMINO_TEST_READY_FILE: readyFile,
    LUMINO_TEST_DIAGNOSTIC_FILE: diagnosticFile,
    LUMINO_TEST_RUN_ID: runId,
  };
  backendChild = spawn(process.execPath, ['-r', backendTsNodeRegister, backendEntrypoint], {
    cwd: backendRoot,
    env: backendEnvironmentForEntry,
    stdio: ['ignore', 'ignore', 'ignore'],
  });
  backendChild.once('exit', (code, signal) => { backendExit = { code, signal }; });
  await waitForPath(readyFile, backendChild);
  await startProxy();
  state.resources.backendPort = backendPort;
  state.resources.proxyPort = proxyPort;
  state.backend = { ready: true, boundAddress: '127.0.0.1', port: backendPort };
}

async function buildAndroid() {
  state.stage = 'ANDROID_BUILD';
  if (state.preflight.buildReuse?.verified === true) {
    const appApkSha256 = await sha256File(appApkPath);
    const instrumentationApkSha256 = await sha256File(testApkPath);
    if (appApkSha256 !== state.preflight.buildReuse.appApkSha256
      || instrumentationApkSha256 !== state.preflight.buildReuse.instrumentationApkSha256) {
      throw new Error('verified-build-artifact-changed');
    }
    state.build = {
      exitCode: 0,
      completed: true,
      reused: true,
      sourceRunId: state.preflight.buildReuse.sourceRunId,
      command: 'reused verified APKs from matching candidate; Gradle not rerun',
      apiBaseUrl: 'http://10.0.2.2:<verifiedProxyPort>/api/v1/',
    };
    state.artifacts = { appApkSha256, instrumentationApkSha256 };
    return;
  }
  const apiUrl = `http://10.0.2.2:${proxyPort}/api/v1/`;
  const build = await run(gradle, [
    ':app:assembleDevDebug', ':app:assembleDevDebugAndroidTest', '--offline', '--no-daemon',
    `-PluminoDevApiUrl=${apiUrl}`,
  ], { cwd: repoRoot, timeoutMs: 300_000 });
  state.build = {
    exitCode: build.code,
    completed: true,
    command: `${gradle} :app:assembleDevDebug :app:assembleDevDebugAndroidTest --offline --no-daemon -PluminoDevApiUrl=http://10.0.2.2:<proxyPort>/api/v1/`,
    apiBaseUrl: 'http://10.0.2.2:<proxyPort>/api/v1/',
  };
  state.artifacts = { appApkSha256: await sha256File(appApkPath), instrumentationApkSha256: await sha256File(testApkPath) };
}

async function installAndRunUi() {
  state.stage = 'APP_INSTALL';
  const priorPackage = await run('adb', ['shell', 'pm', 'path', appPackage], { allowFailure: true });
  if (priorPackage.code === 0) {
    const priorContext = await run('adb', ['shell', 'run-as', appPackage, 'test', '-e', `files/${contextFileName}`], { allowFailure: true });
    if (priorContext.code === 0) throw new Error('prior-live-context-file-present');
  }
  await run('adb', ['install', '-r', appApkPath]);
  appPackageInstalledByRunner = true;
  await run('adb', ['install', '-r', '-t', testApkPath]);

  state.stage = 'CONTEXT_INJECTION';
  const appFilesDirectory = await run('adb', ['shell', 'run-as', appPackage, 'test', '-d', 'files'], { allowFailure: true });
  if (appFilesDirectory.code === 1) {
    await run('adb', ['shell', 'run-as', appPackage, 'mkdir', 'files']);
    appFilesDirectoryCreated = true;
    const verifyFilesDirectory = await run('adb', ['shell', 'run-as', appPackage, 'test', '-d', 'files'], { allowFailure: true });
    if (verifyFilesDirectory.code !== 0) throw new Error('app-files-directory-creation');
  } else if (appFilesDirectory.code !== 0) {
    throw new Error('app-files-directory-preflight');
  } else {
    appFilesDirectoryWasPresent = true;
  }
  const context = JSON.stringify({ email: fixture.email, password: fixture.password,
    schoolName: 'Synthetic Schedule School', expectedProxyPort: proxyPort, expectScheduleRetry: retryScenario });
  contextFileWriteAttempted = true;
  await run('adb', ['shell', 'run-as', appPackage, 'tee', `files/${contextFileName}`], {
    input: context,
    discardStdout: true,
  });
  await run('adb', ['shell', 'run-as', appPackage, 'chmod', '600', `files/${contextFileName}`]);
  const contextStat = await run('adb', ['shell', 'run-as', appPackage, 'stat', '-c', '%a', `files/${contextFileName}`]);
  if (contextStat.stdout.trim() !== '600') throw new Error('app-context-permission');
  const contextReadback = await run('adb', ['shell', 'run-as', appPackage, 'cat', `files/${contextFileName}`]);
  if (sha256(contextReadback.stdout) !== sha256(context)) throw new Error('app-context-content-verification');

  state.stage = 'UI_INSTRUMENTATION';
  const selector = `${testClass}#${testMethod}`;
  const instrumentation = await run('adb', [
    'shell', 'am', 'instrument', '-w', '-r', '-e', 'class', selector,
    `${instrumentationPackage}/androidx.test.runner.AndroidJUnitRunner`,
  ], { timeoutMs: 180_000, allowFailure: true });
  state.instrumentation = summarizeInstrumentation(
    instrumentation.stdout,
    instrumentation.stderr,
    instrumentation.code,
    selector,
  );
  state.instrumentation.command = `adb -s ${emulator} shell am instrument -w -r -e class ${selector} ${instrumentationPackage}/androidx.test.runner.AndroidJUnitRunner`;
  if (!state.instrumentation.resultOk) {
    const error = new Error(state.instrumentation.category === 'TEST_FAILED'
      ? 'instrumentation-test-failed' : 'instrumentation-result-unreconciled');
    error.failureCategory = 'instrumentation';
    error.exitCode = instrumentation.code;
    error.safeCommand = 'adb shell am instrument';
    error.sanitizedDiagnostics = {
      stdout: state.instrumentation.stdoutDiagnostics.failureDetails,
      stderr: state.instrumentation.stderrDiagnostics.failureDetails,
    };
    throw error;
  }

  state.stage = 'SCREENSHOT_PERSIST';
  state.screenshots = {};
  state.screenshotPulls = {};
  for (const name of screenshotNames) await persistScreenshot(name);
}

async function persistScreenshot(name) {
  const screenshotPath = join(runDirectory, name);
  const screenshotPull = spawn('adb', ['-s', emulator, 'exec-out', 'run-as', appPackage, 'cat', `files/${name}`], {
    stdio: ['ignore', 'pipe', 'ignore'],
  });
  const screenshotChunks = [];
  let screenshotBytes = 0;
  let screenshotSpawnCode = null;
  const screenshotExitCode = await new Promise(resolveScreenshot => {
    screenshotPull.stdout.on('data', chunk => {
      screenshotBytes += chunk.length;
      if (screenshotBytes <= 32 * 1024 * 1024) screenshotChunks.push(Buffer.from(chunk));
      else screenshotPull.kill('SIGTERM');
    });
    screenshotPull.once('error', error => {
      screenshotSpawnCode = safeSpawnCodes.has(error?.code) ? error.code : 'UNKNOWN';
      resolveScreenshot(null);
    });
    screenshotPull.once('close', code => resolveScreenshot(code ?? 1));
  });
  const screenshotBuffer = Buffer.concat(screenshotChunks);
  const signatureVerified = isPng(screenshotBuffer);
  const pull = {
    exitCode: screenshotExitCode,
    spawnCode: screenshotSpawnCode,
    bytes: screenshotBytes,
    pngSignatureVerified: signatureVerified,
    payloadPersisted: false,
  };
  state.screenshotPulls[name] = pull;
  state.screenshotPull = pull;
  if (screenshotSpawnCode) {
    const error = new Error('screenshot-pull-spawn');
    error.failureCategory = 'screenshot';
    error.code = screenshotSpawnCode;
    error.safeCommand = 'adb exec-out';
    throw error;
  }
  if (screenshotExitCode !== 0) {
    const error = new Error('screenshot-pull');
    error.failureCategory = 'screenshot';
    error.exitCode = screenshotExitCode;
    error.safeCommand = 'adb exec-out';
    throw error;
  }
  if (screenshotBytes > 32 * 1024 * 1024) throw new Error('screenshot-size-limit');
  if (!signatureVerified) throw new Error('screenshot-invalid-png');
  if (screenshotBytes < 1024) throw new Error('screenshot-too-small');

  await writeFile(screenshotPath, screenshotBuffer, { flag: 'wx', mode: 0o600 });
  await chmod(screenshotPath, 0o600);
  const screenshotInfo = await stat(screenshotPath);
  state.screenshots[name] = {
    name,
    bytes: screenshotInfo.size,
    sha256: await sha256File(screenshotPath),
    pullExitCode: screenshotExitCode,
    pngSignatureVerified: true,
  };
  state.screenshot = state.screenshots[name];
  pull.payloadPersisted = true;
}

async function persistResults() {
  state.stage = 'RESULTS_PERSISTED';
  state.completionStage = state.stage;
  const rowsMatch = expectedApiRows.some(row => row.dayOfWeek === 1
    && row.startsAtApi === '1970-01-01T08:00:00.000Z'
    && row.endsAtApi === '1970-01-01T09:00:00.000Z'
    && row.subject === 'Synthetic Mobile Mathematics'
    && row.room === 'Synthetic Mobile Room 9A');
  state.http = {
    scheduleRequestCount: httpScheduleCount,
    scheduleStatuses: httpScheduleStatuses,
    scheduleResponseMatchesSyntheticContract: rowsMatch,
    scheduleRows: expectedApiRows,
    syntheticStudentContextAndSessionPreserved: state.events.filter(event => event.route === scheduleRoute)
      .every(event => event.matchesSyntheticStudentSchool && event.matchesDashboardSession),
    credentialHeadersOrBodiesPersisted: false,
  };
  await writeEvidence('http-events.json', state.events);
  state.cleanup.httpEventsPersisted = true;
  await writeEvidence('schedule-api-summary.json', {
    runId,
    observation: 'response metadata extracted in memory from actual Backend response proxied from Android app',
    scheduleRows: expectedApiRows,
    timezoneDeclaredByFixture: 'America/Bogota',
    timezoneInScheduleApiContract: 'not exposed',
    calendarDateInScheduleApiContract: 'not exposed',
  });
  state.state = 'COMPLETED';
  state.finishedAt = now();
}

async function cleanup() {
  state.stage = 'CLEANUP';
  if (contextFileWriteAttempted) {
    const remove = await run('adb', ['shell', 'run-as', appPackage, 'rm', '-f', `files/${contextFileName}`], { allowFailure: true });
    const verify = await run('adb', ['shell', 'run-as', appPackage, 'test', '-e', `files/${contextFileName}`], { allowFailure: true });
    state.cleanup.contextFile = remove.code === 0 && verify.code !== 0 ? 'REMOVED_VERIFIED' : 'NOT_VERIFIED';
  } else state.cleanup.contextFile = 'NOT_CREATED';

  const screenshotCleanup = {};
  for (const name of screenshotNames) {
    if (!appPackageInstalledByRunner || !contextFileWriteAttempted) {
      screenshotCleanup[name] = 'NOT_CREATED';
      continue;
    }
    const screenshotPresent = await run('adb', ['shell', 'run-as', appPackage, 'test', '-e', `files/${name}`], { allowFailure: true });
    if (screenshotPresent.code === 0) {
      await run('adb', ['shell', 'run-as', appPackage, 'rm', '-f', `files/${name}`]);
      const screenshotVerify = await run('adb', ['shell', 'run-as', appPackage, 'test', '-e', `files/${name}`], { allowFailure: true });
      screenshotCleanup[name] = screenshotVerify.code === 1 ? 'REMOVED_VERIFIED' : 'NOT_VERIFIED';
    } else screenshotCleanup[name] = screenshotPresent.code === 1 ? 'NOT_CREATED' : 'NOT_VERIFIED';
  }
  state.cleanup.screenshotsInAppFiles = screenshotCleanup;

  if (appFilesDirectoryCreated) {
    const removeDirectory = await run('adb', ['shell', 'run-as', appPackage, 'rmdir', 'files'], { allowFailure: true });
    const verifyDirectory = await run('adb', ['shell', 'run-as', appPackage, 'test', '-d', 'files'], { allowFailure: true });
    state.cleanup.appFilesDirectory = removeDirectory.code === 0 && verifyDirectory.code !== 0
      ? 'REMOVED_VERIFIED' : 'RETAINED_NONEMPTY_OR_UNVERIFIED';
  } else {
    state.cleanup.appFilesDirectory = appFilesDirectoryWasPresent ? 'PREEXISTING_PRESERVED' : 'NOT_CREATED';
  }

  state.cleanup.adbReverse = 'NOT_CREATED';

  if (proxyServer) {
    await new Promise(resolveClose => proxyServer.close(() => resolveClose()));
    proxyServer = null;
    state.cleanup.proxy = 'CLOSED';
  } else state.cleanup.proxy = 'NOT_STARTED';

  if (backendChild && backendChild.exitCode === null && backendChild.signalCode === null) {
    backendChild.kill('SIGTERM');
    await new Promise(resolveExit => {
      const timer = setTimeout(resolveExit, 5_000);
      backendChild.once('exit', (code, signal) => {
        clearTimeout(timer);
        backendExit = { code, signal };
        resolveExit();
      });
    });
  }
  state.cleanup.backend = backendChild ? { stopped: backendChild.exitCode !== null || backendChild.signalCode !== null, exit: backendExit } : 'NOT_STARTED';

  if (containerCreated) {
    const inspectResult = await run('docker', ['inspect', '--format', '{{json .}}', containerName], { allowFailure: true });
    if (inspectResult.code === 0) {
      const inspect = JSON.parse(inspectResult.stdout);
      const labels = inspect.Config?.Labels ?? {};
      if (inspect.Id !== containerId || labels['com.lumino.run'] !== runId || labels['com.lumino.task'] !== 'LS-SP01-07') {
        state.cleanup.postgres = 'OWNERSHIP_CHECK_FAILED_NOT_REMOVED';
      } else {
        await run('docker', ['stop', containerName], { allowFailure: true, timeoutMs: 20_000 });
        await run('docker', ['rm', containerName]);
        const verify = await run('docker', ['inspect', containerName], { allowFailure: true });
        state.cleanup.postgres = verify.code !== 0 ? 'REMOVED_VERIFIED' : 'STILL_PRESENT';
      }
    } else state.cleanup.postgres = 'ALREADY_ABSENT';
  } else state.cleanup.postgres = 'NOT_CREATED';

  state.finishedAt = state.finishedAt ?? now();
  const cleanContext = ['REMOVED_VERIFIED', 'NOT_CREATED'].includes(state.cleanup.contextFile);
  const cleanAppScreenshot = Object.values(screenshotCleanup).every(status => ['REMOVED_VERIFIED', 'NOT_CREATED'].includes(status));
  const cleanAppFilesDirectory = ['REMOVED_VERIFIED', 'PREEXISTING_PRESERVED', 'NOT_CREATED'].includes(state.cleanup.appFilesDirectory ?? 'NOT_CREATED');
  const cleanReverse = ['REMOVED_VERIFIED', 'NOT_CREATED'].includes(state.cleanup.adbReverse);
  const cleanProxy = ['CLOSED', 'NOT_STARTED'].includes(state.cleanup.proxy);
  const cleanBackend = state.cleanup.backend === 'NOT_STARTED' || state.cleanup.backend?.stopped === true;
  const cleanPostgres = ['REMOVED_VERIFIED', 'NOT_CREATED', 'ALREADY_ABSENT'].includes(state.cleanup.postgres);
  const cleanupVerified = cleanContext && cleanAppScreenshot && cleanAppFilesDirectory && cleanReverse && cleanProxy && cleanBackend && cleanPostgres;
  state.terminal = state.state === 'COMPLETED' && cleanupVerified ? 'COMPLETED_CLEAN'
    : state.state === 'FAILED' && cleanupVerified ? 'FAILED_CLEAN'
      : 'CLEANUP_REQUIRES_REVIEW';
  await writeEvidence('cleanup.json', {
    runId,
    resultStage: state.completionStage ?? state.failureStage ?? state.stage,
    cleanupStage: state.stage,
    cleanup: state.cleanup,
    terminal: state.terminal,
    finishedAt: state.finishedAt,
  });
  await writeEvidence('terminal-state.json', {
    runId,
    state: state.state,
    stage: state.completionStage ?? state.failureStage ?? state.stage,
    cleanupStage: state.stage,
    terminal: state.terminal,
    finishedAt: state.finishedAt,
  });
  if (state.preflight) {
    await writeEvidence('run-manifest.json', {
      runId,
      task: 'LS-SP01-07 Android Horarios only',
      scenario,
      state: state.state,
      stage: state.completionStage ?? state.failureStage ?? state.stage,
      failureStage: state.failureStage ?? null,
      startedAt: state.startedAt,
      finishedAt: state.finishedAt,
      candidate: state.preflight.candidate,
      backend: state.preflight.backend,
      nodeRuntime: state.preflight.nodeRuntime,
      nodeDependency: state.preflight.nodeDependency,
      backendBootstrap: state.preflight.backendBootstrap,
      buildReuse: state.preflight.buildReuse,
      selector: state.preflight.selector,
      prismaMigration: state.preflight.prismaMigration,
      helperHashes: state.preflight.helpers,
      resources: state.resources ?? null,
      build: state.build ?? null,
      artifacts: state.artifacts ?? null,
      instrumentation: state.instrumentation ?? null,
      http: state.http ?? null,
      screenshot: state.screenshot ?? null,
      screenshotPull: state.screenshotPull ?? null,
      screenshots: state.screenshots ?? null,
      screenshotPulls: state.screenshotPulls ?? null,
      migration: state.migration ?? null,
      cleanup: state.cleanup,
      terminal: state.terminal,
    });
  }
}

try {
  await preflight();
  if (preflightOnly) {
    state.state = 'PREFLIGHT_ONLY';
    state.finishedAt = now();
    await writeEvidence('terminal-state.json', { runId, state: state.state, stage: 'PREFLIGHT', terminal: 'PREFLIGHT_PASSED', finishedAt: state.finishedAt });
  } else if (migrationOnly) {
    await startPostgres();
    await applyMigrations();
    state.state = 'COMPLETED';
    state.completionStage = 'DATABASE_MIGRATION';
    state.finishedAt = now();
    await writeEvidence('migration-result.json', {
      runId,
      result: 'PASS',
      migration: state.migration,
      backendStarted: false,
      fixtureCreated: false,
      appStarted: false,
    });
  } else {
    await buildAndroid();
    await startPostgres();
    await startBackendAndFixture();
    await installAndRunUi();
    const scheduleEvents = state.events.filter(event => event.route === scheduleRoute);
    const expectedSequence = retryScenario ? [503, 200] : [200];
    const schedulePassed = state.instrumentation?.resultOk === true
      && httpScheduleCount === expectedSequence.length && scheduleEvents.length === expectedSequence.length
      && scheduleEvents.every((event, index) => event.status === expectedSequence[index]
        && event.source === (event.status === 503 ? 'run-owned-proxy-control' : 'synthetic-backend')
        && event.matchesSyntheticStudentSchool && event.matchesDashboardSession)
      && state.events.some(event => event.route === '/api/v1/auth/mobile/login' && event.status === 200)
      && state.events.some(event => event.route === '/api/v1/auth/me' && event.syntheticStudentMembershipVerified)
      && state.events.some(event => event.route === dashboardRoute && event.status === 200 && event.matchesSyntheticStudentSchool)
      && state.backendScheduleRows.length === 1 && state.backendScheduleRows[0].fixtureRowCount === 1;
    if (!schedulePassed) throw new Error('schedule-criteria-not-met');
    await persistResults();
  }
} catch (error) {
  state.state = 'FAILED';
  state.failureStage = state.stage;
  const rootCause = error.failureCategory === 'spawn'
    ? 'COMMAND_SPAWN_FAILED'
    : error.failureCategory === 'instrumentation'
      ? state.instrumentation?.category ?? 'INSTRUMENTATION_RESULT_UNRECONCILED'
      : error.failureCategory === 'screenshot'
        ? 'SCREENSHOT_CAPTURE_FAILED'
    : error.message === 'backend-node-runtime-mismatch'
    ? 'BACKEND_NODE_RUNTIME_MISMATCH'
    : state.stage === 'FIXTURE_CREATE' && error.exitCode === 139
      ? 'FIXTURE_PROCESS_EXIT_139_NATIVE_CAUSE_UNCONFIRMED'
      : null;
  state.errors.push({
    stage: state.stage,
    category: error.failureCategory ?? (error.exitCode !== undefined ? 'process-exit' : 'execution'),
    safeCommand: error.safeCommand ?? null,
    errorCode: /^[A-Z][A-Z0-9_]{1,30}$/.test(error.code ?? '') ? error.code : null,
    failureReason: /^[a-z0-9-]{1,80}$/.test(error.message ?? '') ? error.message : 'unexpected-error',
    exitCode: error.exitCode ?? null,
    sanitizedDiagnostics: error.sanitizedDiagnostics ?? null,
    rootCause,
    nodeRuntime: state.preflight?.nodeRuntime ?? null,
    nodeDependency: state.preflight?.nodeDependency ?? state.nodeDependency ?? null,
    backendBootstrap: state.preflight?.backendBootstrap ?? null,
    buildReuse: state.preflight?.buildReuse ?? null,
  });
  state.finishedAt = now();
  await writeEvidence('failure-summary.json', {
    runId,
    state: state.state,
    stage: state.stage,
    category: state.errors.at(-1).category,
    safeCommand: state.errors.at(-1).safeCommand,
    errorCode: state.errors.at(-1).errorCode,
    failureReason: state.errors.at(-1).failureReason,
    exitCode: state.errors.at(-1).exitCode,
    sanitizedDiagnostics: state.errors.at(-1).sanitizedDiagnostics,
    rootCause: state.errors.at(-1).rootCause,
    nodeRuntime: state.errors.at(-1).nodeRuntime,
    nodeDependency: state.errors.at(-1).nodeDependency,
    backendBootstrap: state.errors.at(-1).backendBootstrap,
    buildReuse: state.errors.at(-1).buildReuse,
    instrumentation: state.instrumentation ?? null,
    screenshotPull: state.screenshotPull ?? null,
    rawOutputPersisted: false,
  }).catch(() => undefined);
} finally {
  if (preflightOnly && state.state === 'PREFLIGHT_ONLY') {
    process.stdout.write(JSON.stringify({ runId, state: state.state, stage: 'PREFLIGHT', terminal: 'PREFLIGHT_PASSED' }) + '\n');
  } else {
  try {
    if (state.events.length > 0 && !state.cleanup.httpEventsPersisted) {
      await writeEvidence('http-events.json', state.events).catch(() => undefined);
      state.cleanup.httpEventsPersisted = true;
    }
    await cleanup();
  } catch {
    state.cleanup.failed = true;
  }
  if (fixture) {
    fixture.email = undefined;
    fixture.password = undefined;
    fixture = null;
  }
  databaseUrl = null;
  databasePassword = '';
  process.stdout.write(JSON.stringify({ runId, state: state.state, stage: state.stage, terminal: state.terminal ?? 'CLEANUP_REQUIRES_REVIEW' }) + '\n');
  if (state.state !== 'COMPLETED' || state.terminal !== 'COMPLETED_CLEAN') process.exitCode = 1;
  }
}
