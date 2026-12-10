import { createHash, randomBytes } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import {
  chmodSync, existsSync, lstatSync, mkdirSync, readFileSync, realpathSync, writeFileSync,
} from 'node:fs';
import { join } from 'node:path';
import {
  airplaneModeMatchesBaseline,
  airplaneModeRestoreArgs,
  assertOwnerBaseline,
  assertRunUserOwnership,
  parseAndroidUsers,
  parseCreatedUserId,
} from './ls-sp02-05-android-test-user.mjs';
import { instrumentationComponent, instrumentationListed } from './ls-sp02-05-android-instrumentation-command.mjs';

const android = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/Android/LuminoAndroid-Sprint02-05-SubjectsSchedule';
const evidenceRoot = '/Users/leomendez/Documents/Wokant/Lumino Docs/Evidence/Sprint02/Android/LS-SP02-05';
const serial = 'emulator-5554';
const isolatedAvdName = 'LuminoStudy_SP02_Android36_Isolated';
const ownerId = 0;
const appPackage = 'com.wokant.luminostudy.dev';
const testPackage = 'com.wokant.luminostudy.dev.test';
const runnerComponent = instrumentationComponent(testPackage, 'com.wokant.luminostudy.LuminoHiltTestRunner');
const appApk = join(android, 'app/build/outputs/apk/dev/debug/app-dev-debug.apk');
const testApk = join(android, 'app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk');
const runId = randomBytes(16).toString('hex');
const childRunIds = [randomBytes(16).toString('hex'), randomBytes(16).toString('hex')];
const runUserName = `LS-SP02-05-${runId}`;
const evidenceDirectory = join(evidenceRoot, `secondary-user-${runId}`);
const appRunner = join(android, 'scripts/test-support/ls-sp02-05-android-cold-start-runner.mjs');
const osRunner = join(android, 'scripts/test-support/ls-sp02-05-android-live-runner.mjs');
const modeIndex = process.argv.indexOf('--mode');
const mode = modeIndex < 0 ? null : process.argv[modeIndex + 1];
const childArgs = process.argv.slice(2).filter((arg, index, args) => arg !== '--mode' && args[index - 1] !== '--mode');
const preflightOnly = childArgs.includes('--preflight-only');
let ownedUserId = null;
let state = 'FAILED';
let failureCategory = null;
let primaryFailureCategory = null;
let cleanupFailureCategory = null;
let childExitCode = null;
let cleanup = 'NOT_RUN';
let stage = 'READ_ONLY_PREFLIGHT';
let apkHashes = null;
let airplaneModeBaseline = null;
let airplaneModeRestoration = 'NOT_REQUIRED';
let evidenceDirectoryCreated = false;
let childResults = [];
let observedAvdName = null;

function sha(path) {
  return createHash('sha256').update(readFileSync(path)).digest('hex');
}

function adb(args) {
  const result = spawnSync('adb', ['-s', serial, ...args], {
    encoding: 'utf8', maxBuffer: 1_000_000, timeout: 30_000,
  });
  return {
    code: Number.isInteger(result.status) ? result.status : null,
    output: result.stdout ?? '',
    errorCategory: result.error ? 'spawn_failed' : null,
  };
}

function installedApkSha256(userId, packageName) {
  const paths = requireSuccess(adb(['shell', 'pm', 'path', '--user', String(userId), packageName]),
    'installed_apk_path_failed').output.trim().split(/\r?\n/);
  if (paths.length !== 1 || !/^package:\/data\/app\/[A-Za-z0-9_./=~-]+\/base\.apk$/.test(paths[0])) {
    throw new Error('installed_apk_path_unexpected');
  }
  const path = paths[0].slice('package:'.length);
  const digest = requireSuccess(adb(['shell', 'sha256sum', path]), 'installed_apk_hash_failed')
    .output.trim().match(/^([a-f0-9]{64})\s+/i);
  if (!digest) throw new Error('installed_apk_hash_unavailable');
  return digest[1].toLowerCase();
}

