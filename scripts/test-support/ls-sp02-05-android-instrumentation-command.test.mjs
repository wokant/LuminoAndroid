import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import {
  buildInstrumentationArgs,
  instrumentationListed,
  instrumentationComponent,
} from './ls-sp02-05-android-instrumentation-command.mjs';

const testPackage = 'com.wokant.luminostudy.dev.test';
const runnerClass = 'com.wokant.luminostudy.LuminoHiltTestRunner';

test('serializes the instrumentation component declared by the test APK manifest', () => {
  const gradleConfig = readFileSync(join(import.meta.dirname, '../../app/build.gradle.kts'), 'utf8');
  const testRunner = readFileSync(join(import.meta.dirname, '../../app/src/androidTest/java/com/wokant/luminostudy/LuminoHiltTestRunner.kt'), 'utf8');
  assert.match(gradleConfig, /require\(!isolatedPhysicalLiveRunner \|\| isolatedPhysicalTestPackage\)/);
  assert.match(gradleConfig, /testInstrumentationRunner\s*=\s*if \(isolatedPhysicalLiveRunner\)\s*\{\s*"androidx\.test\.runner\.AndroidJUnitRunner"\s*\}\s*else\s*\{\s*"com\.wokant\.luminostudy\.LuminoHiltTestRunner"\s*\}/);
  assert.match(testRunner, /class\s+LuminoHiltTestRunner\s*:\s*AndroidJUnitRunner\(\)/);
  assert.equal(
    instrumentationComponent(testPackage, runnerClass),
    'com.wokant.luminostudy.dev.test/com.wokant.luminostudy.LuminoHiltTestRunner',
  );
});

test('recognizes only the exact registered instrumentation component', () => {
  const component = instrumentationComponent(testPackage, runnerClass);
  assert.equal(instrumentationListed(`instrumentation:${component} (target=com.wokant.luminostudy.dev)`, component), true);
  assert.equal(instrumentationListed('instrumentation:com.wokant.luminostudy.dev.test/androidx.test.runner.AndroidJUnitRunner', component), false);
  assert.equal(instrumentationListed('', component), false);
});

test('keeps production Application mode as an explicit OS-callback-only instrumentation extra', () => {
  const common = buildInstrumentationArgs({
    serial: 'emulator-5554', testPackage, runnerClass,
    testMethod: 'com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest#validatedSystemNetworkRestorationRefreshesVisibleSchedule',
    extras: ['-e', 'applicationMode', 'production', '-e', 'apiPort', '43216'],
  });
  assert.deepEqual(common, [
    '-s', 'emulator-5554', 'shell', 'am', 'instrument', '-w', '-r',
    '-e', 'class',
    'com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest#validatedSystemNetworkRestorationRefreshesVisibleSchedule',
    '-e', 'applicationMode', 'production', '-e', 'apiPort', '43216',
    'com.wokant.luminostudy.dev.test/com.wokant.luminostudy.LuminoHiltTestRunner',
  ]);
});

test('builds the Hilt cold-start component without production Application override', () => {
  const args = buildInstrumentationArgs({
    serial: 'emulator-5554', testPackage, runnerClass,
    testMethod: 'com.wokant.luminostudy.offline.OfflineColdStartHiltTest#seedEncryptedSnapshotsForProcessRestart',
    extras: ['-e', 'runId', 'a'.repeat(32), '-e', 'coldStartPhase', 'seed'],
  });
  assert.equal(args.includes('applicationMode'), false);
  assert.equal(args.at(-1), 'com.wokant.luminostudy.dev.test/com.wokant.luminostudy.LuminoHiltTestRunner');
});

test('rejects invalid component and unsafe extra values', () => {
  assert.throws(() => instrumentationComponent('bad package', runnerClass), /instrumentation_component_invalid/);
  assert.throws(() => buildInstrumentationArgs({
    serial: 'emulator-5554', testPackage, runnerClass, testMethod: 'Test#method',
    extras: ['-e', 'Authorization', 'Bearer secret'],
  }), /instrumentation_extra_invalid/);
});
