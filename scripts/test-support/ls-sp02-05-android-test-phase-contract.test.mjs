import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { androidTestPhases, sanitizeAndroidTestPhases } from './ls-sp02-05-android-test-phase-contract.mjs';

const androidTestSource = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/Android/LuminoAndroid-Sprint02-05-SubjectsSchedule/app/src/androidTest/java/com/wokant/luminostudy/offline/SubjectsScheduleBackendOfflineIntegrationTest.kt';
const osCallbackSource = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/Android/LuminoAndroid-Sprint02-05-SubjectsSchedule/app/src/androidTest/java/com/wokant/luminostudy/offline/ConnectivityOsCallbackInstrumentedTest.kt';
const liveRunnerSource = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/Android/LuminoAndroid-Sprint02-05-SubjectsSchedule/scripts/test-support/ls-sp02-05-android-live-runner.mjs';

test('the receipt contract exactly covers every phase emitted by Android instrumentation', () => {
  const source = readFileSync(androidTestSource, 'utf8');
  const callbackSource = readFileSync(osCallbackSource, 'utf8');
  const enumBody = source.match(/private enum class LiveSubjectsSchedulePhase\([^)]*\)\s*\{([\s\S]*?)\n\}/)?.[1];
  assert.ok(enumBody, 'Android test phase enum must be present');
  const emitted = [...enumBody.matchAll(/\w+\("([a-z0-9_]+)"\)/g)].map((match) => match[1]);
  const callbackPhases = [...callbackSource.matchAll(/diagnosticPhase = "([a-z0-9_]+)"/g)].map((match) => match[1]);
  for (const phase of callbackPhases) if (!emitted.includes(phase)) emitted.push(phase);
  assert.deepEqual([...androidTestPhases], emitted);
  assert.deepEqual(sanitizeAndroidTestPhases(emitted), emitted);
});

test('phase receipt rejects unknown values and duplicate overflow', () => {
  assert.throws(() => sanitizeAndroidTestPhases(['unapproved_phase']), /Invalid phase list/);
  assert.throws(() => sanitizeAndroidTestPhases([androidTestPhases[0], androidTestPhases[0]]), /Invalid phase list/);
  assert.throws(() => sanitizeAndroidTestPhases(Array(androidTestPhases.length + 1).fill(androidTestPhases[0])), /Invalid phase list/);
});

