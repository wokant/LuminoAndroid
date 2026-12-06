import { createHash, randomBytes, randomUUID } from 'node:crypto';
import { spawn, spawnSync } from 'node:child_process';
import { createServer, request } from 'node:http';
import { chmod, lstat, mkdir, readFile, realpath, rm, stat, writeFile } from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { sanitizeAttendanceJUnitFailure, validateAttendanceStage } from './test-support/attendance-instrumentation-diagnostic.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const backendRepo = '/Users/leomendez/Documents/Wokant/LuminoWeb';
const backendRoot = join(backendRepo, 'backend');
const attendanceMode = process.argv.includes('--attendance');
const taskId = attendanceMode ? 'LS-SP01-09' : 'LS-SP01-08';
const taskSlug = attendanceMode ? 'attendance' : 'grades';
const evidenceRoot = `/Users/leomendez/Documents/Wokant/MD/LuminoStudy/QA-Evidence/Sprint01/Android/${taskId}`;
const gradle = '/Users/leomendez/.gradle/wrapper/dists/gradle-9.6.0-bin/42k10rwplmzkhuboz9kdazi7s/gradle-9.6.0/bin/gradle';
const node = '/Users/leomendez/.nvm/versions/node/v22.23.5/bin/node';
const emulator = 'emulator-5554';
const appPackage = 'com.wokant.luminostudy.dev';
const testPackage = `${appPackage}.test`;
const integrationMode = process.argv.includes('--integration');
const retry = process.argv.includes('--retry-503');
const seedSession = process.argv.includes('--seed-session');
const probeRefreshProxy = process.argv.includes('--probe-refresh-proxy');
const rawRefreshProbe = process.argv.includes('--raw-refresh-probe');
const rawRefreshDirectBackend = process.argv.includes('--raw-refresh-direct-backend');
const directBackendClient = process.argv.includes('--direct-backend-client');
if (directBackendClient && !seedSession) throw new Error('direct-backend-client-requires-seeded-session-test');
if (rawRefreshDirectBackend && !rawRefreshProbe) throw new Error('direct-backend-refresh-requires-raw-refresh-probe');
if (integrationMode && (process.argv.includes('--retry-503') || process.argv.includes('--backend-only')
  || process.argv.includes('--diagnose-auth') || process.argv.includes('--diagnose-auth-twice')
  || process.argv.includes('--probe-login-before-ui') || seedSession)) throw new Error('integration-mode-selector-conflict');
if (attendanceMode && (integrationMode || seedSession || process.argv.includes('--backend-only')
  || process.argv.includes('--diagnose-auth') || process.argv.includes('--diagnose-auth-twice')
  || process.argv.includes('--probe-login-before-ui') || probeRefreshProxy || rawRefreshProbe || directBackendClient)) {
  throw new Error('attendance-selector-conflict');
}
if (attendanceMode && !retry) throw new Error('attendance-scenario-requires-controlled-503-retry');
if (retry && !seedSession && !attendanceMode) throw new Error('retry-requires-run-owned-session-seed');
if (probeRefreshProxy && (integrationMode || retry || seedSession || process.argv.includes('--backend-only'))) {
  throw new Error('refresh-probe-selector-conflict');
}
if (rawRefreshProbe && (integrationMode || retry || seedSession || probeRefreshProxy || process.argv.includes('--backend-only'))) {
  throw new Error('raw-refresh-probe-selector-conflict');
}
const testClass = attendanceMode ? 'com.wokant.luminostudy.studentdashboard.StudentAttendanceLiveUiTest'
  : integrationMode || rawRefreshProbe
  ? 'com.wokant.luminostudy.studentdashboard.StudentGradesLiveIntegrationTest'
  : 'com.wokant.luminostudy.studentdashboard.StudentGradesLiveUiTest';
const testMethod = attendanceMode ? 'realAttendanceFilterRetriesAfterServiceUnavailableAndKeepsSelectedPeriod'
  : rawRefreshProbe ? 'rawAuthApiRefreshFromEmulatorReceivesBackendResponse'
  : integrationMode ? 'realStudentGradesUsesProductionHiltNetworkingAndRepository'
  : retry ? 'realStudentGradesRetriesAfterLiveServiceUnavailable' : 'realStudentGradesShowsLiveFeedbackAndFiltersPeriod';
const testFile = join(root, `app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/${attendanceMode ? 'StudentAttendanceLiveUiTest.kt' : integrationMode || rawRefreshProbe ? 'StudentGradesLiveIntegrationTest.kt' : 'StudentGradesLiveUiTest.kt'}`);
const fixtureFile = join(root, `scripts/test-support/ls-sp01-${attendanceMode ? '09-attendance' : '08-grades'}-fixture.mjs`);
const backendEntry = join(root, 'scripts/test-support/ls-sp01-08-backend-entrypoint.ts');
const attendanceDiagnosticsHelper = join(root, 'scripts/test-support/attendance-instrumentation-diagnostic.mjs');
const contextName = attendanceMode ? 'lumino-ls09-attendance-context.json' : 'lumino-grades-live-context.json';
const runId = (process.env[attendanceMode ? 'LUMINO_LS09_ANDROID_RUN_ID' : 'LUMINO_LS08_ANDROID_RUN_ID'] ?? randomUUID().replaceAll('-', '')).toLowerCase();
if (!/^[a-f0-9]{32}$/.test(runId)) throw new Error('invalid-run-id');
const prefix = runId.slice(0, 16);
const backendOnly = process.argv.includes('--backend-only');
const diagnoseAuth = process.argv.includes('--diagnose-auth');
const diagnoseAuthTwice = process.argv.includes('--diagnose-auth-twice');
const probeLoginBeforeUi = process.argv.includes('--probe-login-before-ui');
const preflightOnly = process.argv.includes('--preflight-only');
const expectedPostgresImage = 'sha256:f2f98726820d0342055351c6e9d36e705f5bfffb3dd53ff556325114b08afb6d';
const attendanceUpstreamTimeoutMs = 15_000;
const scenario = attendanceMode ? 'attendance-period-filter-503-retry'
  : integrationMode ? 'grades-production-integration' : retry ? 'grades-503-retry'
  : directBackendClient ? 'grades-period-filter-direct-backend-client'
    : rawRefreshDirectBackend ? 'grades-android-raw-refresh-direct-backend-diagnostic'
    : rawRefreshProbe ? 'grades-android-raw-refresh-diagnostic'
    : probeRefreshProxy ? 'grades-proxy-refresh-diagnostic'
    : seedSession ? 'grades-period-filter-session-restore' : 'grades-period-filter';
const database = attendanceMode ? `lumino_ls09_android_${prefix}` : `lumino_ls08_android_${prefix}`;
const databaseUser = attendanceMode ? `lumino_ls09_${prefix}` : `lumino_ls08_${prefix}`;
const containerName = attendanceMode ? `lumino-ls09-android-${prefix}` : `lumino-ls08-android-${prefix}`;
const labels = { 'com.lumino.project': 'LuminoStudy', 'com.lumino.task': taskId, 'com.lumino.run': runId };
const dir = join(evidenceRoot, runId);
const fixtureHelperHash = await shaFile(fixtureFile);
const backendEntryHash = await shaFile(backendEntry);
const attendanceDiagnosticsHelperHash = await shaFile(attendanceDiagnosticsHelper);
const runnerHash = await shaFile(fileURLToPath(import.meta.url));
const testHash = await shaFile(testFile);
const backendSha = run('git', ['-C', backendRepo, 'rev-parse', 'HEAD']).stdout.trim();
const androidSha = run('git', ['-C', root, 'rev-parse', 'HEAD']).stdout.trim();
const androidBranch = run('git', ['-C', root, 'branch', '--show-current']).stdout.trim();

let containerId = '';
let databasePassword = randomBytes(32).toString('base64url');
let jwtSecret = randomBytes(48).toString('base64url');
let databaseUrl = '';
let apiPort = 0;
let proxyPort = 0;
let proxy;
let backend;
let fixture;
let appInstalledByRun = false;
let contextFileWritten = false;
let appFilesCreated = false;
let testStarted = false;
let testExit = null;
let stage = 'INITIAL';
let terminalState = 'PREPARING';
let injected503 = false;
let sessionSeedTokens = null;
const events = [];
const backendLoginProbeResults = [];
const now = () => new Date().toISOString();
function sha(value) { return createHash('sha256').update(value).digest('hex'); }

function run(command, args, options = {}) {
  const result = spawnSync(command, args, {
    cwd: options.cwd,
    env: options.env ?? process.env,
    encoding: 'utf8',
    input: options.input,
    timeout: options.timeout ?? 120_000,
    maxBuffer: 8 * 1024 * 1024,
    shell: false,
  });
  if (result.error) throw Object.assign(new Error(`${options.diagnostic ?? 'command'}-spawn-${result.error.code ?? 'UNKNOWN'}`), {
    code: result.error.code, commandLabel: options.diagnostic ?? 'command', exitCode: null,
  });
  if (result.status !== 0 && !options.allowFailure) {
    throw Object.assign(new Error(`${options.diagnostic ?? 'command'}-exit-${result.status ?? 'unknown'}`), {
      commandLabel: options.diagnostic ?? 'command', exitCode: result.status ?? null,
    });
  }
  return result;
}

function runAsync(command, args, options = {}) {
  return new Promise((resolveProcess, rejectProcess) => {
    const child = spawn(command, args, {
      cwd: options.cwd,
      env: options.env ?? process.env,
      shell: false,
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    const stdout = [];
    const stderr = [];
    const maxBuffer = options.maxBuffer ?? 8 * 1024 * 1024;
    let capturedBytes = 0;
    let outputTruncated = false;
    let timedOut = false;
    let settled = false;
    let killTimer;
    const append = (target) => (chunk) => {
      if (capturedBytes + chunk.length > maxBuffer) {
        outputTruncated = true;
        const remaining = Math.max(0, maxBuffer - capturedBytes);
        if (remaining > 0) target.push(chunk.subarray(0, remaining));
        capturedBytes = maxBuffer;
        child.kill('SIGTERM');
        return;
      }
      target.push(chunk);
      capturedBytes += chunk.length;
    };
    child.stdout.on('data', append(stdout));
    child.stderr.on('data', append(stderr));
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill('SIGTERM');
      killTimer = setTimeout(() => child.kill('SIGKILL'), 5_000);
    }, options.timeout ?? 240_000);
    const cleanupTimers = () => {
      clearTimeout(timer);
      if (killTimer) clearTimeout(killTimer);
    };
    child.once('error', (error) => {
      if (settled) return;
      settled = true;
      cleanupTimers();
      rejectProcess(Object.assign(new Error(`${options.diagnostic ?? 'command'}-spawn-${error.code ?? 'UNKNOWN'}`), {
        code: error.code, commandLabel: options.diagnostic ?? 'command', exitCode: null,
      }));
    });
    child.once('close', (status, signal) => {
      if (settled) return;
      settled = true;
      cleanupTimers();
      resolveProcess({
        status: timedOut || outputTruncated ? null : status,
        signal,
        timedOut,
        outputTruncated,
        stdout: Buffer.concat(stdout).toString('utf8'),
        stderr: Buffer.concat(stderr).toString('utf8'),
      });
    });
  });
}

