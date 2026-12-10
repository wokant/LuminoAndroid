import { createHash, randomBytes } from 'node:crypto';
import { execFileSync, spawnSync } from 'node:child_process';
import {
  chmodSync, lstatSync, mkdirSync, readFileSync, realpathSync, writeFileSync,
  existsSync,
} from 'node:fs';
import { join } from 'node:path';
import {
  parseInstrumentationLaunchDiagnostic,
  parseInstrumentationResult,
} from './ls-sp02-05-android-instrumentation-result.mjs';
import { scopedAdbShellArgs } from './ls-sp02-05-android-test-user.mjs';
import { buildInstrumentationArgs } from './ls-sp02-05-android-instrumentation-command.mjs';

const android = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/Android/LuminoAndroid-Sprint02-05-SubjectsSchedule';
const evidenceRoot = '/Users/leomendez/Documents/Wokant/Lumino Docs/Evidence/Sprint02/Android/LS-SP02-05';
const serial = 'emulator-5554';
const appPackage = 'com.wokant.luminostudy.dev';
const testPackage = 'com.wokant.luminostudy.dev.test';
const runnerClass = 'com.wokant.luminostudy.LuminoHiltTestRunner';
const testClass = 'com.wokant.luminostudy.offline.OfflineColdStartHiltTest';
const appApk = join(android, 'app/build/outputs/apk/dev/debug/app-dev-debug.apk');
const testApk = join(android, 'app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk');
const testSource = join(android, 'app/src/androidTest/java/com/wokant/luminostudy/offline/OfflineColdStartHiltTest.kt');
const runnerSource = join(android, 'app/src/androidTest/java/com/wokant/luminostudy/LuminoHiltTestRunner.kt');
const parserSource = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-result.mjs');
const parserTestSource = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-result.test.mjs');
const instrumentationCommandSource = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-command.mjs');
const instrumentationCommandTestSource = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-command.test.mjs');
const preflightOnly = process.argv.includes('--preflight-only');
const scopedUserId = process.env.LS_SP02_05_ANDROID_USER_ID === undefined
  ? null : Number(process.env.LS_SP02_05_ANDROID_USER_ID);
const packagesPrepared = process.env.LS_SP02_05_PACKAGES_PREPARED === '1';
const runId = /^[0-9a-f]{32}$/.test(process.env.LS_SP02_05_CHILD_RUN_ID ?? '')
  ? process.env.LS_SP02_05_CHILD_RUN_ID : randomBytes(16).toString('hex');
const evidence = join(evidenceRoot, runId);
const databaseStem = `ls-sp02-05-cold-start-${runId}.db`;
const jwkFile = `ls-sp02-05-cold-start-${runId}-public-jwk.json`;
const screenshotFile = `ls-sp02-05-cold-start-${runId}-ui.png`;
const keystoreBaselineFile = `ls-sp02-05-cold-start-${runId}-keystore-baseline.json`;
const adbRoot = ['-s', serial];
const now = () => new Date().toISOString();
const sha = (value) => createHash('sha256').update(value).digest('hex');

function command(binary, args, options = {}) {
  const effectiveArgs = binary === 'adb' && scopedUserId !== null
    ? scopedAdbShellArgs(args, scopedUserId) : args;
  const result = spawnSync(binary, effectiveArgs, { cwd: options.cwd, encoding: null, maxBuffer: 12_000_000 });
  return {
    code: Number.isInteger(result.status) ? result.status : null,
    signal: result.signal ?? null,
    stdout: Buffer.isBuffer(result.stdout) ? result.stdout : Buffer.alloc(0),
    stderr: Buffer.isBuffer(result.stderr) ? result.stderr : Buffer.alloc(0),
    error: result.error ? 'spawn_failed' : null,
  };
}

function run(commandResult, category) {
  if (commandResult.code !== 0) throw Object.assign(new Error(category), { category });
  return commandResult;
}

function gitSnapshot() {
  const head = execFileSync('git', ['-C', android, 'rev-parse', 'HEAD'], { encoding: 'utf8' }).trim();
  const diff = execFileSync('git', ['-C', android, 'diff', '--binary']);
  const untracked = execFileSync('git', ['-C', android, 'ls-files', '--others', '--exclude-standard', '-z'], { encoding: 'utf8' })
    .split('\0').filter(Boolean).sort();
  const tree = createHash('sha256').update(diff);
  for (const path of untracked) tree.update(path).update('\0').update(readFileSync(join(android, path)));
  return { candidateHead: head, worktreeTreeSha256: tree.digest('hex') };
}