test('callback bridge removes and restores only exact run-owned API reverse with verified TCP state', () => {
  const runner = readFileSync(liveRunnerSource, 'utf8');
  const parserSource = runner.match(/function adbReversePortStatus\(output, port\) \{[\s\S]*?\n\}/)?.[0];
  assert.ok(parserSource, 'Exact reverse mapping parser must be present');
  const parseReversePortStatus = new Function('serial', `${parserSource}; return adbReversePortStatus;`)('emulator-5554');
  assert.equal(parseReversePortStatus('emulator-5554 tcp:43216 tcp:43216\n', 43216), 'exact');
  assert.equal(parseReversePortStatus('emulator-5554 tcp:43216 tcp:43216\n', 43217), 'absent');
  assert.equal(parseReversePortStatus('emulator-5554 tcp:43216 tcp:9999\n', 43216), 'conflict');
  assert.equal(parseReversePortStatus('other-device tcp:43216 tcp:43216\n', 43216), 'absent');

  const transitionStart = runner.indexOf('async function transitionApiReverse(mapped)');
  const transitionEnd = runner.indexOf('function academicHttpRequestCount()', transitionStart);
  const transition = runner.slice(transitionStart, transitionEnd);
  assert.ok(transition.indexOf("'reverse', '--remove', 'tcp:' + ports.backend")
    < transition.indexOf('await verifyApiAndBridgeReverse(mapped)'));
  assert.ok(transition.indexOf("'reverse', 'tcp:' + ports.backend")
    < transition.indexOf('await verifyApiAndBridgeReverse(mapped)'));
  assert.ok(transition.indexOf('await verifyApiAndBridgeReverse(mapped)')
    < transition.indexOf("'shell', 'toybox', 'nc'"));

  const cleanupStart = runner.indexOf('let deviceReverseClean = true;');
  const cleanupEnd = runner.indexOf('let dockerClean = true;', cleanupStart);
  const cleanup = runner.slice(cleanupStart, cleanupEnd);
  assert.match(cleanup, /status === 'conflict'[\s\S]*?continue/);
  assert.match(cleanup, /status === 'exact'[\s\S]*?reverse', '--remove'/);
  assert.doesNotMatch(cleanup, /status === 'absent'[\s\S]*?reverse', '--remove'/);

  const databaseFilesStart = runner.indexOf('const databaseFiles = [', cleanupStart);
  const databaseFilesEnd = runner.indexOf('];', databaseFilesStart);
  const deletedDatabaseAllowlist = runner.slice(databaseFilesStart, databaseFilesEnd);
  assert.doesNotMatch(deletedDatabaseAllowlist, /db-journal/);
  const databaseCleanup = runner.slice(databaseFilesStart, runner.indexOf('appDatabaseClean =', databaseFilesStart) + 180);
  assert.match(databaseCleanup, /const databaseJournalFiles = \[/);
  assert.match(databaseCleanup, /journalChecks\.some\(\(check\) => check\.code === 0\) \? 'FAIL'/);
  assert.match(databaseCleanup, /journalChecks\.some\(\(check\) => check\.code !== 1\) \? 'UNVERIFIED'/);
  assert.match(databaseCleanup, /databaseJournalFiles\.map\(\(file\) => spawnResult\('adb',[\s\S]*?'test', '-e', file/);
  const preflightJournalCheck = runner.slice(runner.indexOf('const journalPaths = ['), runner.indexOf('productionAppStateWasClean = true'));
  assert.match(preflightJournalCheck, /ls-sp02-05-' \+ runId \+ '\.db-journal/);
  assert.match(preflightJournalCheck, /ls-sp02-05-cold-start-' \+ runId \+ '\.db-journal/);
  assert.match(preflightJournalCheck, /lumino_offline_v1\.db-journal/);
  assert.match(preflightJournalCheck, /synthetic_database_journal_preexisting/);
});

test('cold-start callback test kills only isolated app while offline and proves audit boundaries', () => {
  const runner = readFileSync(liveRunnerSource, 'utf8');
  const callback = readFileSync(osCallbackSource, 'utf8');
  const firstOfflineSchedule = callback.indexOf('postPhase(bridgePort, deviceHost, "offline_schedule_visible")');
  const processStop = callback.indexOf('postPhase(bridgePort, deviceHost, "offline_process_stop_requested")');
  const forceStop = callback.indexOf('am force-stop --user current ${BuildConfig.APPLICATION_ID}', processStop);
  const relaunch = callback.indexOf('osCallbackMainActivityLaunchCommand()', forceStop);
  const subjectsAfterRelaunch = callback.indexOf('offline_subjects_visible_after_relaunch', relaunch);
  const scheduleAfterRelaunch = callback.indexOf('offline_schedule_visible_after_relaunch', subjectsAfterRelaunch);
  const restore = callback.indexOf('postPhase(bridgePort, deviceHost, "network_restore_requested")', scheduleAfterRelaunch);
  assert.ok(firstOfflineSchedule < processStop && processStop < forceStop && forceStop < relaunch
    && relaunch < subjectsAfterRelaunch && subjectsAfterRelaunch < scheduleAfterRelaunch
    && scheduleAfterRelaunch < restore);
  assert.match(callback, /BuildConfig\.APPLICATION_ID == "com\.wokant\.luminostudy\.dev\.sp02physical\.ls0505"/);
  assert.match(callback, /appProcess\.isBlank\(\)/);
  assert.match(runner, /academicRequestCount === offlineAcademicRequestBaseline/);
  assert.match(runner, /academicRequestCount > offlineAcademicRequestBaseline/);
  assert.match(runner, /noAcademicHttpDuringOffline/);
  assert.match(runner, /academicHttpAfterReconnectVerified/);
});

test('temporary app-file cleanup passes only when every exact test-e result is absent', () => {
  const runner = readFileSync(liveRunnerSource, 'utf8');
  const helperSource = runner.match(/function classifyOwnedFileAbsence\(removeCode, checks\) \{[\s\S]*?\n\}/)?.[0];
  assert.ok(helperSource, 'Strict app file absence classifier must be present');
  const classify = new Function(`${helperSource}; return classifyOwnedFileAbsence;`)();
  assert.equal(classify(0, [{ code: 1 }, { code: 1 }]), 'PASS');
  assert.equal(classify(0, [{ code: 1 }, { code: 0 }]), 'FAIL');
  assert.equal(classify(0, [{ code: 1 }, { code: 2 }]), 'UNVERIFIED');
  assert.equal(classify(1, [{ code: 1 }]), 'FAIL');
  assert.match(runner, /appFilesClean = classifyOwnedFileAbsence\(remove\.code, checks\)/);
});

test('Docker cleanup requires exact container absence or matching ownership', () => {
  const runner = readFileSync(liveRunnerSource, 'utf8');
  const helperSource = runner.match(/function classifyOwnedContainer\(inspection, name, ownerId\) \{[\s\S]*?\n\}/)?.[0];
  assert.ok(helperSource);
  const classify = new Function(`${helperSource}; return classifyOwnedContainer;`)();
  const name = 'lumino-ls-sp02-05-4b9a5ef389';
  const ownerId = '4b9a5ef38910a9914c9bd068016f9945';
  assert.equal(classify({ code: 0, stdout: ownerId + '\n' }, name, ownerId), 'owned');
  assert.equal(classify({ code: 0, stdout: 'another-run' }, name, ownerId), 'unverified');
  for (const kind of ['object', 'container']) {
    const absent = { code: 1, stderr: `Error response from daemon: No such ${kind}: ${name}\n` };
    assert.equal(classify(absent, name, ownerId), 'absent');
    assert.equal(classify(absent, name + '-other', ownerId), 'unverified');
  }
  assert.equal(classify({ code: 1, stderr: 'permission denied' }, name, ownerId), 'unverified');
});