async function shaFile(path) {
  return sha(await readFile(path));
}

function privateWrite(path, content) {
  const temporary = `${path}.tmp-${randomBytes(5).toString('hex')}`;
  return writeFile(temporary, content, { flag: 'wx', mode: 0o600 })
    .then(() => chmod(temporary, 0o600))
    .then(() => import('node:fs/promises').then(({ rename }) => rename(temporary, path)))
    .then(() => chmod(path, 0o600));
}

async function writeJson(name, value) {
  await privateWrite(join(dir, name), `${JSON.stringify(value, null, 2)}\n`);
}

function validateEvidenceDirectory() {
  const info = run('stat', ['-f', '%u:%Lp', dir]).stdout.trim();
  if (info !== `${process.getuid()}:700` || dir !== resolve(dir)) throw new Error('evidence-directory-ownership-or-mode');
}

function verifyCandidate() {
  if (attendanceMode) {
    if (androidBranch !== 'codex/sprint01-android-attendance'
      || androidSha !== 'ca08ada33cdb1329eb53a2d4d1f11d51335d9738') {
      throw new Error('android-attendance-candidate-sha-or-branch-mismatch');
    }
  }
  const originalCandidate = androidBranch === 'codex/sprint01-android-grades'
    && androidSha === '4da51d6d0e44f78cfb07b5b619e2371d774dbdd0';
  const periodDisplayCandidate = androidBranch === 'codex/sprint01-android-grades-period-display'
    && run('git', ['-C', root, 'merge-base', 'HEAD', 'origin/develop']).stdout.trim()
      === 'aff58786ca89c2caec07060bb4d58db43ab84b72';
  if (!attendanceMode && !originalCandidate && !periodDisplayCandidate) {
    throw new Error('android-candidate-sha-or-branch-mismatch');
  }
  if (backendSha !== '8d44bbbe33e0fd93e060fc2172fe4719a79a904d') throw new Error('backend-sha-mismatch');
  const dirty = run('git', ['-C', root, 'status', '--porcelain=v1']).stdout.split(/\r?\n/).filter(Boolean);
  const allowed = new Set([
    '?? app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentGradesLiveUiTest.kt',
    '?? app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentGradesLiveIntegrationTest.kt',
    '?? app/src/devDebug/',
    '?? scripts/run-ls-sp01-08-android-grades.mjs',
    '?? scripts/test-support/ls-sp01-08-grades-fixture.mjs',
    '?? scripts/test-support/ls-sp01-08-backend-entrypoint.ts',
    '?? scripts/test-support/',
    ' M app/src/main/java/com/wokant/luminostudy/studentdashboard/presentation/StudentAcademicScreens.kt',
    ' M app/src/main/java/com/wokant/luminostudy/auth/presentation/MobileContextScreens.kt',
    ' M app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentGradesLiveUiTest.kt',
    ' M app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentAcademicScreensAcceptanceTest.kt',
    ' M scripts/run-ls-sp01-08-android-grades.mjs',
    ' M scripts/test-support/ls-sp01-08-backend-entrypoint.ts',
    '?? app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentAttendanceLiveUiTest.kt',
    '?? scripts/test-support/ls-sp01-09-attendance-fixture.mjs',
    '?? scripts/test-support/attendance-instrumentation-diagnostic.mjs',
    ' M app/src/androidTest/java/com/wokant/luminostudy/studentdashboard/StudentAcademicScreensAcceptanceTest.kt',
    ' M app/src/main/java/com/wokant/luminostudy/auth/presentation/MobileContextScreens.kt',
    ' M app/src/main/java/com/wokant/luminostudy/studentdashboard/presentation/StudentAcademicScreens.kt',
    ' M app/src/main/java/com/wokant/luminostudy/studentdashboard/presentation/StudentDashboardViewModel.kt',
    ' M app/src/test/java/com/wokant/luminostudy/studentdashboard/StudentDashboardFormattingTest.kt',
    ' M app/src/test/java/com/wokant/luminostudy/studentdashboard/StudentDashboardViewModelTest.kt',
  ]);
  if (dirty.some((line) => !allowed.has(line))) throw new Error('unexpected-worktree-diff');
}

async function freePort() {
  const server = createServer();
  await new Promise((resolveListen, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', resolveListen);
  });
  const port = server.address().port;
  await new Promise((resolveClose, reject) => server.close((error) => error ? reject(error) : resolveClose()));
  if ([3213, 3214, 3215].includes(port)) return freePort();
  return port;
}

async function preflight() {
  stage = 'PREFLIGHT';
  verifyCandidate();
  if (await realpath(root) !== root || await realpath(backendRoot) !== backendRoot) throw new Error('root-realpath-mismatch');
  if (await realpath(evidenceRoot) !== evidenceRoot) throw new Error('evidence-root-realpath-mismatch');
  run(node, ['--version'], { diagnostic: 'preflight-node-version' });
  run(gradle, ['--version'], { diagnostic: 'preflight-gradle-version' });
  run(node, ['--check', fileURLToPath(import.meta.url)], { diagnostic: 'preflight-runner-syntax' });
  run(node, ['--check', fixtureFile], { diagnostic: 'preflight-fixture-syntax' });
  if (attendanceMode) run(node, ['--check', attendanceDiagnosticsHelper], { diagnostic: 'preflight-attendance-diagnostic-helper-syntax' });
  const testSource = await readFile(testFile, 'utf8');
  if (!testSource.includes(`fun ${testMethod}(`)) throw new Error('instrumentation-selector-not-found');
  const devices = run('adb', ['devices', '-l'], { diagnostic: 'preflight-adb-devices' }).stdout;
  if (!new RegExp(`^${emulator}\\s+device\\b`, 'm').test(devices)) throw new Error('target-emulator-unavailable');
  const booted = run('adb', ['-s', emulator, 'shell', 'getprop', 'sys.boot_completed'], { diagnostic: 'preflight-emulator-boot-status' }).stdout.trim();
  if (booted !== '1') throw new Error('target-emulator-not-booted');
  const backendModules = [
    'node_modules/@prisma/client', 'node_modules/argon2', 'node_modules/tsx/dist/cli.mjs',
    'node_modules/ts-node/register', 'node_modules/prisma/build/index.js',
  ];
  for (const modulePath of backendModules) {
    const path = join(backendRoot, modulePath);
    if (!(await lstat(path)).isDirectory() && !(await lstat(path)).isFile()) throw new Error('backend-dependency-unavailable');
  }
  const image = run('docker', ['image', 'inspect', 'postgres:16-alpine', '--format', '{{.Id}}'], { diagnostic: 'preflight-postgres-image-inspect' });
  if (image.stdout.trim() !== expectedPostgresImage) throw new Error('postgres-image-digest-mismatch');
  const existing = run('docker', ['ps', '-a', '--filter', 'label=com.lumino.project=LuminoStudy', '--format', '{{.ID}} {{.Names}} {{.Label "com.lumino.task"}} {{.Label "com.lumino.run"}}'], { allowFailure: false, diagnostic: 'preflight-lumino-container-inventory' });
  const ports = await Promise.all([freePort(), freePort(), freePort()]);
  if (new Set(ports).size !== ports.length) throw new Error('duplicate-free-ports');
  validateEvidenceDirectory();
  await writeJson('preflight.json', {
    runId, scenario, state: 'PREFLIGHT_READY', createdAt: now(),
    candidate: { branch: androidBranch, sha: androidSha }, backend: { sha: backendSha },
    target: { emulator, booted: true, gradle: '9.6.0' },
    sourceHashes: { runner: runnerHash, fixtureHelper: fixtureHelperHash, backendEntrypoint: backendEntryHash,
      instrumentationTest: testHash, ...(attendanceMode ? { attendanceDiagnosticsHelper: attendanceDiagnosticsHelperHash } : {}) },
    postgresImageId: image.stdout.trim(), existingLuminoContainersFound: existing.stdout.trim().split(/\r?\n/).filter(Boolean).length,
    randomPortsAvailable: ports.length === 3, selector: `${testClass}#${testMethod}`,
    noTestsStarted: true,
  });
}