function writePrivate(name, value) {
  const path = join(evidence, name);
  writeFileSync(path, `${JSON.stringify(value, null, 2)}\n`, { mode: 0o600, flag: 'w' });
  chmodSync(path, 0o600);
  if ((lstatSync(path).mode & 0o777) !== 0o600 || realpathSync(path) !== path) throw new Error('evidence_permission_check_failed');
}

function deviceText(args) {
  return command('adb', [...adbRoot, ...args]).stdout.toString('utf8').trim();
}

function installedApkSha256(packageName) {
  const paths = deviceText(['shell', 'pm', 'path', '--user', String(scopedUserId), packageName])
    .split(/\r?\n/).filter(Boolean);
  if (paths.length !== 1 || !/^package:\/data\/app\/[A-Za-z0-9_./=~-]+\/base\.apk$/.test(paths[0])) {
    throw new Error('installed_apk_path_unexpected');
  }
  const hashOutput = deviceText(['shell', 'sha256sum', paths[0].slice('package:'.length)]);
  const digest = hashOutput.match(/^([a-f0-9]{64})\s+/i);
  if (!digest) throw new Error('installed_apk_hash_unavailable');
  return digest[1].toLowerCase();
}

function processState() {
  if (scopedUserId !== null) {
    const expectedUid = deviceText(['shell', 'run-as', appPackage, 'id', '-u']);
    if (!/^\d+$/.test(expectedUid)) throw new Error('run_user_app_uid_unavailable');
    const processList = deviceText(['shell', 'ps', '-A', '-o', 'PID,UID,NAME']);
    const matches = processList.split(/\r?\n/).flatMap((line) => {
      const fields = line.trim().split(/\s+/);
      if (fields.length < 3 || fields[1] !== expectedUid || !/^\d+$/.test(fields[0])) return [];
      if (fields[2] !== appPackage && !fields[2].startsWith(`${appPackage}:`)) return [];
      return [Number(fields[0])];
    });
    if (matches.length === 0) return null;
    if (matches.length !== 1) throw new Error('run_user_app_process_count_unexpected');
    const pid = matches[0];
    const stat = deviceText(['shell', 'cat', `/proc/${pid}/stat`]);
    const closeParen = stat.lastIndexOf(')');
    if (closeParen < 0) throw new Error('app_process_start_ticks_unavailable');
    const fieldsFromState = stat.slice(closeParen + 1).trim().split(/\s+/);
    const startTicks = fieldsFromState[19];
    if (!/^\d+$/.test(startTicks ?? '')) throw new Error('app_process_start_ticks_unavailable');
    return { pid, startTicks };
  }
  const pidOutput = deviceText(['shell', 'pidof', appPackage]);
  if (!pidOutput) return null;
  const pids = pidOutput.split(/\s+/).filter((value) => /^\d+$/.test(value));
  if (pids.length !== 1) throw new Error('app_process_count_unexpected');
  const pid = Number(pids[0]);
  const stat = deviceText(['shell', 'cat', `/proc/${pid}/stat`]);
  const closeParen = stat.lastIndexOf(')');
  if (closeParen < 0) throw new Error('app_process_start_ticks_unavailable');
  const fieldsFromState = stat.slice(closeParen + 1).trim().split(/\s+/);
  const startTicks = fieldsFromState[19]; // Linux proc field 22, after pid/comm.
  if (!/^\d+$/.test(startTicks ?? '')) throw new Error('app_process_start_ticks_unavailable');
  return { pid, startTicks };
}

function instrument(method, phase) {
  const result = command('adb', buildInstrumentationArgs({
    serial, testPackage, runnerClass,
    testMethod: `${testClass}#${method}`,
    extras: ['-e', 'runId', runId, '-e', 'coldStartPhase', phase],
  }));
  const parsed = parseInstrumentationResult(result.stdout.toString('utf8'), result.code ?? 1);
  const launchDiagnostic = parseInstrumentationLaunchDiagnostic(
    Buffer.concat([result.stdout, Buffer.from('\n'), result.stderr]).toString('utf8'),
    result.code,
  );
  return {
    adbExitCode: result.code,
    adbSignal: ['SIGABRT', 'SIGINT', 'SIGKILL', 'SIGTERM'].includes(result.signal) ? result.signal : null,
    instrumentCode: parsed.instrumentationCode,
    junitTests: parsed.tests,
    junitFailures: parsed.failures,
    junitErrors: parsed.errors,
    failure: parsed.failure,
    launchDiagnostic,
    passed: parsed.passed,
    rawOutputPersisted: false,
    stdoutBytes: result.stdout.length,
    stderrBytes: result.stderr.length,
  };
}