function requireSuccess(result, category) {
  if (result.code !== 0) throw Object.assign(new Error(category), { category });
  return result;
}

function readAirplaneMode() {
  const output = requireSuccess(adb(['shell', 'settings', 'get', 'global', 'airplane_mode_on']),
    'airplane_mode_read_failed').output.trim();
  if (!['0', '1'].includes(output)) throw new Error('airplane_mode_state_unavailable');
  return output === '1';
}

function restoreAirplaneMode() {
  if (airplaneModeBaseline === null) {
    airplaneModeRestoration = 'NOT_REQUIRED';
    return;
  }
  const current = readAirplaneMode();
  const restoreArgs = airplaneModeRestoreArgs(airplaneModeBaseline, current);
  if (restoreArgs) {
    requireSuccess(adb(restoreArgs), 'airplane_restore_command_failed');
  }
  const expected = airplaneModeBaseline ? '1' : '0';
  const deadline = Date.now() + 15_000;
  while (Date.now() < deadline) {
    const check = adb(['shell', 'settings', 'get', 'global', 'airplane_mode_on']);
    if (check.code === 0 && airplaneModeMatchesBaseline(airplaneModeBaseline, check.output.trim())) {
      airplaneModeRestoration = 'PASS';
      return;
    }
    Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 200);
  }
  throw new Error('airplane_restore_unverified');
}

function writeManifest() {
  const path = join(evidenceDirectory, 'secondary-user-manifest.json');
  writeFileSync(path, `${JSON.stringify({
    schemaVersion: 1,
    wrapperRunId: runId,
    mode,
    emulator: serial,
    isolatedAvdName: observedAvdName,
    ownerUserId: ownerId,
    runUserId: ownedUserId,
    runUserName,
    childRunIds,
    childResults,
    apkHashes,
    state,
    stage,
    childExitCode,
    failureCategory,
    primaryFailureCategory,
    cleanupFailureCategory,
    cleanup,
    airplaneModeBaseline,
    airplaneModeRestoration,
    noAppDataAccessForOwner: true,
  }, null, 2)}\n`, { mode: 0o600, flag: 'w' });
  chmodSync(path, 0o600);
  if ((lstatSync(path).mode & 0o777) !== 0o600 || realpathSync(path) !== path) {
    throw new Error('manifest_permissions_invalid');
  }
}