async function startPostgres(port) {
  stage = 'POSTGRES_CREATE';
  databaseUrl = '';
  databasePassword = randomBytes(32).toString('base64url');
  const created = run('docker', [
    'create', '--name', containerName,
    '--label', `com.lumino.project=${labels['com.lumino.project']}`,
    '--label', `com.lumino.task=${labels['com.lumino.task']}`,
    '--label', `com.lumino.run=${runId}`,
    '--publish', `127.0.0.1:${port}:5432`,
    '--tmpfs', '/var/lib/postgresql/data:rw,noexec,nosuid,size=512m',
    '--env', `POSTGRES_DB=${database}`, '--env', `POSTGRES_USER=${databaseUser}`,
    '--env', `POSTGRES_PASSWORD=${databasePassword}`, 'postgres:16-alpine',
  ]);
  containerId = created.stdout.trim();
  if (!/^[a-f0-9]{64}$/.test(containerId)) throw new Error('postgres-create-id-unverified');
  const inspect = JSON.parse(run('docker', ['inspect', containerId]).stdout)[0];
  const configuredLabels = inspect.Config?.Labels ?? {};
  if (inspect.Id !== containerId || configuredLabels['com.lumino.run'] !== runId
    || configuredLabels['com.lumino.task'] !== taskId
    || inspect.HostConfig?.Binds?.length || inspect.HostConfig?.Mounts?.length || inspect.HostConfig?.VolumesFrom?.length
    || inspect.HostConfig?.Tmpfs?.['/var/lib/postgresql/data'] !== 'rw,noexec,nosuid,size=512m') {
    throw new Error('postgres-prestart-ownership-or-mount-check-failed');
  }
  await writeJson('postgres-prestart.json', {
    runId, containerId, name: containerName, labels, tmpfsVerified: true,
    bindMountCount: 0, image: inspect.Config.Image,
  });
  run('docker', ['start', containerId]);
  const active = JSON.parse(run('docker', ['inspect', containerId]).stdout)[0];
  const activeLabels = active.Config?.Labels ?? {};
  if (active.Id !== containerId || activeLabels['com.lumino.run'] !== runId
    || activeLabels['com.lumino.task'] !== taskId
    || active.HostConfig?.Binds?.length || active.HostConfig?.Mounts?.length || active.HostConfig?.VolumesFrom?.length) {
    throw new Error('postgres-poststart-ownership-or-mount-check-failed');
  }
  const tmpfs = run('docker', ['exec', containerId, 'awk', '$2 == "/var/lib/postgresql/data" { print $3 }', '/proc/mounts']);
  if (tmpfs.stdout.trim() !== 'tmpfs') throw new Error('postgres-effective-tmpfs-check-failed');
  await writeJson('postgres-poststart.json', { runId, containerId, labels: activeLabels, effectiveDatabaseFilesystem: 'tmpfs', bindMountCount: 0 });
  const deadline = Date.now() + 30_000;
  let ready = false;
  while (Date.now() < deadline) {
    const check = run('docker', ['exec', containerId, 'pg_isready', '-U', databaseUser, '-d', database], { allowFailure: true });
    if (check.status === 0) { ready = true; break; }
    await new Promise((resolveDelay) => setTimeout(resolveDelay, 300));
  }
  if (!ready) throw new Error('postgres-not-ready');
  databaseUrl = `postgresql://${databaseUser}:${databasePassword}@127.0.0.1:${port}/${database}?schema=public`;
  stage = 'DATABASE_MIGRATION';
  run(node, [join(backendRoot, 'node_modules/prisma/build/index.js'), 'migrate', 'deploy', '--schema', '../prisma/schema.prisma'], {
    cwd: backendRoot,
    env: { ...process.env, DATABASE_URL: databaseUrl, NODE_ENV: 'test' },
    diagnostic: 'prisma-migrate-deploy',
  });
}

async function createFixture() {
  stage = 'FIXTURE_SEED';
  const result = run(node, [fixtureFile], {
    cwd: root,
    env: { ...process.env, DATABASE_URL: databaseUrl, LUMINO_BACKEND_ROOT: backendRoot,
      LUMINO_EXPECTED_DATABASE: database, LUMINO_EXPECTED_DATABASE_USER: databaseUser },
    diagnostic: attendanceMode ? 'attendance-fixture-seed' : 'grades-fixture-seed',
  });
  fixture = JSON.parse(result.stdout);
  if (attendanceMode) {
    if (fixture.schoolName !== 'Synthetic Mobile School'
      || fixture.academicPeriodLabel !== 'Synthetic Attendance Period 1'
      || fixture.subjectLabel !== 'Synthetic Attendance Mathematics'
      || fixture.dateLabel !== 'December 2, 2026' || fixture.statusLabel !== 'Absent'
      || fixture.note !== 'Synthetic attendance note.'
      || JSON.stringify(fixture.summary) !== JSON.stringify({ total: 1, present: 0, absent: 1, late: 0, justified: 0, attendancePercentage: 0 })) {
      throw new Error('attendance-fixture-contract-mismatch');
    }
    const spec = {
      schemaVersion: 1, task: 'LS-SP01-09', platform: 'shared-semantic-fixture', runId,
      identity: { institution: 'Synthetic Mobile School', role: 'STUDENT' },
      period: { label: 'Synthetic Attendance Period 1', idPersistence: 'sha256-only' },
      records: [{
        date: '2026-12-02', status: 'ABSENT', subject: 'Synthetic Attendance Mathematics',
        classroom: 'Synthetic Mobile 9A', authorizedNote: 'Synthetic attendance note.',
      }],
      summary: { total: 1, present: 0, absent: 1, late: 0, justified: 0, attendancePercentage: 0 },
      expectedFilteredRequest: { method: 'GET', route: 'GET /student-portal/attendance', status: [503, 200], periodIdPersistence: 'sha256-only' },
      idsAreRunEphemeral: true, credentialsPersisted: false,
    };
    await writeJson('fixture-spec.json', spec);
    await writeJson('fixture-summary.json', {
      runId, institutionAlias: fixture.schoolName, role: 'STUDENT', period: fixture.academicPeriodLabel,
      periodIdSha256: sha(fixture.academicPeriodId), subject: fixture.subjectLabel,
      date: '2026-12-02', status: 'ABSENT', note: fixture.note, summary: fixture.summary,
      syntheticIdsPersisted: false, credentialsPersisted: false,
    });
    return;
  }
  if (fixture.schoolLabel && fixture.schoolLabel !== 'Synthetic Mobile School') throw new Error('fixture-school-alias-mismatch');
  if (fixture.schoolName && fixture.schoolName !== 'Synthetic Mobile School') throw new Error('fixture-school-alias-mismatch');
  if (fixture.academicPeriodLabel !== 'Synthetic Period 1' || fixture.assessmentLabel !== 'Synthetic Mobile Quiz 1'
    || fixture.scoreLabel !== '4.5 / 5' || fixture.commentLabel !== 'Synthetic pedagogical feedback for the mobile student.') {
    throw new Error('fixture-contract-mismatch');
  }
  await writeJson('fixture-summary.json', {
    runId, school: fixture.schoolName, period: fixture.academicPeriodLabel,
    periodIdSha256: sha(fixture.academicPeriodId), assessment: fixture.assessmentLabel,
    subject: fixture.subjectLabel, score: fixture.scoreLabel, comment: fixture.commentLabel,
    idsUniquePerRun: true, credentialsPersisted: false,
  });
}

async function startBackend(port) {
  stage = 'BACKEND_START';
  const readyFile = join(dir, 'backend-ready.json');
  const diagnosticFile = join(dir, 'backend-bootstrap-diagnostic.json');
  const httpAuditFile = join(dir, 'backend-http-audit.jsonl');
  await privateWrite(httpAuditFile, '');
  await writeJson('backend-config.json', { runId, port, bind: '127.0.0.1', readinessProof: 'private-file' });
  backend = spawn(node, ['-r', join(backendRoot, 'node_modules/ts-node/register'), backendEntry], {
    cwd: backendRoot,
    env: { ...process.env, DATABASE_URL: databaseUrl, NODE_ENV: 'test', TS_NODE_PROJECT: join(backendRoot, 'tsconfig.json'),
      TS_NODE_TRANSPILE_ONLY: 'true', PORT: String(port), CORS_ORIGIN: 'http://localhost',
      JWT_SECRET: jwtSecret, JWT_ACCESS_TTL: '15m', JWT_ACCESS_TTL_SECONDS: '900',
      LUMINO_BACKEND_ROOT: backendRoot, LUMINO_TEST_READY_FILE: readyFile,
      LUMINO_TEST_DIAGNOSTIC_FILE: diagnosticFile, LUMINO_TEST_HTTP_AUDIT_FILE: httpAuditFile,
      LUMINO_TEST_EXPECTED_EMAIL_SHA256: sha(fixture.email),
      LUMINO_TEST_EXPECTED_PASSWORD_SHA256: sha(fixture.password),
      LUMINO_TEST_GRADES_503_ONCE: retry && directBackendClient ? 'true' : 'false',
      LUMINO_TEST_RUN_ID: runId },
    stdio: ['ignore', 'ignore', 'ignore'],
  });
  const start = Date.now();
  while (Date.now() - start < 35_000) {
    if ((await exists(readyFile)) && backend.exitCode === null) break;
    if (backend.exitCode !== null) throw new Error('backend-exited-before-readiness');
    await new Promise((resolveDelay) => setTimeout(resolveDelay, 250));
  }
  if (!(await exists(readyFile))) throw new Error('backend-readiness-timeout');
  const ready = JSON.parse(await readFile(readyFile, 'utf8'));
  if (ready.runId !== runId || ready.address !== '127.0.0.1' || ready.port !== port) throw new Error('backend-ready-proof-mismatch');
  await writeJson('backend-readiness.json', { runId, ready: true, boundAddress: ready.address, port, proofSha256: await shaFile(readyFile) });
}