function exactDatabasePaths() {
  return [databaseStem, `${databaseStem}-wal`, `${databaseStem}-shm`, `${databaseStem}-journal`]
    .map((name) => `databases/${name}`);
}

let state = 'FAILED';
let stage = 'PREFLIGHT';
let failureCategory = null;
let restoreAirplaneMode = null;
let candidate = null;
let seed = null;
let relaunch = null;
let cleanup = { instrumentation: null, appFiles: 'NOT_RUN', appDatabase: 'NOT_RUN', airplaneRestored: 'NOT_RUN' };
let pidAfterSeed = null;
let pidAfterRelaunch = null;
let differentProcessVerified = false;
let screenshotSha256 = null;
let instrumentationAttempted = false;
let installedApkHashes = null;

function airplaneMode() {
  const value = deviceText(['shell', 'settings', 'get', 'global', 'airplane_mode_on']);
  if (!['0', '1'].includes(value)) throw new Error('airplane_mode_state_unavailable');
  return value === '1';
}

function setAirplaneMode(enabled) {
  run(command('adb', [...adbRoot, 'shell', 'cmd', 'connectivity', 'airplane-mode', enabled ? 'enable' : 'disable']), 'airplane_mode_command_failed');
  const expected = enabled ? '1' : '0';
  const deadline = Date.now() + 15_000;
  while (Date.now() < deadline) {
    if (deviceText(['shell', 'settings', 'get', 'global', 'airplane_mode_on']) === expected) return;
    Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 200);
  }
  throw new Error('airplane_mode_transition_unconfirmed');
}