async function main() {
try {
  if (process.versions.node !== '22.23.5') throw new Error('node_runtime_not_pinned');
  if (realpathSync(android) !== android || realpathSync(evidenceRoot) !== evidenceRoot) {
    throw new Error('authorized_root_mismatch');
  }
  if (!['cold-start', 'os-connectivity', 'host-os-connectivity', 'both'].includes(mode)) {
    throw new Error('secondary_user_mode_invalid');
  }
  if (!existsSync(appApk) || !existsSync(testApk)) throw new Error('candidate_apk_missing');
  apkHashes = { app: sha(appApk), test: sha(testApk) };
  if (existsSync(evidenceDirectory)) throw new Error('evidence_run_id_collision');
  mkdirSync(evidenceDirectory, { mode: 0o700 });
  evidenceDirectoryCreated = true;
  chmodSync(evidenceDirectory, 0o700);
  if ((lstatSync(evidenceDirectory).mode & 0o777) !== 0o700 || realpathSync(evidenceDirectory) !== evidenceDirectory) {
    throw new Error('evidence_directory_permissions_invalid');
  }
  const deviceList = requireSuccess(adb(['devices', '-l']), 'adb_devices_failed').output;
  if (!new RegExp(`^${serial}\\s+device\\b`, 'm').test(deviceList)) throw new Error('approved_emulator_unavailable');
  observedAvdName = requireSuccess(adb(['shell', 'getprop', 'ro.boot.qemu.avd_name']), 'isolated_avd_identity_failed').output.trim();
  if (observedAvdName !== isolatedAvdName) throw new Error('isolated_avd_identity_mismatch');
  const users = parseAndroidUsers(requireSuccess(adb(['shell', 'pm', 'list', 'users']), 'user_list_failed').output);
  const foreground = Number(requireSuccess(adb(['shell', 'am', 'get-current-user']), 'foreground_user_failed').output.trim());
  assertOwnerBaseline(users, foreground);
  if (users.length !== 1 || users[0].id !== ownerId) throw new Error('isolated_avd_has_unexpected_users');
  const maxUsers = requireSuccess(adb(['shell', 'pm', 'get-max-users']), 'max_users_failed').output.match(/Maximum supported users:\s*(\d+)/i);
  if (!maxUsers || Number(maxUsers[1]) < 2) throw new Error('secondary_users_unsupported');
  airplaneModeBaseline = readAirplaneMode();
  const installedForOwner = requireSuccess(adb(['shell', 'pm', 'list', 'packages', '--user', String(ownerId)]), 'owner_package_inventory_failed').output;
  const ownerHasApp = installedForOwner.includes(`package:${appPackage}`);
  const ownerHasTest = installedForOwner.includes(`package:${testPackage}`);
  if (ownerHasApp !== ownerHasTest) throw new Error('isolated_avd_candidate_packages_partial');
  const ownerCandidateInstalled = ownerHasApp && ownerHasTest;
  if (ownerCandidateInstalled) {
    const existingHashes = {
      app: installedApkSha256(ownerId, appPackage),
      test: installedApkSha256(ownerId, testPackage),
    };
    if (existingHashes.app !== apkHashes.app || existingHashes.test !== apkHashes.test) {
      throw new Error('isolated_avd_installed_candidate_hash_mismatch');
    }
    apkHashes.installed = { ownerApp: existingHashes.app, ownerTest: existingHashes.test };
  }
  if (preflightOnly) {
    state = 'PREFLIGHT_PASS';
    stage = 'READ_ONLY_PREFLIGHT_PASS';
    return;
  }
  stage = 'CREATE_RUN_USER';
  const created = requireSuccess(adb(['shell', 'pm', 'create-user', '--for-testing', runUserName]), 'create_user_failed');
  try {
    ownedUserId = parseCreatedUserId(created.output);
  } catch {
    const partialList = parseAndroidUsers(requireSuccess(
      adb(['shell', 'pm', 'list', 'users']), 'created_user_reconcile_failed',
    ).output);
    const exactNameMatches = partialList.filter((user) => user.name === runUserName);
    if (exactNameMatches.length !== 1 || exactNameMatches[0].id <= 0) {
      throw new Error('created_user_ownership_unverified');
    }
    ownedUserId = exactNameMatches[0].id;
  }
  const afterCreate = parseAndroidUsers(requireSuccess(
    adb(['shell', 'pm', 'list', 'users']), 'created_user_reconcile_failed',
  ).output);
  assertRunUserOwnership(afterCreate, ownedUserId, runUserName);
  stage = 'PREPARE_PACKAGES';
  if (!ownerCandidateInstalled) {
    requireSuccess(adb(['install', '-r', appApk]), 'candidate_app_install_failed');
    requireSuccess(adb(['install', '-r', testApk]), 'candidate_test_apk_install_failed');
  }
  const installedHashes = {
    ownerApp: installedApkSha256(ownerId, appPackage),
    ownerTest: installedApkSha256(ownerId, testPackage),
  };
  if (installedHashes.ownerApp !== apkHashes.app || installedHashes.ownerTest !== apkHashes.test) {
    throw new Error('owner_candidate_apk_hash_mismatch');
  }
  requireSuccess(adb(['shell', 'pm', 'install-existing', '--user', String(ownedUserId), appPackage]), 'app_package_prepare_failed');
  requireSuccess(adb(['shell', 'pm', 'install-existing', '--user', String(ownedUserId), testPackage]), 'test_package_prepare_failed');
  const packages = requireSuccess(adb(['shell', 'pm', 'list', 'packages', '--user', String(ownedUserId)]), 'run_user_package_check_failed').output;
  if (!packages.includes(`package:${appPackage}`) || !packages.includes(`package:${testPackage}`)) {
    throw new Error('run_user_packages_not_visible');
  }
  installedHashes.runUserApp = installedApkSha256(ownedUserId, appPackage);
  installedHashes.runUserTest = installedApkSha256(ownedUserId, testPackage);
  if (installedHashes.runUserApp !== apkHashes.app || installedHashes.runUserTest !== apkHashes.test) {
    throw new Error('run_user_candidate_apk_hash_mismatch');
  }
  apkHashes.installed = installedHashes;
  const runInstrumentation = requireSuccess(
    adb(['shell', 'pm', 'list', 'instrumentation']),
    'run_user_instrumentation_inventory_failed',
  ).output;
  if (!instrumentationListed(runInstrumentation, runnerComponent)) {
    throw new Error('run_user_test_runner_component_mismatch');
  }
  stage = 'START_AND_SELECT_RUN_USER';
  requireSuccess(adb(['shell', 'am', 'start-user', '-w', String(ownedUserId)]), 'run_user_start_failed');
  requireSuccess(adb(['shell', 'am', 'switch-user', String(ownedUserId)]), 'run_user_switch_failed');
  if (Number(requireSuccess(adb(['shell', 'am', 'get-current-user']), 'run_user_foreground_check_failed').output.trim()) !== ownedUserId) {
    throw new Error('run_user_not_foreground');
  }
  stage = 'CHILD_RUNNER';
  const modes = mode === 'both' ? ['cold-start', 'os-connectivity'] : [mode];
  for (let index = 0; index < modes.length; index += 1) {
    const childMode = modes[index];
    stage = childMode === 'cold-start' ? 'CHILD_COLD_START' : 'CHILD_OS_CONNECTIVITY';
    const childPath = childMode === 'cold-start' ? appRunner : osRunner;
    const args = [childPath, ...childArgs,
      ...(childMode === 'os-connectivity' ? ['--production-os-connectivity'] : []),
      ...(childMode === 'host-os-connectivity' ? ['--host-os-connectivity'] : [])];
    const environment = {
      ...process.env,
      LS_SP02_05_ANDROID_USER_ID: String(ownedUserId),
      LS_SP02_05_ANDROID_USER_NAME: runUserName,
      LS_SP02_05_PACKAGES_PREPARED: '1',
      LS_SP02_05_PARENT_RUN_ID: runId,
      LS_SP02_05_CHILD_RUN_ID: childRunIds[index],
      ...(childMode === 'os-connectivity' || childMode === 'host-os-connectivity'
        ? { LS_SP02_05_OS_API_PORT: process.env.LS_SP02_05_OS_API_PORT || '43216' } : {}),
      LUMINO_ANDROID_DEVICE: serial,
    };
    const child = spawnSync(process.execPath, args, {
      cwd: android,
      env: environment,
      encoding: 'utf8',
      maxBuffer: 2_000_000,
    });
    childExitCode = Number.isInteger(child.status) ? child.status : null;
    childResults.push({
      mode: childMode,
      childRunId: childRunIds[index],
      exitCode: childExitCode,
      signal: ['SIGABRT', 'SIGINT', 'SIGKILL', 'SIGTERM'].includes(child.signal) ? child.signal : null,
      spawnFailed: Boolean(child.error),
    });
    if (child.error || childExitCode !== 0) throw new Error('child_runner_failed');
  }
  stage = 'CHILD_RUNNERS_COMPLETED';
  state = preflightOnly ? 'PREFLIGHT_PASS' : 'CHILD_COMPLETED';
} catch (error) {
  failureCategory = /^[a-z0-9_]{1,80}$/.test(error?.category ?? '') ? error.category
    : /^[a-z0-9_]{1,80}$/.test(error?.message ?? '') ? error.message : 'unclassified_failure';
  primaryFailureCategory = failureCategory;
} finally {
  if (airplaneModeBaseline !== null) {
    try {
      restoreAirplaneMode();
    } catch (error) {
      airplaneModeRestoration = 'UNVERIFIED';
      state = 'FAILED';
      cleanupFailureCategory = /^[a-z0-9_]{1,80}$/.test(error?.message ?? '')
        ? error.message : 'airplane_restore_unverified';
      failureCategory ??= cleanupFailureCategory;
    }
  }
  if (ownedUserId === null && stage === 'CREATE_RUN_USER') {
    try {
      const partialList = parseAndroidUsers(requireSuccess(
        adb(['shell', 'pm', 'list', 'users']), 'cleanup_partial_create_reconcile_failed',
      ).output);
      const exactNameMatches = partialList.filter((user) => user.name === runUserName);
      if (exactNameMatches.length === 1 && exactNameMatches[0].id > 0) {
        ownedUserId = exactNameMatches[0].id;
      }
    } catch {
      cleanupFailureCategory = 'created_user_ownership_unverified';
      failureCategory ??= cleanupFailureCategory;
    }
  }
  if (ownedUserId !== null) {
    try {
      const users = parseAndroidUsers(requireSuccess(adb(['shell', 'pm', 'list', 'users']), 'cleanup_user_list_failed').output);
      assertRunUserOwnership(users, ownedUserId, runUserName);
      const foregroundResult = requireSuccess(adb(['shell', 'am', 'get-current-user']), 'cleanup_foreground_check_failed');
      const currentUser = Number(foregroundResult.output.trim());
      if (currentUser === ownedUserId) {
        requireSuccess(adb(['shell', 'am', 'switch-user', String(ownerId)]), 'cleanup_switch_owner_failed');
      } else if (currentUser !== ownerId) {
        throw new Error('cleanup_foreground_not_owned');
      }
      if (Number(requireSuccess(adb(['shell', 'am', 'get-current-user']), 'cleanup_owner_foreground_check_failed').output.trim()) !== ownerId) {
        throw new Error('cleanup_owner_not_foreground');
      }
      requireSuccess(adb(['shell', 'am', 'stop-user', '-w', String(ownedUserId)]), 'cleanup_stop_user_failed');
      const beforeRemove = parseAndroidUsers(requireSuccess(adb(['shell', 'pm', 'list', 'users']), 'cleanup_reconcile_before_remove_failed').output);
      assertRunUserOwnership(beforeRemove, ownedUserId, runUserName);
      requireSuccess(adb(['shell', 'pm', 'remove-user', '--wait', String(ownedUserId)]), 'cleanup_remove_user_failed');
      let afterRemove = [];
      const removalDeadline = Date.now() + 15_000;
      while (Date.now() < removalDeadline) {
        afterRemove = parseAndroidUsers(requireSuccess(adb(['shell', 'pm', 'list', 'users']), 'cleanup_reconcile_after_remove_failed').output);
        if (!afterRemove.some((user) => user.id === ownedUserId || user.name === runUserName)) break;
        Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 250);
      }
      if (afterRemove.some((user) => user.id === ownedUserId || user.name === runUserName)) {
        throw new Error('cleanup_run_user_still_present');
      }
      const finalForeground = Number(requireSuccess(
        adb(['shell', 'am', 'get-current-user']), 'cleanup_final_foreground_check_failed',
      ).output.trim());
      assertOwnerBaseline(afterRemove, finalForeground);
      cleanup = 'PASS';
    } catch (error) {
      cleanup = 'UNVERIFIED';
      cleanupFailureCategory = /^[a-z0-9_]{1,80}$/.test(error?.message ?? '') ? error.message : 'cleanup_ownership_unverified';
      failureCategory ??= cleanupFailureCategory;
      state = 'FAILED';
    }
  } else {
    cleanup = 'NOT_CREATED';
  }
  if (evidenceDirectoryCreated) {
    try { writeManifest(); } catch { state = 'FAILED'; cleanupFailureCategory = 'manifest_write_failed'; failureCategory ??= cleanupFailureCategory; }
  }
  if (state === 'FAILED' && failureCategory === null) failureCategory = 'secondary_user_run_failed';
  process.exitCode = state === 'FAILED' || cleanup === 'UNVERIFIED' ? 1 : 0;
}
}

main().catch(() => { process.exitCode = 1; });