async function startProxy(port, upstreamPort) {
  stage = 'PROXY_START';
  proxy = createServer(async (incoming, outgoing) => {
    const started = process.hrtime.bigint();
    const url = new URL(incoming.url ?? '/', 'http://proxy.local');
    if (url.pathname === '/__lumino_health') {
      const remoteAddress = incoming.socket.remoteAddress ?? '';
      const event = { correlationId: randomUUID(), method: 'GET', route: 'GET /__health', status: 200,
        origin: remoteAddress === '127.0.0.1' || remoteAddress === '::1' || remoteAddress === '::ffff:127.0.0.1' ? 'runner-local' : 'emulator',
        source: 'run-owned-proxy', responseFinished: false, elapsedMs: elapsed(started) };
      outgoing.once('finish', () => { event.responseFinished = true; events.push({ sequence: events.length + 1, ...event }); });
      outgoing.once('close', () => {
        if (!event.responseFinished) events.push({ sequence: events.length + 1, ...event, responseClosedBeforeFinish: true });
      });
      outgoing.writeHead(200, { 'content-type': 'text/plain; charset=utf-8', 'content-length': 2 });
      outgoing.end('OK');
      return;
    }
    const pathname = url.pathname.replace(/^\/api\/v1/, '');
    const route = incoming.method === 'POST' && pathname === '/auth/mobile/login' ? 'POST /auth/mobile/login'
      : incoming.method === 'POST' && pathname === '/auth/refresh' ? 'POST /auth/refresh'
      : incoming.method === 'GET' && pathname === '/auth/me' ? 'GET /auth/me'
      : incoming.method === 'GET' && pathname === '/student-portal/dashboard' ? 'GET /student-portal/dashboard'
          : incoming.method === 'GET' && pathname === '/student-portal/grades' ? 'GET /student-portal/grades'
            : incoming.method === 'GET' && pathname === '/student-portal/attendance' ? 'GET /student-portal/attendance' : 'UNCLASSIFIED';
    const periodId = url.searchParams.get('academicPeriodId');
    const requestEvent = {
      sequence: events.length + 1, correlationId: randomUUID(), method: incoming.method ?? 'UNKNOWN', route,
      academicPeriodFilterPresent: Boolean(periodId), academicPeriodIdSha256: periodId ? sha(periodId) : null,
      httpVersion: incoming.httpVersion,
      connectionMode: ['keep-alive', 'close'].includes(String(incoming.headers.connection ?? '').toLowerCase())
        ? String(incoming.headers.connection).toLowerCase() : 'OTHER_OR_ABSENT',
      expectContinue: String(incoming.headers.expect ?? '').toLowerCase() === '100-continue',
      stage: 'proxy-request-received', status: null, source: 'run-owned-proxy',
    };
    events.push(requestEvent);
    const requestBytes = { client: 0 };
    incoming.on('data', (chunk) => { requestBytes.client += Buffer.byteLength(chunk); });
    incoming.once('end', () => { requestEvent.clientRequestBodyEnded = true; requestEvent.clientRequestBytes = requestBytes.client; });
    incoming.once('aborted', () => { requestEvent.clientAborted = true; requestEvent.elapsedMs = elapsed(started); });
    outgoing.once('finish', () => {
      requestEvent.clientResponseFinished = true;
      requestEvent.clientResponseFinishElapsedMs = elapsed(started);
    });
    outgoing.once('close', () => {
      requestEvent.clientResponseClosedElapsedMs = elapsed(started);
      if (requestEvent.status == null) {
        requestEvent.stage = 'client-closed-before-response';
        requestEvent.source = 'run-owned-proxy';
        requestEvent.elapsedMs = elapsed(started);
      }
    });
    if (((route === 'GET /student-portal/grades' && retry)
      || (attendanceMode && route === 'GET /student-portal/attendance' && retry && Boolean(periodId))) && !injected503) {
      injected503 = true;
      setTimeout(() => {
        if (!outgoing.destroyed) {
          outgoing.writeHead(503, { 'cache-control': 'no-store', 'content-length': 0 });
          outgoing.end();
          Object.assign(requestEvent, { stage: 'proxy-controlled-response', status: 503,
            source: 'run-owned-proxy-control', elapsedMs: elapsed(started) });
        }
      }, attendanceMode ? 700 : 0);
      return;
    }
    const upstreamRequestHeaders = filterHopByHopHeaders(incoming.headers);
    upstreamRequestHeaders.host = `127.0.0.1:${upstreamPort}`;
    const upstream = request({ hostname: '127.0.0.1', port: upstreamPort, method: incoming.method, path: incoming.url,
      headers: { ...upstreamRequestHeaders,
        'x-lumino-test-correlation-id': requestEvent.correlationId } }, (response) => {
      requestEvent.stage = 'backend-response-started';
      requestEvent.upstreamResponseStarted = true;
      requestEvent.upstreamStatus = response.statusCode ?? 502;
      if (attendanceMode) {
        requestEvent.upstreamResponseStartElapsedMs = elapsed(started);
        upstream.setTimeout(0);
      }
      requestEvent.upstreamConnectionMode = ['keep-alive', 'close'].includes(String(response.headers.connection ?? '').toLowerCase())
        ? String(response.headers.connection).toLowerCase() : 'OTHER_OR_ABSENT';
      response.once('aborted', () => {
        requestEvent.upstreamResponseAborted = true;
        requestEvent.upstreamResponseAbortedElapsedMs = elapsed(started);
      });
      response.once('error', (failure) => {
        requestEvent.upstreamResponseErrorClass = typeof failure?.name === 'string'
          && /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(failure.name) ? failure.name : 'Error';
      });
      response.once('close', () => {
        requestEvent.upstreamResponseClosedElapsedMs = elapsed(started);
        requestEvent.upstreamResponseComplete = response.complete;
      });
      outgoing.writeHead(response.statusCode ?? 502, filterHopByHopHeaders(response.headers));
      response.pipe(outgoing);
      response.on('end', () => {
        Object.assign(requestEvent, { stage: 'response-completed', status: response.statusCode ?? 502,
          source: 'synthetic-backend', elapsedMs: elapsed(started) });
        if (attendanceMode) requestEvent.upstreamResponseEndElapsedMs = elapsed(started);
      });
    });
    upstream.once('abort', () => { requestEvent.upstreamRequestAborted = true; });
    upstream.once('close', () => {
      if (attendanceMode) {
        requestEvent.upstreamRequestClosed = true;
        requestEvent.upstreamRequestCloseElapsedMs = elapsed(started);
      }
      requestEvent.upstreamRequestClosedElapsedMs = elapsed(started);
      requestEvent.upstreamRequestFinishedBeforeClose = requestEvent.upstreamRequestFinished === true;
    });
    upstream.on('socket', (socket) => {
      requestEvent.upstreamSocketAssigned = true;
      requestEvent.upstreamSocketReused = !socket.connecting;
      if (attendanceMode) requestEvent.upstreamSocketConnectStartElapsedMs = elapsed(started);
      if (!socket.connecting) requestEvent.upstreamConnected = true;
      else socket.once('connect', () => {
        requestEvent.upstreamConnected = true;
        if (attendanceMode) requestEvent.upstreamSocketConnectElapsedMs = elapsed(started);
      });
      if (attendanceMode) {
        requestEvent.upstreamBytesReceived = 0;
        socket.on('data', (chunk) => {
          requestEvent.upstreamBytesReceived += chunk.length;
          requestEvent.upstreamFirstByteElapsedMs ??= elapsed(started);
        });
        socket.once('timeout', () => {
          requestEvent.upstreamSocketTimeout = true;
          requestEvent.upstreamSocketTimeoutElapsedMs = elapsed(started);
        });
        socket.once('error', (failure) => {
          requestEvent.upstreamSocketErrorClass = safeErrorClass(failure);
          requestEvent.upstreamSocketErrorElapsedMs = elapsed(started);
        });
      }
      socket.once('close', () => {
        requestEvent.upstreamSocketClosed = true;
        requestEvent.upstreamSocketCloseElapsedMs = elapsed(started);
      });
    });
    upstream.on('finish', () => {
      requestEvent.upstreamRequestFinished = true;
      requestEvent.upstreamRequestBytes = requestBytes.client;
      requestEvent.upstreamRequestFinishElapsedMs = elapsed(started);
    });
    upstream.on('error', (failure) => {
      if (attendanceMode) {
        requestEvent.upstreamRequestErrorClass = safeErrorClass(failure);
        requestEvent.upstreamRequestErrorElapsedMs = elapsed(started);
      }
      if ((!attendanceMode || !requestEvent.upstreamTimeout) && !outgoing.headersSent && !outgoing.destroyed) {
        outgoing.writeHead(502, { 'content-length': 0 });
        outgoing.end();
      }
      const errorClass = safeErrorClass(failure);
      if (!attendanceMode || !requestEvent.upstreamTimeout) {
        Object.assign(requestEvent, { stage: 'upstream-error', status: 502, source: 'proxy-upstream-error',
          upstreamRequestErrorClass: errorClass, elapsedMs: elapsed(started) });
      } else requestEvent.upstreamRequestErrorClass = errorClass;
    });
    if (attendanceMode) {
      requestEvent.upstreamResponseTimeoutMs = attendanceUpstreamTimeoutMs;
      upstream.setTimeout(attendanceUpstreamTimeoutMs, () => {
        requestEvent.upstreamTimeout = true;
        requestEvent.upstreamRequestTimeout = true;
        requestEvent.upstreamTimeoutElapsedMs = elapsed(started);
        if (!requestEvent.upstreamResponseStarted) {
          Object.assign(requestEvent, { stage: 'upstream-response-timeout', status: 504,
            source: 'run-owned-proxy-timeout', elapsedMs: elapsed(started) });
          if (!outgoing.headersSent && !outgoing.destroyed) {
            outgoing.writeHead(504, { 'cache-control': 'no-store', 'content-length': 0 });
            outgoing.end();
          }
          upstream.destroy();
        }
      });
    }
    incoming.pipe(upstream);
  });
  await new Promise((resolveListen, reject) => { proxy.once('error', reject); proxy.listen(port, '127.0.0.1', resolveListen); });
}

function elapsed(start) { return Number(process.hrtime.bigint() - start) / 1_000_000; }
function safeErrorClass(failure) {
  return typeof failure?.name === 'string' && /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(failure.name)
    ? failure.name : 'Error';
}
function filterHopByHopHeaders(headers) {
  const connectionTokens = String(headers.connection ?? '').split(',').map((value) => value.trim().toLowerCase()).filter(Boolean);
  const hopByHop = new Set(['connection', 'keep-alive', 'proxy-authenticate', 'proxy-authorization', 'te', 'trailer',
    'transfer-encoding', 'upgrade', ...connectionTokens]);
  return Object.fromEntries(Object.entries(headers).filter(([name, value]) =>
    value !== undefined && !hopByHop.has(name.toLowerCase())));
}
function exists(path) { return import('node:fs/promises').then(({ access }) => access(path).then(() => true, () => false)); }

async function probeObserver(proxyPortForProbe) {
  const backendResponse = await fetch(`http://127.0.0.1:${proxyPortForProbe}/api/v1/docs`);
  const backendObserved = events.some((event) => event.route === 'UNCLASSIFIED' && event.status === 200 && event.source === 'synthetic-backend');
  if (backendResponse.status !== 200 || !backendObserved) throw new Error('backend-through-observer-health-check-failed');
  const localUrl = `http://127.0.0.1:${proxyPortForProbe}/__lumino_health`;
  const response = await fetch(localUrl);
  if (response.status !== 200 || events.at(-1)?.route !== 'GET /__health') throw new Error('proxy-observer-health-check-failed');
}