async function main() {
try {
  if (realpathSync(android) !== android || realpathSync(evidenceRoot) !== evidenceRoot) throw new Error('authorized_root_mismatch');
  if (scopedUserId !== null && (!Number.isInteger(scopedUserId) || scopedUserId <= 0 || !packagesPrepared)) {
    throw new Error('secondary_user_scope_or_package_preparation_invalid');
  }
  if (!existsSync(appApk) || !existsSync(testApk) || !existsSync(testSource) || !existsSync(runnerSource)) throw new Error('candidate_artifact_missing');
  mkdirSync(evidence, { mode: 0o700 });
  chmodSync(evidence, 0o700);
  if ((lstatSync(evidence).mode & 0o777) !== 0o700 || realpathSync(evidence) !== evidence) throw new Error('evidence_directory_permission_failed');
  candidate = {
    ...gitSnapshot(),
    appApkSha256: sha(readFileSync(appApk)),
    testApkSha256: sha(readFileSync(testApk)),
    coldStartTestSourceSha256: sha(readFileSync(testSource)),
    hiltRunnerSourceSha256: sha(readFileSync(runnerSource)),
    instrumentationParserSha256: sha(readFileSync(parserSource)),
    instrumentationParserTestSha256: sha(readFileSync(parserTestSource)),
    instrumentationCommandSha256: sha(readFileSync(instrumentationCommandSource)),
    instrumentationCommandTestSha256: sha(readFileSync(instrumentationCommandTestSource)),
  };
  const deviceList = command('adb', ['devices', '-l']).stdout.toString('utf8');
  if (!new RegExp(`^${serial}\\s+device\\b`, 'm').test(deviceList)) throw new Error('approved_emulator_unavailable');
  if (scopedUserId === null) {
    run(command('adb', [...adbRoot, 'install', '-r', appApk]), 'app_install_failed');
    run(command('adb', [...adbRoot, 'install', '-r', testApk]), 'test_apk_install_failed');
  } else {
    const packages = deviceText(['shell', 'pm', 'list', 'packages', '--user', String(scopedUserId)]);
    if (!packages.includes(`package:${appPackage}`) || !packages.includes('package:com.wokant.luminostudy.dev.test')) {
      throw new Error('secondary_user_packages_not_prepared');
    }
    if (deviceText(['shell', 'am', 'get-current-user']) !== String(scopedUserId)) {
      throw new Error('secondary_user_not_foreground');
    }
    installedApkHashes = {
      app: installedApkSha256(appPackage),
      test: installedApkSha256(testPackage),
    };
    if (installedApkHashes.app !== candidate.appApkSha256
      || installedApkHashes.test !== candidate.testApkSha256) {
      throw new Error('candidate_vs_installed_apk_hash_mismatch');
    }
  }
  for (const path of [...exactDatabasePaths(), `files/${jwkFile}`, `files/${screenshotFile}`, `files/${keystoreBaselineFile}`]) {
    const check = command('adb', [...adbRoot, 'shell', 'run-as', appPackage, 'test', '-e', path]);
    if (check.code === 0) throw new Error('run_owned_device_path_already_exists');
    if (check.code !== 1) throw new Error('run_owned_device_path_preflight_unverified');
  }
  restoreAirplaneMode = airplaneMode();
  if (restoreAirplaneMode) throw new Error('emulator_must_start_online_for_seed_phase');
  if (preflightOnly) {
    state = 'PREFLIGHT_PASS';
    stage = 'PREFLIGHT_PASS';
    return;
  }
  instrumentationAttempted = true;
  stage = 'SEED_INSTRUMENTATION';
  seed = instrument('seedEncryptedSnapshotsForProcessRestart', 'seed');
  if (!seed.passed) throw new Error('seed_junit_failed');
  pidAfterSeed = processState();
  if (!pidAfterSeed) throw new Error('seed_app_process_unavailable');
  stage = 'FORCE_STOP';
  run(command('adb', [...adbRoot, 'shell', 'am', 'force-stop', appPackage]), 'force_stop_failed');
  const stopDeadline = Date.now() + 15_000;
  while (Date.now() < stopDeadline && processState() !== null) {
    Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 200);
  }
  if (processState() !== null) throw new Error('app_process_did_not_stop');
  setAirplaneMode(true);
  stage = 'COLD_START_RELAUNCH';
  relaunch = instrument('coldStartMainActivityReadsAuthorizedEncryptedSnapshots', 'relaunch');
  pidAfterRelaunch = processState();
  differentProcessVerified = Boolean(pidAfterRelaunch && pidAfterSeed
    && (pidAfterRelaunch.pid !== pidAfterSeed.pid || pidAfterRelaunch.startTicks !== pidAfterSeed.startTicks));
  if (!relaunch.passed || !differentProcessVerified) throw new Error('cold_start_or_process_identity_failed');
  const screenshot = command('adb', [...adbRoot, 'exec-out', 'run-as', appPackage, 'cat', `files/${screenshotFile}`]);
  if (screenshot.code !== 0 || screenshot.stdout.length < 16
    || screenshot.stdout.subarray(0, 8).toString('hex') !== '89504e470d0a1a0a') throw new Error('ui_capture_unavailable');
  const screenshotPath = join(evidence, 'cold-start-ui.png');
  writeFileSync(screenshotPath, screenshot.stdout, { mode: 0o600, flag: 'wx' });
  chmodSync(screenshotPath, 0o600);
  screenshotSha256 = sha(screenshot.stdout);
  state = 'COMPLETED';
  stage = 'CLEANUP';
} catch (error) {
  failureCategory = typeof error?.category === 'string' ? error.category
    : /^[a-z0-9_]{1,80}$/.test(error?.message ?? '') ? error.message : 'unclassified_failure';
  if (!existsSync(evidence)) {
    try { mkdirSync(evidence, { mode: 0o700 }); chmodSync(evidence, 0o700); } catch {}
  }
} finally {
  if (existsSync(evidence) && instrumentationAttempted) {
    try {
      if (restoreAirplaneMode !== null && airplaneMode() !== restoreAirplaneMode) {
        setAirplaneMode(restoreAirplaneMode);
      }
      cleanup.airplaneRestored = restoreAirplaneMode === null || airplaneMode() === restoreAirplaneMode ? 'PASS' : 'FAIL';
    } catch {
      cleanup.airplaneRestored = 'UNVERIFIED';
    }
    try {
      const baselineCheck = command('adb', [...adbRoot, 'shell', 'run-as', appPackage, 'test', '-e', `files/${keystoreBaselineFile}`]);
      if (baselineCheck.code === 0) {
        const clean = instrument('cleanupColdStartFixtureAndEncryptedRecords', 'cleanup');
        cleanup.instrumentation = clean;
        if (!clean.passed) cleanup.appRecords = 'FAIL';
        else cleanup.appRecords = 'PASS';
      } else if (baselineCheck.code === 1 && !seed?.passed) {
        cleanup.appRecords = 'NOT_REQUIRED';
      } else {
        cleanup.appRecords = 'UNVERIFIED';
      }
    } catch {
      cleanup.appRecords = 'UNVERIFIED';
    }
    try {
      run(command('adb', [...adbRoot, 'shell', 'am', 'force-stop', appPackage]), 'cleanup_force_stop_failed');
      const dbPaths = exactDatabasePaths();
      const files = [`files/${jwkFile}`, `files/${screenshotFile}`, `files/${keystoreBaselineFile}`];
      const rm = command('adb', [...adbRoot, 'shell', 'run-as', appPackage, 'rm', '-f', ...dbPaths, ...files]);
      const checks = [...dbPaths, ...files].map((path) => command('adb', [...adbRoot, 'shell', 'run-as', appPackage, 'test', '-e', path]).code);
      cleanup.appDatabase = rm.code === 0 && checks.slice(0, dbPaths.length).every((code) => code === 1) ? 'PASS' : 'FAIL';
      cleanup.appFiles = rm.code === 0 && checks.slice(dbPaths.length).every((code) => code === 1) ? 'PASS' : 'FAIL';
    } catch {
      cleanup.appDatabase = 'UNVERIFIED';
      cleanup.appFiles = 'UNVERIFIED';
    }
  } else if (existsSync(evidence)) {
    cleanup.instrumentation = 'NOT_REQUIRED';
    cleanup.appRecords = 'NOT_REQUIRED';
    cleanup.appDatabase = 'NOT_REQUIRED';
    cleanup.appFiles = 'NOT_REQUIRED';
    cleanup.airplaneRestored = restoreAirplaneMode === null || airplaneMode() === restoreAirplaneMode ? 'PASS' : 'FAIL';
  }
  const candidateAfter = (() => { try { return gitSnapshot(); } catch { return null; } })();
  const candidateStable = Boolean(candidate && candidateAfter
    && candidate.candidateHead === candidateAfter.candidateHead
    && candidate.worktreeTreeSha256 === candidateAfter.worktreeTreeSha256);
  const cleanupPassed = instrumentationAttempted
    ? cleanup.instrumentation?.passed === true && cleanup.appRecords === 'PASS'
      && cleanup.appDatabase === 'PASS' && cleanup.appFiles === 'PASS' && cleanup.airplaneRestored === 'PASS'
    : cleanup.appRecords === 'NOT_REQUIRED' && cleanup.appDatabase === 'NOT_REQUIRED'
      && cleanup.appFiles === 'NOT_REQUIRED' && cleanup.airplaneRestored === 'PASS';
  if (!cleanupPassed) {
    state = 'FAILED';
    failureCategory ??= 'owned_cleanup_failed';
  }
  if (!candidateStable) {
    state = 'FAILED';
    failureCategory ??= 'candidate_changed_during_run';
  }
  if (state === 'COMPLETED' && !failureCategory) stage = 'COMPLETED';
  if (existsSync(evidence)) {
    const manifest = {
      schemaVersion: 1,
      runId,
      parentRunId: /^[0-9a-f]{32}$/.test(process.env.LS_SP02_05_PARENT_RUN_ID ?? '')
        ? process.env.LS_SP02_05_PARENT_RUN_ID : null,
      state,
      stage,
      failureCategory,
      candidate,
      installedApkHashes,
      candidateAfter,
      candidateStable,
      selectedDevice: 'approved-emulator-5554',
      androidUserId: scopedUserId ?? 0,
      phases: {
        seed: seed ? { ...seed, process: pidAfterSeed } : null,
        forceStopObserved: pidAfterSeed !== null && pidAfterRelaunch !== null,
        relaunch: relaunch ? { ...relaunch, process: pidAfterRelaunch } : null,
        newProcessIdentityVerified: differentProcessVerified,
      },
      screenshotSha256,
      keyHandling: {
        grantPrivateKeyPersisted: false,
        grantPrivateKeyInInstrumentationArguments: false,
        grantPrivateKeyInEvidence: false,
        jwksPublicFileRunOwnedAndPurged: cleanup.appFiles === 'PASS',
        grantStoredEncryptedInRoom: seed?.passed === true,
        dataEncryptionProvider: 'AndroidOfflineKeyStore/Android Keystore',
      },
      cleanup,
      runnerExitCode: state === 'COMPLETED' ? 0 : 1,
      rawSubprocessOutputPersisted: false,
      secretsOrBodiesPersisted: false,
      backendGrantIssuerEnabled: false,
      recordedAt: now(),
    };
    try {
      writePrivate('run-manifest.json', manifest);
      writePrivate('terminal-status.json', {
        runId, state, stage, failureCategory, runnerExitCode: manifest.runnerExitCode,
        seed: manifest.phases.seed, relaunch: manifest.phases.relaunch,
        newProcessIdentityVerified: differentProcessVerified, cleanupPassed, candidateStable,
      });
    } catch {
      state = 'FAILED';
      failureCategory = 'evidence_persistence_failed';
    }
  }
}
}

await main();
process.stdout.write(JSON.stringify({ runId, state, stage, failureCategory, cleanup }) + '\n');
if (state !== 'COMPLETED') process.exitCode = 1;