async function probeBackendLogin(proxyPortForProbe, retainForAppSessionSeed = false) {
  stage = 'BACKEND_LOGIN_DIAGNOSTIC';
  const started = process.hrtime.bigint();
  try {
    const response = await fetch(`http://127.0.0.1:${proxyPortForProbe}/api/v1/auth/mobile/login`, {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ email: fixture.email, password: fixture.password }),
      signal: AbortSignal.timeout(attendanceMode ? 90_000 : 32_000),
    });
    let parsed = null;
    try { parsed = await response.json(); } catch { /* Persist no response body. */ }
    const record = { runId, status: response.status, elapsedMs: Number(process.hrtime.bigint() - started) / 1_000_000,
      responseJsonParsed: parsed !== null,
      accessTokenPresent: typeof parsed?.accessToken === 'string' && parsed.accessToken.length > 0,
      refreshTokenPresent: typeof parsed?.refreshToken === 'string' && parsed.refreshToken.length > 0,
      sessionScope: parsed?.sessionScope === 'MOBILE' ? 'MOBILE' : null,
      responseBodyPersisted: false };
    if (retainForAppSessionSeed && response.status === 200 && record.accessTokenPresent && record.refreshTokenPresent) {
      sessionSeedTokens = { accessToken: parsed.accessToken, refreshToken: parsed.refreshToken };
    }
    backendLoginProbeResults.push(record);
    await writeJson('backend-login-probe.json', record);
    await persistHttpEvents();
    await persistBackendHttpAudit();
    terminalState = response.status === 200 && record.accessTokenPresent && record.refreshTokenPresent
      ? 'BACKEND_LOGIN_DIAGNOSTIC_PASS' : 'BACKEND_LOGIN_DIAGNOSTIC_FAIL';
    return terminalState === 'BACKEND_LOGIN_DIAGNOSTIC_PASS';
  } catch (failure) {
    const errorName = typeof failure?.name === 'string' && /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(failure.name)
      ? failure.name : 'Error';
    const record = { runId, status: null,
      elapsedMs: Number(process.hrtime.bigint() - started) / 1_000_000,
      errorClass: errorName, responseBodyPersisted: false };
    backendLoginProbeResults.push(record);
    await writeJson('backend-login-probe.json', record);
    await persistHttpEvents();
    await persistBackendHttpAudit();
    terminalState = 'BACKEND_LOGIN_DIAGNOSTIC_FAIL';
    return false;
  }
}

async function probeBackendRefresh(proxyPortForProbe) {
  stage = 'BACKEND_REFRESH_PROXY_DIAGNOSTIC';
  if (!sessionSeedTokens?.refreshToken) throw new Error('backend-refresh-probe-seed-missing');
  const started = process.hrtime.bigint();
  try {
    const response = await fetch(`http://127.0.0.1:${proxyPortForProbe}/api/v1/auth/refresh`, {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ refreshToken: sessionSeedTokens.refreshToken }),
      signal: AbortSignal.timeout(32_000),
    });
    const responseBody = Buffer.from(await response.arrayBuffer());
    let parsed = null;
    try { parsed = JSON.parse(responseBody.toString('utf8')); } catch { /* Body remains memory-only. */ }
    await persistHttpEvents();
    await persistBackendHttpAudit();
    const proxyEvent = events.find((event) => event.route === 'POST /auth/refresh'
      && event.status === response.status && event.source === 'synthetic-backend');
    const auditRecords = (await readFile(join(dir, 'backend-http-audit.jsonl'), 'utf8'))
      .split(/\r?\n/).filter(Boolean).map((line) => JSON.parse(line));
    const correlationId = proxyEvent?.correlationId ?? null;
    const backendResponseCorrelated = auditRecords.some((event) => event.correlationId === correlationId
      && event.route === 'POST /auth/refresh' && event.stage === 'backend-response-finished'
      && event.status === response.status);
    const record = {
      runId, correlationId, status: response.status,
      elapsedMs: Number(process.hrtime.bigint() - started) / 1_000_000,
      responseJsonParsed: parsed !== null,
      accessTokenPresent: typeof parsed?.accessToken === 'string' && parsed.accessToken.length > 0,
      refreshTokenPresent: typeof parsed?.refreshToken === 'string' && parsed.refreshToken.length > 0,
      sessionScope: parsed?.sessionScope === 'MOBILE' ? 'MOBILE' : null,
      proxyResponseCorrelated: Boolean(proxyEvent), backendResponseCorrelated,
      responseBodyPersisted: false,
    };
    await writeJson('backend-refresh-probe.json', record);
    const passed = response.status === 200 && record.accessTokenPresent && record.refreshTokenPresent
      && record.sessionScope === 'MOBILE' && record.proxyResponseCorrelated && record.backendResponseCorrelated;
    terminalState = passed ? 'PROXY_REFRESH_DIAGNOSTIC_PASS' : 'PROXY_REFRESH_DIAGNOSTIC_FAIL';
    return passed;
  } catch (failure) {
    const errorName = typeof failure?.name === 'string' && /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(failure.name)
      ? failure.name : 'Error';
    await writeJson('backend-refresh-probe.json', {
      runId, status: null, elapsedMs: Number(process.hrtime.bigint() - started) / 1_000_000,
      errorClass: errorName, responseBodyPersisted: false,
    });
    terminalState = 'PROXY_REFRESH_DIAGNOSTIC_FAIL';
    return false;
  }
}

async function installAndRun(port) {
  stage = 'APK_BUILD';
  const apiBaseUrl = `http://10.0.2.2:${port}/api/v1/`;
  let build;
  try {
    build = await runAsync(gradle, [':app:assembleDevDebug', ':app:assembleDevDebugAndroidTest', '--offline', '--no-daemon', '--console=plain', `-PluminoDevApiUrl=${apiBaseUrl}`], {
      cwd: root, timeout: 300_000, maxBuffer: 8 * 1024 * 1024, diagnostic: 'android-apk-and-test-apk-build',
    });
  } catch (failure) {
    await writeJson('build-diagnostic.json', {
      runId, stage: 'APK_BUILD', commandLabel: 'android-apk-and-test-apk-build',
      errorClass: typeof failure?.code === 'string' && /^[A-Z0-9_]{1,40}$/.test(failure.code) ? failure.code : 'SPAWN_ERROR',
      exitCode: null, rawOutputPersisted: false,
    });
    throw failure;
  }
  if (build.status !== 0) {
    const summary = `${build.stdout ?? ''}\n${build.stderr ?? ''}`.split(/\r?\n/)
      .map((line) => line.trim())
      .filter((line) => /^e: |^> Task .+ FAILED$|^Execution failed for task |^BUILD FAILED/.test(line))
      .map((line) => line.replaceAll(root, '<candidate>')
        .replace(/(?:https?|postgres(?:ql)?):\/\/[^\s'"<>]+/gi, '<redacted-url>')
        .slice(0, 240))
      .slice(0, 20);
    await writeJson('build-diagnostic.json', {
      runId, stage: 'APK_BUILD', commandLabel: 'android-apk-and-test-apk-build', exitCode: build.status,
      timedOut: build.timedOut, outputTruncated: build.outputTruncated,
      matchedDiagnosticLines: summary, rawOutputPersisted: false,
    });
    throw Object.assign(new Error('android-apk-and-test-apk-build-failed'), {
      commandLabel: 'android-apk-and-test-apk-build', exitCode: build.status,
    });
  }
  const appApk = join(root, 'app/build/outputs/apk/dev/debug/app-dev-debug.apk');
  const testApk = join(root, 'app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk');
  const appApkSha = await shaFile(appApk);
  const testApkSha = await shaFile(testApk);
  await writeJson('artifacts.json', { runId, candidate: androidSha, appApkSha256: appApkSha, instrumentationApkSha256: testApkSha,
    baseUrl: `http://10.0.2.2:<run-owned-${directBackendClient ? 'backend' : 'proxy'}>/api/v1/`, buildExitCode: 0 });

  const installed = run('adb', ['-s', emulator, 'shell', 'pm', 'path', appPackage], { allowFailure: true });
  if (installed.status === 0) {
    const prior = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-e', `files/${contextName}`], { allowFailure: true });
    if (prior.status === 0) throw new Error('prior-grades-context-file-present');
  }
  const uiStageFileName = `ls${attendanceMode ? '09-attendance' : '08-grades'}-stage-${runId}.json`;
  const priorStage = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-e', `files/${uiStageFileName}`], { allowFailure: true });
  if (priorStage.status === 0) throw new Error('prior-grades-stage-file-present');
  const priorStageTemporary = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-e', `files/${uiStageFileName}.tmp`], { allowFailure: true });
  if (priorStageTemporary.status === 0) throw new Error('prior-grades-stage-temporary-file-present');
  run('adb', ['-s', emulator, 'install', '-r', appApk]);
  appInstalledByRun = true;
  run('adb', ['-s', emulator, 'install', '-r', '-t', testApk]);
  const directory = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-d', 'files'], { allowFailure: true });
  if (directory.status === 1) { run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'mkdir', 'files']); appFilesCreated = true; }
  else if (directory.status !== 0) throw new Error('app-files-directory-preflight-failed');

  stage = 'FIXTURE_CONTEXT_INJECTION';
  const context = JSON.stringify({ runId, ...(attendanceMode ? {} : { email: fixture.email, password: fixture.password }),
    schoolId: fixture.schoolId, schoolName: fixture.schoolName, uiStageFileName,
    ...(attendanceMode ? { academicPeriodLabel: fixture.academicPeriodLabel,
      subjectLabel: fixture.subjectLabel, dateLabel: fixture.dateLabel, statusLabel: fixture.statusLabel,
      note: fixture.note, expectAttendanceRetry: retry } : {}),
    sessionSeed: seedSession || rawRefreshProbe || attendanceMode ? { source: 'run-owned-backend-login', ...sessionSeedTokens } : undefined });
  contextFileWritten = true;
  run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'tee', `files/${contextName}`], { input: context });
  run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'chmod', '600', `files/${contextName}`]);
  const mode = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'stat', '-c', '%a', `files/${contextName}`]).stdout.trim();
  if (mode !== '600') throw new Error('app-context-permission-failed');

  stage = 'ANDROID_INSTRUMENTATION';
  const selector = `${testClass}#${testMethod}`;
  testStarted = true;
  const result = await runAsync('adb', ['-s', emulator, 'shell', 'am', 'instrument', '-w', '-e', 'class', selector,
    `${testPackage}/androidx.test.runner.AndroidJUnitRunner`], { timeout: 240_000, maxBuffer: 8 * 1024 * 1024,
      diagnostic: 'android-instrumentation' });
  testExit = result.status;
  const markers = parseInstrumentation(result.stdout, result.stderr, result.status, attendanceMode);
  await writeJson('instrumentation-result.json', { runId, selector, commandExitCode: result.status,
    commandSignal: result.signal, timedOut: result.timedOut, outputTruncated: result.outputTruncated, ...markers });
  await persistHttpEvents();
  await persistBackendHttpAudit();
  const stageOutput = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'cat', `files/${uiStageFileName}`], { allowFailure: true });
  let uiStage = null;
  let diagnosticRejectedReason = stageOutput.status === 0 ? 'stage-json-invalid' : 'stage-file-unreadable';
  if (stageOutput.status === 0) {
    try {
      const parsed = JSON.parse(stageOutput.stdout);
      if (attendanceMode) {
        diagnosticRejectedReason = validateAttendanceStage(parsed, runId, 'Synthetic Attendance Period 1');
        if (diagnosticRejectedReason === null) uiStage = parsed;
      } else {
      const allowedStages = new Set(['context-read', 'login-screen-ready-wait', 'backend-issued-session-restored-through-production-repository',
        'login-form-and-submit-ready', 'login-form-fill', 'login-production-viewmodel-submit', 'login-submit-wait',
        'student-role-selection', 'student-dashboard-ready-wait', 'student-dashboard-ready', 'grades-navigation-menu',
        'grades-navigation-selection', 'grades-screen-wait', 'grades-screen-ready', 'grades-data-assertions',
        'period-filter-interaction', 'completed', 'login-failed', 'session-established', 'dashboard-loaded', 'grades-loaded',
        'raw-auth-refresh-response', 'grades-retry-error-visible', 'grades-retry-tapped', 'grades-recovered',
      ]);
      const loginStateKeys = ['editableFieldCountAtLeastTwo', 'submitButtonEnabled', 'submitButtonHasClickAction',
        'firstEditableFieldHasText', 'secondEditableFieldHasText', 'firstEditableFieldIsPassword', 'secondEditableFieldIsPassword',
        'viewModelInitialized', 'viewModelLoading', 'viewModelSessionPresent', 'viewModelHasEmailInput', 'viewModelPasswordMeetsMinimumLength',
        'invalidEmailVisible', 'passwordTooShortVisible',
        'badRequestVisible', 'unauthorizedVisible', 'connectionFailureVisible', 'loginFailureVisible'];
      const loginMessages = new Set(['NONE', 'INVALID_EMAIL', 'PASSWORD_TOO_SHORT', 'LOGIN_BAD_REQUEST', 'LOGIN_UNAUTHORIZED',
        'LOGIN_RATE_LIMITED', 'LOGIN_FAILED', 'REQUEST_TIMED_OUT', 'CONNECTION_FAILED', 'INVALID_RESPONSE',
        'SERVICE_NOT_CONFIGURED', 'REQUEST_FAILED', 'RECOVERY_UNAVAILABLE']);
      const loginState = parsed.loginUiState;
      const loginStateValid = loginState == null || (typeof loginState === 'object' && !Array.isArray(loginState)
        && Object.keys(loginState).every((key) => [...loginStateKeys, 'viewModelMessage'].includes(key))
        && loginStateKeys.every((key) => typeof loginState[key] === 'boolean')
        && loginMessages.has(loginState.viewModelMessage));
      const integrationStateKeys = ['sessionPresent', 'authorizedStudentContext', 'gradesLoaded'];
      const rawRefreshKeys = ['rawRefreshStatus', 'accessTokenPresent', 'refreshTokenPresent', 'sessionScope'];
      const rawRefreshStateValid = rawRefreshProbe
        ? Number.isInteger(parsed.rawRefreshStatus) && typeof parsed.accessTokenPresent === 'boolean'
          && typeof parsed.refreshTokenPresent === 'boolean' && ['MOBILE', 'OTHER', 'NONE'].includes(parsed.sessionScope)
          && Object.keys(parsed).every((key) => ['runId', 'stage', ...rawRefreshKeys, 'errorClass', 'causeClass', 'errorFrames', 'causeFrames'].includes(key))
        : rawRefreshKeys.every((key) => parsed[key] === undefined);
      const errorFramesValid = parsed.errorFrames === undefined || (Array.isArray(parsed.errorFrames)
        && parsed.errorFrames.length <= 10 && parsed.errorFrames.every((frame) => frame
          && Object.keys(frame).every((key) => ['className', 'methodName', 'lineNumber'].includes(key))
          && typeof frame.className === 'string' && /^[A-Za-z0-9_.$<>-]{1,180}$/.test(frame.className)
          && typeof frame.methodName === 'string' && /^[A-Za-z0-9_.$<>-]{1,100}$/.test(frame.methodName)
          && (frame.lineNumber === null || Number.isInteger(frame.lineNumber))));
      const causeFramesValid = parsed.causeFrames === undefined || (Array.isArray(parsed.causeFrames)
        && parsed.causeFrames.length <= 10 && parsed.causeFrames.every((frame) => frame
          && Object.keys(frame).every((key) => ['className', 'methodName', 'lineNumber'].includes(key))
          && typeof frame.className === 'string' && /^[A-Za-z0-9_.$<>-]{1,180}$/.test(frame.className)
          && typeof frame.methodName === 'string' && /^[A-Za-z0-9_.$<>-]{1,100}$/.test(frame.methodName)
          && (frame.lineNumber === null || Number.isInteger(frame.lineNumber))));
      const integrationStateValid = integrationMode
        ? typeof parsed.sessionPresent === 'boolean' && typeof parsed.authorizedStudentContext === 'boolean'
          && typeof parsed.gradesLoaded === 'boolean' && loginMessages.has(parsed.loginMessage)
          && Object.keys(parsed).every((key) => ['runId', 'stage', ...integrationStateKeys, 'loginMessage'].includes(key))
        : parsed.sessionPresent === undefined && parsed.authorizedStudentContext === undefined
          && parsed.gradesLoaded === undefined && loginStateValid && rawRefreshStateValid;
      if (parsed.runId === runId && allowedStages.has(parsed.stage)
        && (parsed.errorClass == null || /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(parsed.errorClass))
        && integrationStateValid && errorFramesValid && causeFramesValid
        && (parsed.causeClass == null || /^[A-Za-z][A-Za-z0-9_$]{0,79}$/.test(parsed.causeClass))) {
        uiStage = parsed;
      }
      }
    } catch { /* Invalid device diagnostic is not persisted. */ }
  }
  await writeJson('ui-stage-diagnostic.json', {
    runId, resultFileRead: stageOutput.status === 0, diagnostic: uiStage,
    ...(attendanceMode ? { diagnosticRejectedReason } : {}), rawOutputPersisted: false,
  });
  if (!markers.resultOk) throw new Error('android-instrumentation-failed-or-unreconciled');
  if (!integrationMode && !rawRefreshProbe) await persistScreenshots(attendanceMode
    ? [`ls09-attendance-refreshing.png`, `ls09-attendance-503.png`, `ls09-attendance-recovered.png`]
    : retry ? [`grades-http-503-${runId}.png`, `grades-recovered-after-retry-${runId}.png`]
    : ['grades-before-period-filter.png', 'grades-period-filtered.png']);
  await persistHttpEvents();
  if (integrationMode) reconcileIntegrationAssertions();
  else if (rawRefreshProbe) reconcileRawRefreshAssertions();
  else reconcileAssertions(retry);
  stage = 'RESULTS_PERSISTED';
  terminalState = 'COMPLETED';
}

function parseInstrumentation(stdout, stderr, status, includeAttendanceFailure = false) {
  const output = `${stdout}\n${stderr}`;
  const junitPass = output.match(/OK\s*\(\s*(\d+)\s+tests?\s*\)/);
  const statusCount = [...output.matchAll(/INSTRUMENTATION_STATUS:\s*test=/g)].length;
  const testsRun = Number(output.match(/Tests run:\s*(\d+)/)?.[1]
    ?? output.match(/INSTRUMENTATION_STATUS:\s*numtests=(\d+)/)?.[1]
    ?? (statusCount > 0 ? statusCount : junitPass?.[1] ?? 0));
  const passed = junitPass?.[1] === '1' || (/INSTRUMENTATION_CODE:\s*-1/.test(output) && testsRun === 1);
  const junitFailures = output.match(/Tests run:\s*\d+,?\s*Failures:\s*(\d+)/);
  const streamFailures = output.match(/There (?:was|were)\s+(\d+)\s+failures?/i);
  const failureCount = Number(junitFailures?.[1] ?? streamFailures?.[1] ?? (/FAILURES!!!|INSTRUMENTATION_FAILED/.test(output) ? 1 : 0));
  const failed = /FAILURES!!!|INSTRUMENTATION_FAILED/.test(output) || failureCount > 0;
  const instrumentationCode = Number(output.match(/INSTRUMENTATION_CODE:\s*(-?\d+)/)?.[1] ?? NaN);
  return { testCount: testsRun, resultOk: status === 0 && passed && !failed,
    instrumentationResultOkMarker: instrumentationCode === -1, instrumentationCode: Number.isFinite(instrumentationCode) ? instrumentationCode : null,
    junitPassMarker: junitPass?.[1] === '1', junitFailureMarker: /FAILURES!!!|INSTRUMENTATION_FAILED/.test(output),
    failureCount, rawOutputPersisted: false,
    ...(includeAttendanceFailure ? { failureDiagnostic: sanitizeAttendanceJUnitFailure(output) } : {}) };
}

async function persistScreenshots(names) {
  stage = 'SCREENSHOT_PERSIST';
  for (const name of names) {
    const pull = spawnSync('adb', ['-s', emulator, 'exec-out', 'run-as', appPackage, 'cat', `files/${name}`], { encoding: null, timeout: 30_000, maxBuffer: 20 * 1024 * 1024 });
    if (pull.status !== 0 || !pull.stdout?.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]))) throw new Error('screenshot-pull-or-png-check-failed');
    await privateWrite(join(dir, name), pull.stdout);
  }
  await writeJson('screenshots.json', { runId, files: names.map((name) => ({ name, sha256: null, bytes: null })) });
  const records = [];
  for (const name of names) records.push({ name, sha256: await shaFile(join(dir, name)), bytes: (await stat(join(dir, name))).size });
  await writeJson('screenshots.json', { runId, files: records });
}

async function persistHttpEvents() {
  await writeJson('http-events.json', { runId, events: events.map((event) => ({ ...event, correlationId: event.correlationId ?? null })) });
}

async function persistBackendHttpAudit() {
  const path = join(dir, 'backend-http-audit.jsonl');
  const text = await readFile(path, 'utf8');
  const records = text.split(/\r?\n/).filter(Boolean).map((line) => JSON.parse(line));
  const allowedStages = new Set(['backend-handler-entered', 'backend-response-finished', 'backend-response-closed-before-finish',
    'route-handler-entered', 'route-handler-emitted', 'route-handler-error',
    ...['auth-service', 'password-verification', 'session-transaction', 'access-token-signing']
      .flatMap((phase) => ['started', 'completed', 'failed'].map((status) => `login-${phase}-${status}`))]);
  const allowedRoutes = new Set(['GET /docs', 'POST /auth/mobile/login', 'POST /auth/refresh', 'GET /auth/me',
    'GET /student-portal/dashboard', 'GET /student-portal/grades', 'GET /student-portal/attendance', 'UNCLASSIFIED']);
  if (records.some((record) => record.runId !== runId || !allowedStages.has(record.stage)
    || !allowedRoutes.has(record.route) || (record.correlationId !== null
      && (typeof record.correlationId !== 'string' || !/^[a-f0-9-]{36}$/.test(record.correlationId))))) {
    throw new Error('backend-http-audit-reconciliation-failed');
  }
  await writeJson('backend-http-audit.json', { runId, events: records, rawJsonlPersisted: false });
}

function reconcileAssertions(isRetry) {
  if (attendanceMode) return reconcileAttendanceAssertions();
  const logins = events.filter((event) => event.route === 'POST /auth/mobile/login' && event.status === 200);
  const backendAudit = directBackendClient ? JSON.parse(run('cat', [join(dir, 'backend-http-audit.json')]).stdout).events : [];
  const backendResponses = (route) => backendAudit.filter((event) => event.route === route
    && event.stage === 'backend-response-finished');
  const dashboards = directBackendClient
    ? backendResponses('GET /student-portal/dashboard')
    : events.filter((event) => event.route === 'GET /student-portal/dashboard' && event.status === 200);
  const refreshes = directBackendClient
    ? backendResponses('POST /auth/refresh')
    : events.filter((event) => event.route === 'POST /auth/refresh' && event.status === 200);
  const grades = directBackendClient
    ? backendResponses('GET /student-portal/grades').map((event) => ({
      status: event.status, source: 'synthetic-backend',
      testFaultInjected: event.testFaultInjected === true,
      academicPeriodFilterPresent: event.academicPeriodFilterPresent,
      academicPeriodIdSha256: event.academicPeriodIdSha256,
    }))
    : events.filter((event) => event.route === 'GET /student-portal/grades');
  const statuses = grades.map((event) => event.status);
  const uiDiagnostic = JSON.parse(run('cat', [join(dir, 'ui-stage-diagnostic.json')]).stdout).diagnostic;
  const retryTappedAndRecovered = uiDiagnostic?.stage === 'grades-recovered';
  const backendGradeEvents = backendAudit.filter((event) => event.route === 'GET /student-portal/grades');
  const faultResponseIndex = backendGradeEvents.findIndex((event) => event.stage === 'backend-response-finished'
    && event.status === 503 && event.testFaultInjected === true);
  const realHandlerIndex = backendGradeEvents.findIndex((event, index) => index > faultResponseIndex
    && event.stage === 'route-handler-entered' && event.testFaultInjected !== true);
  const realResponseIndex = backendGradeEvents.findIndex((event, index) => index > realHandlerIndex
    && event.stage === 'backend-response-finished' && event.status === 200 && event.testFaultInjected !== true);
  const backendFaultThenRealRoute = faultResponseIndex >= 0 && realHandlerIndex > faultResponseIndex
    && realResponseIndex > realHandlerIndex;
  const filter = grades.find((event) => event.academicPeriodFilterPresent);
  const periodMatches = Boolean(filter && filter.academicPeriodIdSha256 === sha(fixture.academicPeriodId));
  const gradesPass = isRetry
    ? statuses.length === 2 && statuses[0] === 503 && statuses[1] === 200
      && (directBackendClient
        ? grades.every((event) => event.source === 'synthetic-backend')
          && grades[0].testFaultInjected && !grades[1].testFaultInjected
        : grades[0].source === 'run-owned-proxy-control' && grades[1].source === 'synthetic-backend')
      && (!directBackendClient || backendFaultThenRealRoute) && retryTappedAndRecovered
    : statuses.length === 2 && statuses.every((status) => status === 200) && periodMatches;
  const assertions = {
    runId, scenario, loginHttp200: logins.length > 0, dashboardHttp200: dashboards.length > 0,
    appRefreshHttpStatuses: refreshes.map((event) => event.status),
    appRefreshHttp200: directBackendClient ? refreshes.some((event) => event.status === 200) : null,
    gradeHttpStatuses: statuses, gradeRequestCount: grades.length,
    academicPeriodFilterPresent: Boolean(filter), academicPeriodIdMatchedFixtureByHash: periodMatches,
    controlled503Source: isRetry ? (directBackendClient ? 'run-owned-test-backend' : 'run-owned-proxy-control') : null,
    retryUiRecoveredAfterTap: isRetry ? retryTappedAndRecovered : null,
    controlled503FollowedByRealBackendHandler: isRetry && directBackendClient ? backendFaultThenRealRoute : null,
    controlled503ThenRetry200: isRetry ? gradesPass : null,
    xctestPass: true, commandExitCode: testExit,
  };
  if (!assertions.loginHttp200 || !assertions.dashboardHttp200 || !gradesPass
    || (directBackendClient && !assertions.appRefreshHttp200)) throw new Error('http-ui-assertion-reconciliation-failed');
  return writeJson('focal-assertions.json', assertions);
}

async function reconcileAttendanceAssertions() {
  const logins = events.filter((event) => event.route === 'POST /auth/mobile/login' && event.status === 200);
  const dashboards = events.filter((event) => event.route === 'GET /student-portal/dashboard' && event.status === 200);
  const attendance = events.filter((event) => event.route === 'GET /student-portal/attendance');
  const uiDiagnostic = JSON.parse(run('cat', [join(dir, 'ui-stage-diagnostic.json')]).stdout).diagnostic;
  const statusSequence = attendance.map((event) => event.status);
  const filteredRequests = attendance.filter((event) => event.academicPeriodFilterPresent);
  const allFilteredRequestsMatch = filteredRequests.length === 2
    && filteredRequests.every((event) => event.academicPeriodIdSha256 === sha(fixture.academicPeriodId));
  const sourceSequenceValid = attendance.length === 3
    && attendance[0].source === 'synthetic-backend'
    && attendance[1].source === 'run-owned-proxy-control'
    && attendance[2].source === 'synthetic-backend';
  const retryUiRecovered = uiDiagnostic?.stage === 'attendance-recovered'
    && uiDiagnostic?.selectedPeriodLabel === fixture.academicPeriodLabel
    && Array.isArray(uiDiagnostic.events)
    && uiDiagnostic.events.includes('filtered-503-visible')
    && uiDiagnostic.events.includes('retry-tapped')
    && uiDiagnostic.events.includes('attendance-recovered');
  const assertions = {
    runId, scenario, loginHttp200: logins.length === 1, dashboardHttp200: dashboards.length > 0,
    attendanceHttpStatuses: statusSequence, attendanceRequestCount: attendance.length,
    initialUnfilteredAttendance200: attendance[0]?.status === 200 && attendance[0]?.academicPeriodFilterPresent === false,
    selectedPeriodSentAndMatchedByHash: allFilteredRequestsMatch,
    controlled503Source: 'run-owned-proxy-control', retryUiRecoveredAfterTap: retryUiRecovered,
    filteredRetryHttp200: attendance[2]?.status === 200 && attendance[2]?.academicPeriodFilterPresent === true,
    httpCorrelationsPresent: attendance.every((event) => typeof event.correlationId === 'string'),
    xctestPass: true, commandExitCode: testExit,
  };
  if (!retry || !assertions.loginHttp200 || !assertions.dashboardHttp200
    || JSON.stringify(statusSequence) !== JSON.stringify([200, 503, 200])
    || !sourceSequenceValid || !allFilteredRequestsMatch || !retryUiRecovered
    || !assertions.filteredRetryHttp200 || !assertions.httpCorrelationsPresent) {
    throw new Error('attendance-ui-http-reconciliation-failed');
  }
  await writeJson('focal-assertions.json', assertions);
}

function reconcileRawRefreshAssertions() {
  const refresh = events.filter((event) => event.route === 'POST /auth/refresh');
  const diagnostic = JSON.parse(run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'cat',
    `files/ls08-grades-stage-${runId}.json`]).stdout);
  const audit = JSON.parse(run('cat', [join(dir, 'backend-http-audit.json')]).stdout);
  const proxyEvent = refresh.find((event) => event.source === 'synthetic-backend' && event.status === 200);
  const backendResponse = audit.events.some((event) => event.correlationId === proxyEvent?.correlationId
    && event.route === 'POST /auth/refresh' && event.stage === 'backend-response-finished' && event.status === 200);
  const directBackendResponse = audit.events.some((event) => event.route === 'POST /auth/refresh'
    && event.stage === 'backend-response-finished' && event.status === 200);
  const transportObserved = rawRefreshDirectBackend ? directBackendResponse : Boolean(proxyEvent && backendResponse);
  if (diagnostic.stage !== 'raw-auth-refresh-response' || diagnostic.rawRefreshStatus !== 200
    || !diagnostic.accessTokenPresent || !diagnostic.refreshTokenPresent || diagnostic.sessionScope !== 'MOBILE'
    || !transportObserved || (!rawRefreshDirectBackend && refresh.length !== 1)) {
    throw new Error('android-raw-refresh-reconciliation-failed');
  }
}

function reconcileIntegrationAssertions() {
  const logins = events.filter((event) => event.route === 'POST /auth/mobile/login' && event.status === 200);
  const dashboards = events.filter((event) => event.route === 'GET /student-portal/dashboard' && event.status === 200);
  const grades = events.filter((event) => event.route === 'GET /student-portal/grades');
  const assertions = {
    runId, scenario, loginHttp200: logins.length > 0, dashboardHttp200: dashboards.length > 0,
    gradesHttpStatuses: grades.map((event) => event.status), gradeRequestCount: grades.length,
    gradeHttp200: grades.length === 1 && grades[0].status === 200 && grades[0].source === 'synthetic-backend',
    xctestPass: true, commandExitCode: testExit,
  };
  if (!assertions.loginHttp200 || !assertions.dashboardHttp200 || !assertions.gradeHttp200) {
    throw new Error('production-integration-http-reconciliation-failed');
  }
  return writeJson('focal-assertions.json', assertions);
}

async function cleanup() {
  stage = 'CLEANUP';
  const cleanup = {};
  if (proxy?.listening) {
    await new Promise((resolveClose) => proxy.close(resolveClose));
    cleanup.proxyClosed = !proxy.listening;
  } else cleanup.proxyClosed = true;
  if (backend && backend.exitCode === null) {
    backend.kill('SIGTERM');
    await waitForBackendExit(5_000);
    if (backend.exitCode === null && backend.signalCode === null) {
      backend.kill('SIGKILL');
      await waitForBackendExit(5_000);
    }
  }
  cleanup.backendStopped = !backend || backend.exitCode !== null || backend.signalCode !== null;
  if (contextFileWritten) {
    const owner = run('docker', ['inspect', containerId, '--format', '{{index .Config.Labels "com.lumino.run"}}'], { allowFailure: true });
    if (owner.status !== 0 || owner.stdout.trim() !== runId) throw new Error('refusing-to-cleanup-without-run-owned-db');
    const removeContext = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'rm', '-f', `files/${contextName}`], { allowFailure: true });
    const absent = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-e', `files/${contextName}`], { allowFailure: true });
    cleanup.contextFileRemoved = removeContext.status === 0 && absent.status !== 0;
    const uiStageFileName = `ls${attendanceMode ? '09-attendance' : '08-grades'}-stage-${runId}.json`;
    const removeStageFile = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'rm', '-f', `files/${uiStageFileName}`], { allowFailure: true });
    const stageFileAbsent = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-e', `files/${uiStageFileName}`], { allowFailure: true });
    cleanup.uiStageFileRemoved = removeStageFile.status === 0 && stageFileAbsent.status !== 0;
    const removeStageTemporary = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'rm', '-f', `files/${uiStageFileName}.tmp`], { allowFailure: true });
    const stageTemporaryAbsent = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-e', `files/${uiStageFileName}.tmp`], { allowFailure: true });
    cleanup.uiStageTemporaryFileRemoved = removeStageTemporary.status === 0 && stageTemporaryAbsent.status !== 0;
    if (appFilesCreated) {
      run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'rmdir', 'files'], { allowFailure: true });
      cleanup.appFilesDirectoryRemoved = run('adb', ['-s', emulator, 'shell', 'run-as', appPackage, 'test', '-d', 'files'], { allowFailure: true }).status !== 0;
    }
  } else cleanup.contextFileRemoved = 'NOT_CREATED';
  if (containerId) {
    const inspect = run('docker', ['inspect', containerId, '--format', '{{.Id}}|{{index .Config.Labels "com.lumino.project"}}|{{index .Config.Labels "com.lumino.task"}}|{{index .Config.Labels "com.lumino.run"}}'], { allowFailure: true });
    if (inspect.status === 0) {
      const expected = `${containerId}|LuminoStudy|${taskId}|${runId}`;
      if (inspect.stdout.trim() !== expected) throw new Error('refusing-to-remove-container-owner-mismatch');
      run('docker', ['rm', '-f', containerId]);
    }
    cleanup.postgresRemoved = run('docker', ['inspect', containerId], { allowFailure: true }).status !== 0;
  } else cleanup.postgresRemoved = true;
  if (appInstalledByRun) cleanup.appPackageRemainedInstalled = run('adb', ['-s', emulator, 'shell', 'pm', 'path', appPackage], { allowFailure: true }).status === 0;
  await writeJson('cleanup.json', { runId, ...cleanup });
  return cleanup;
}

function waitForBackendExit(timeoutMs) {
  if (!backend || backend.exitCode !== null || backend.signalCode !== null) return Promise.resolve();
  return new Promise((resolveExit) => {
    const finish = () => {
      clearTimeout(timer);
      backend.off('exit', finish);
      backend.off('close', finish);
      resolveExit();
    };
    const timer = setTimeout(finish, timeoutMs);
    backend.once('exit', finish);
    backend.once('close', finish);
  });
}

const startTime = now();
let error = null;
let cleanupResult = {};
let failedStage = null;
let failedCommand = null;
let failedExitCode = null;
let cleanupError = null;
try {
  await mkdir(evidenceRoot, { recursive: true, mode: 0o700 });
  await chmod(evidenceRoot, 0o700);
  if (await realpath(evidenceRoot) !== evidenceRoot) throw new Error('evidence-root-realpath-mismatch');
  await mkdir(dir, { recursive: false, mode: 0o700 });
  await chmod(dir, 0o700);
  validateEvidenceDirectory();
  await preflight();
  if (!preflightOnly) {
    stage = 'PORT_ALLOCATION';
    const [dbPort, allocatedApiPort, allocatedProxyPort] = await Promise.all([freePort(), freePort(), freePort()]);
    if (new Set([dbPort, allocatedApiPort, allocatedProxyPort]).size !== 3) throw new Error('duplicate-port-allocation');
    apiPort = allocatedApiPort;
    proxyPort = allocatedProxyPort;
    await startPostgres(dbPort);
    await createFixture();
    await startBackend(apiPort);
    await startProxy(proxyPort, apiPort);
    await probeObserver(proxyPort);
    await writeJson('pre-live-ready.json', { runId, postgresReady: true, fixtureSeeded: true, backendReady: true, observerReady: true, emulatorReady: true, noAppTestStarted: true });
    if (diagnoseAuth) await probeBackendLogin(proxyPort);
    else if (diagnoseAuthTwice) {
      const firstPass = await probeBackendLogin(proxyPort);
      const secondPass = await probeBackendLogin(proxyPort);
      await writeJson('backend-login-probe.json', { runId, probes: backendLoginProbeResults });
      terminalState = firstPass && secondPass ? 'BACKEND_LOGIN_REPEAT_DIAGNOSTIC_PASS' : 'BACKEND_LOGIN_REPEAT_DIAGNOSTIC_FAIL';
    }
    else if (probeRefreshProxy) {
      if (!(await probeBackendLogin(proxyPort, true)) || !sessionSeedTokens) throw new Error('backend-session-seed-failed');
      if (!(await probeBackendRefresh(proxyPort))) throw new Error('backend-refresh-proxy-probe-failed');
    }
    else if (rawRefreshProbe) {
      if (!(await probeBackendLogin(proxyPort, true)) || !sessionSeedTokens) throw new Error('backend-session-seed-failed');
      terminalState = 'RUNNING_ANDROID_RAW_REFRESH_DIAGNOSTIC';
      await installAndRun(rawRefreshDirectBackend ? apiPort : proxyPort);
    }
    else if (seedSession) {
      if (!(await probeBackendLogin(proxyPort, true)) || !sessionSeedTokens) throw new Error('backend-session-seed-failed');
      terminalState = 'RUNNING_UI_WITH_RUN_OWNED_SESSION_SEED';
      await installAndRun(directBackendClient ? apiPort : proxyPort);
    }
    else if (attendanceMode) {
      if (!(await probeBackendLogin(proxyPort, true)) || !sessionSeedTokens) throw new Error('attendance-backend-session-seed-failed');
      terminalState = 'RUNNING_ATTENDANCE_UI_WITH_BACKEND_SESSION_SEED';
      await installAndRun(proxyPort);
    }
    else if (probeLoginBeforeUi) {
      if (!(await probeBackendLogin(proxyPort))) throw new Error('backend-login-preprobe-failed');
      terminalState = 'RUNNING_UI_AFTER_BACKEND_LOGIN_PROBE';
      await installAndRun(proxyPort);
    }
    else if (!backendOnly) await installAndRun(proxyPort);
    else { stage = 'BACKEND_ONLY_READY'; terminalState = 'BACKEND_READY_NO_APP_TEST'; }
  } else terminalState = 'PREFLIGHT_READY_NO_SERVICES';
} catch (failure) {
  failedStage = stage;
  failedCommand = typeof failure?.commandLabel === 'string' ? failure.commandLabel : null;
  failedExitCode = Number.isInteger(failure?.exitCode) ? failure.exitCode : null;
  error = String(failure?.message ?? 'runner-failed').replace(/[^A-Za-z0-9 _.-]/g, '').slice(0, 150);
  terminalState = testStarted ? 'TEST_FAILED' : 'BLOCKED_BEFORE_TEST';
} finally {
  if (await exists(join(dir, 'backend-http-audit.jsonl'))) {
    try { await persistBackendHttpAudit(); } catch { cleanupError = 'backend-http-audit-reconciliation-failed'; }
  }
  try { cleanupResult = await cleanup(); } catch { cleanupError = 'cleanup-verification-failed'; cleanupResult.cleanupVerification = 'FAILED'; }
  const state = {
    runId, task: `${taskId} Android ${attendanceMode ? 'Attendance' : 'Grades'}`, state: terminalState,
    stage: failedStage ?? stage, cleanupStage: 'CLEANUP', startedAt: startTime, completedAt: now(),
    testStarted, testExitCode: testExit, failedCommand, failedExitCode, error, cleanupError, cleanup: cleanupResult,
  };
  await writeJson('terminal-state.json', state);
}

if (error) {
  process.stderr.write(`${taskId} Android runner stopped at ${failedStage ?? stage}: ${error}; runId=${runId}\n`);
  process.exitCode = 1;
} else {
  process.stdout.write(`${taskId} Android ${terminalState}; scenario=${scenario}; runId=${runId}\n`);
}
