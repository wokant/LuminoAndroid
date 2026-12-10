import { createRequire } from 'node:module';
import { createHash, randomBytes, randomUUID, timingSafeEqual } from 'node:crypto';
import { spawn, execFileSync } from 'node:child_process';
import { createServer } from 'node:http';
import { createServer as createNetServer } from 'node:net';
import { chmodSync, copyFileSync, existsSync, lstatSync, mkdirSync, readFileSync, realpathSync, unlinkSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { parseInstrumentationResult } from './ls-sp02-05-android-instrumentation-result.mjs';
import { handleAndroidTestReceipt } from './ls-sp02-05-android-receipt-validator.mjs';
import { summarizeScheduleResponse, validateScheduleDiagnostic } from './ls-sp02-05-host-schedule-diagnostic.mjs';
import { sanitizeBackendStartResult } from './ls-sp02-05-backend-start-result.mjs';
import { sanitizeBackendChildDiagnostic } from './ls-sp02-05-backend-child-diagnostic.mjs';
import { hostModeEntryPhase, selectRunMode } from './ls-sp02-05-android-run-mode.mjs';
import { centerOf, classifyLoginUi, findUiNode, hostCallbackTerminal, hostLoginEntrySteps, loginCredentialPresence, loginSubmitUiSignals, parseAllowlistedUiNodes, passwordFieldFocused, separateFailureCategories, syntheticCredentialValidity, syntheticInputArgs, validateHostCallbackPhases } from './ls-sp02-05-android-host-ui.mjs';
import {
  bridgeAuthProbeArtifactName,
  classifyTcpProbe,
  executeHttpProbe,
} from './ls-sp02-05-android-http-probe.mjs';
import { assertRunUserOwnership, parseAndroidUsers, scopedAdbShellArgs, scopedUserIdModeAllowed } from './ls-sp02-05-android-test-user.mjs';
import { buildInstrumentationArgs } from './ls-sp02-05-android-instrumentation-command.mjs';

const android = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/Android/LuminoAndroid-Sprint02-05-SubjectsSchedule';
const backend = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/Web/LuminoWeb-Sprint02-BackendGrant-Integrated/backend';
const iosHelpers = '/Users/leomendez/Documents/Wokant/Lumino Worktrees/iOS/Luminoios-Sprint02-05-SubjectsSchedule/LuminoStudy/scripts/test-support';
const evidenceRoot = '/Users/leomendez/Documents/Wokant/Lumino Docs/Evidence/Sprint02/Android/LS-SP02-05';
const fixturePath = join(iosHelpers, 'ls-sp01-07-schedule-fixture.mjs');
const bootPath = join(android, 'scripts/test-support/ls-sp02-05-android-backend-entrypoint.ts');
const httpLifecycleHookPath = join(android, 'scripts/test-support/ls-sp02-05-http-lifecycle-hook.cjs');
const httpLifecycleHookTestPath = join(android, 'scripts/test-support/ls-sp02-05-http-lifecycle-hook.test.cjs');
const routeInspectorPath = join(android, 'scripts/test-support/ls-sp02-05-route-inspector.cjs');
const routeInspectorTestPath = join(android, 'scripts/test-support/ls-sp02-05-route-inspector.test.cjs');
const backendStartResultPath = join(android, 'scripts/test-support/ls-sp02-05-backend-start-result.mjs');
const backendStartResultTestPath = join(android, 'scripts/test-support/ls-sp02-05-backend-start-result.test.mjs');
const authInvocationAuditPath = join(android, 'scripts/test-support/ls-sp02-05-auth-invocation-audit.cjs');
const authInvocationAuditTestPath = join(android, 'scripts/test-support/ls-sp02-05-auth-invocation-audit.test.cjs');
const authPipelineTracePath = join(android, 'scripts/test-support/ls-sp02-05-auth-pipeline-trace.cjs');
const runModePath = join(android, 'scripts/test-support/ls-sp02-05-android-run-mode.mjs');
const runModeTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-run-mode.test.mjs');
const backendMainPath = join(backend, 'src/main.ts');
const backendAuthControllerPath = join(backend, 'src/modules/auth/auth.controller.ts');
const backendAuthServicePath = join(backend, 'src/modules/auth/auth.service.ts');
const backendAppModulePath = join(backend, 'src/app.module.ts');
const backendHttpAuditFileName = 'backend-http-audit.jsonl';
const backendRouteRegistrationFileName = 'backend-route-registration.json';
const correlationPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const fixtureHash = 'd4e54d1ffebf69a58bbfb9e4106c91a7c550aefa560b3e8f41b295a0208ab7f3';
const bootHash = '686fd15846c737abafbcd93dc827d7c9ca8f7e2ab12bbf577c1debbfef3e7860';
const serial = process.env.LUMINO_ANDROID_DEVICE || 'emulator-5554';
const runId = /^[0-9a-f]{32}$/.test(process.env.LS_SP02_05_CHILD_RUN_ID ?? '')
  ? process.env.LS_SP02_05_CHILD_RUN_ID : randomBytes(16).toString('hex');
const bridgeToken = randomBytes(32).toString('hex');
const evidence = join(evidenceRoot, runId);
const container = 'lumino-ls-sp02-05-' + runId.slice(0, 10);
const appApk = join(android, 'app/build/outputs/apk/dev/debug/app-dev-debug.apk');
const testApk = join(android, 'app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk');
const buildConfigPath = join(android, 'app/build/generated/source/buildConfig/dev/debug/com/wokant/luminostudy/BuildConfig.java');
const runnerPath = join(android, 'scripts/test-support/ls-sp02-05-android-live-runner.mjs');
const instrumentationParserPath = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-result.mjs');
const instrumentationParserTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-result.test.mjs');
const backendChildDiagnosticPath = join(android, 'scripts/test-support/ls-sp02-05-backend-child-diagnostic.mjs');
const backendChildDiagnosticTestPath = join(android, 'scripts/test-support/ls-sp02-05-backend-child-diagnostic.test.mjs');
const testPhaseContractPath = join(android, 'scripts/test-support/ls-sp02-05-android-test-phase-contract.mjs');
const testPhaseContractTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-test-phase-contract.test.mjs');
const testReceiptParserPath = join(android, 'scripts/test-support/ls-sp02-05-android-test-receipt.mjs');
const testReceiptParserTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-test-receipt.test.mjs');
const instrumentationCommandPath = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-command.mjs');
const instrumentationCommandTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-instrumentation-command.test.mjs');
const receiptValidatorPath = join(android, 'scripts/test-support/ls-sp02-05-android-receipt-validator.mjs');
const receiptValidatorTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-receipt-validator.test.mjs');
const hostScheduleDiagnosticPath = join(android, 'scripts/test-support/ls-sp02-05-host-schedule-diagnostic.mjs');
const hostScheduleDiagnosticTestPath = join(android, 'scripts/test-support/ls-sp02-05-host-schedule-diagnostic.test.mjs');
const hostUiHelperPath = join(android, 'scripts/test-support/ls-sp02-05-android-host-ui.mjs');
const hostUiHelperTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-host-ui.test.mjs');
const httpProbePath = join(android, 'scripts/test-support/ls-sp02-05-android-http-probe.mjs');
const httpProbeTestPath = join(android, 'scripts/test-support/ls-sp02-05-android-http-probe.test.mjs');
const testSourcePath = join(android, 'app/src/androidTest/java/com/wokant/luminostudy/offline/SubjectsScheduleBackendOfflineIntegrationTest.kt');
const coldStartTestSourcePath = join(android, 'app/src/androidTest/java/com/wokant/luminostudy/offline/OfflineColdStartHiltTest.kt');
const osConnectivityTestSourcePath = join(android, 'app/src/androidTest/java/com/wokant/luminostudy/offline/ConnectivityOsCallbackInstrumentedTest.kt');
const transportSanitizerPath = join(android, 'app/src/androidTest/java/com/wokant/luminostudy/offline/SanitizedTransportFailure.kt');
const transportSanitizerTestPath = join(android, 'app/src/androidTest/java/com/wokant/luminostudy/offline/SanitizedTransportFailureTest.kt');
const liveTestMethod = 'com.wokant.luminostudy.offline.SubjectsScheduleBackendOfflineIntegrationTest#liveSubjectsAndSchedulePersistEncryptedAndReadAfterRoomReopenWhenTransportFails';
const diagnosticTestMethod = 'com.wokant.luminostudy.offline.SubjectsScheduleBackendOfflineIntegrationTest#diagnosticCaptureSentinelFailure';
const osConnectivityTestMethod = 'com.wokant.luminostudy.offline.ConnectivityOsCallbackInstrumentedTest#validatedSystemNetworkRestorationRefreshesVisibleSubjectsAndSchedule';
const runMode = selectRunMode(process.argv);
const runHostBridgeAuthPreflight = runMode.runHostBridgeAuthPreflight;
const hostLoginDiagnosticOnly = runMode.hostLoginDiagnosticOnly;
const hostLoginComparison = runMode.hostLoginComparison;
const diagnosticCaptureOnly = runMode.diagnosticCaptureOnly;
const productionOsConnectivityOnly = runMode.productionOsConnectivityOnly;
const hostOsConnectivityOnly = runMode.hostOsConnectivityOnly;
const physicalOsValidation = productionOsConnectivityOnly || hostOsConnectivityOnly;
const isolatedPackageMode = process.env.LS_SP02_05_ISOLATED_PACKAGE === '1';
const applicationId = isolatedPackageMode ? 'com.wokant.luminostudy.dev.sp02physical.ls0505' : 'com.wokant.luminostudy.dev';
const testApplicationId = applicationId + '.test';
const deviceBridgeHost = isolatedPackageMode ? '127.0.0.1' : '10.0.2.2';
const productionOsApiPort = Number(process.env.LS_SP02_05_OS_API_PORT);
const scopedUserId = process.env.LS_SP02_05_ANDROID_USER_ID === undefined
  ? null : Number(process.env.LS_SP02_05_ANDROID_USER_ID);
const packagesPrepared = process.env.LS_SP02_05_PACKAGES_PREPARED === '1';
const testMethod = productionOsConnectivityOnly ? osConnectivityTestMethod
  : diagnosticCaptureOnly ? diagnosticTestMethod : liveTestMethod;
const hostLoginBeforeInstrumentation = runMode.hostLoginBeforeInstrumentation;
const expectedCandidateHead = '3204581d0c2e56535d3ce2477515d9112b91bf41';
const expectedTestSourceHash = '96ebd3fa34c26ff4db99a17818381ea77246b885a711184dac10aed6993eb8b9';
const expectedAppApkHash = 'c8ba59e0f19b0fabb1b2326c79b361c408e345829ede4bdf5ab186868518e3a4';
const expectedTestApkHash = '7337810739a53e1f1d16219df5d286d2844107977d258a971b39750c958f3d5b';
// The current isolated build is also the candidate recorded by the host-only diagnostic.
// Preserve the separate approvals for historical non-isolated instrumentation.
const isolatedCandidatePins = {
  candidateHead: '09ff9bb091bf76ef536132d4d883037f5dffad0e',
  testSourceSha256: 'c49ede12cbf7e90e82b42990d2d9731d22ce5ede02862b8e925dc22cfb5d2916',
  osConnectivityTestSourceSha256: '982e0b0fde059bb39f9aa9a71c534318ebf6eb255b13041eef711becaaef136d',
  appApkSha256: '6d2d51bff6024821e9c83fdd4335cbba9947059e8161341037b7adbd6fcaf9f5',
  testApkSha256: '13770d930b4ac983dcd3de11edf33ba42b4589c664838259bf432bbc47d54083',
};
const backendRequire = createRequire(join(backend, 'package.json'));
let ownedContainer = false;
let backendProcess;
let backendProcessClosed = false;
let backendStartResult = null;
let backendChildDiagnostic = null;
const backendChildOutput = {
  stdout: [], stderr: [], stdoutBytes: 0, stderrBytes: 0, outputTruncated: false,
};
const backendChildCaptureLimit = 64 * 1024;
let bridge;
const ownedReversePorts = [];
let prisma;
let bridgeState = {};
let stage = 'PREFLIGHT';
let terminal = null;
let ports = {};
let candidateSnapshot = null;
let evidenceDirectoryReady = false;
let instrumentationAttempted = false;
let hostOsCallbackAttempted = false;
let hostOsCallbackPassed = false;
let hostOsUiReached = false;
let hostOsUiXmlPath = null;
let hostOsRemoteScreenshotPath = null;
let hostOsLocalScreenshotPath = null;
let hostOsScreenshot = null;
let hostOsContextWasDelivered = false;
let hostOsAirplaneBaseline = null;
let hostOsAirplaneRestoration = 'NOT_REQUIRED';
let hostOsUiEvidence = [];
let hostOsSubphase = null;
let cleanupFailureCategory = null;
let primaryFailureCategory = null;
let failureCategories = { primaryFailureCategory: null, cleanupFailureCategory: null, terminalFailureCategory: null };
let apksInstalled = false;
let liveTestPassed = false;
let diagnosticCapturePassed = false;
let backendHttpAuditEvents = [];
let backendHttpAuditValid = false;
let backendHttpLifecycleEvents = [];
let backendAuthInvocationEvents = [];
let backendAuthPipelineEvents = [];
let osConnectivityPhases = [];
let osConnectivityFixtureUpdated = false;
let osConnectivityFixtureUpdateCount = 0;
let productionAppStateWasClean = false;
let offlineAcademicRequestBaseline = null;
let academicHttpAfterReconnect = false;
let hostLoginDiagnostic = null;
let hostLoginDiagnosticAttempted = false;
let hostLoginDiagnosticPassed = false;
let hostScheduleDiagnostic = null;
let hostScheduleDiagnosticPassed = false;
let backendRouteRegistration = null;
let backendAuthPipelineEvidencePath = null;
let backendLoginCorrelationVerified = false;
let backendAuthProbeCorrelationVerified = false;
let emulatorHttpBridgeProbeVerified = false;
let emulatorHttpBackendProbeVerified = false;
const httpServiceProbeResults = [];
const backendProcessStates = [];
let preflight = { runId, result: 'INCOMPLETE', checks: {} };
let failureCategory = null;
let failedAtStage = null;
let cleanupState = { backendProcessClean: true, backendSocketClean: 'NOT_REQUIRED', dockerClean: true, appDatabaseClean: 'NOT_REQUIRED' };
const diagnostics = [];

function sha(path) { return createHash('sha256').update(readFileSync(path)).digest('hex'); }
async function installedApkDigest(packageName) {
  const installed = await spawnResult('adb', ['-s', serial, 'shell', 'pm', 'path', '--user', '0', packageName]);
  if (installed.code === 1 && installed.output.trim() === '') return null;
  const match = installed.output.match(/^package:(\/data\/app\/[A-Za-z0-9_./=~-]+\/base\.apk)\s*$/m);
  if (installed.code !== 0 || !match) throw new Error('Isolated package path could not be verified.');
  const digestResult = await spawnResult('adb', ['-s', serial, 'shell', 'sha256sum', match[1]]);
  const digest = digestResult.output.match(/^([a-f0-9]{64})\s+/i)?.[1]?.toLowerCase();
  if (digestResult.code !== 0 || !digest) throw new Error('Isolated APK digest could not be verified.');
  return digest;
}
function backendCodeDigests() {
  const files = [
    ['main.ts', backendMainPath],
    ['auth.controller.ts', backendAuthControllerPath],
    ['auth.service.ts', backendAuthServicePath],
    ['app.module.ts', backendAppModulePath],
  ];
  const digests = files.map(([name, path]) => [name, sha(path)]);
  const fingerprint = createHash('sha256');
  for (const [name, digest] of digests) fingerprint.update(name).update('\0').update(digest).update('\0');
  return {
    backendMainSha256: digests[0][1],
    backendAuthControllerSha256: digests[1][1],
    backendAuthServiceSha256: digests[2][1],
    backendAppModuleSha256: digests[3][1],
    backendCodeFingerprintSha256: fingerprint.digest('hex'),
  };
}
function captureCandidateSnapshot() {
  const candidateHead = execFileSync('git', ['-C', android, 'rev-parse', 'HEAD']).toString('utf8').trim();
  const diff = execFileSync('git', ['-C', android, 'diff', '--binary']);
  const untracked = execFileSync('git', ['-C', android, 'ls-files', '--others', '--exclude-standard', '-z'])
    .toString('utf8').split('\0').filter(Boolean).sort();
  const worktreeHash = createHash('sha256').update(diff);
  for (const file of untracked) worktreeHash.update(file).update('\0').update(readFileSync(join(android, file)));
  return {
    candidateHead,
    worktreeTreeSha256: worktreeHash.digest('hex'),
    runnerSha256: sha(runnerPath),
    backendChildDiagnosticSha256: sha(backendChildDiagnosticPath),
    backendChildDiagnosticTestSha256: sha(backendChildDiagnosticTestPath),
    instrumentationParserSha256: sha(instrumentationParserPath),
    instrumentationParserTestSha256: sha(instrumentationParserTestPath),
    testPhaseContractSha256: sha(testPhaseContractPath),
    testPhaseContractTestSha256: sha(testPhaseContractTestPath),
    testReceiptParserSha256: sha(testReceiptParserPath),
    testReceiptParserTestSha256: sha(testReceiptParserTestPath),
    receiptValidatorSha256: sha(receiptValidatorPath),
    receiptValidatorTestSha256: sha(receiptValidatorTestPath),
    instrumentationCommandSha256: sha(instrumentationCommandPath),
    instrumentationCommandTestSha256: sha(instrumentationCommandTestPath),
    hostScheduleDiagnosticSha256: sha(hostScheduleDiagnosticPath),
    hostScheduleDiagnosticTestSha256: sha(hostScheduleDiagnosticTestPath),
    httpProbeSha256: sha(httpProbePath),
    httpProbeTestSha256: sha(httpProbeTestPath),
    testSourceSha256: sha(testSourcePath),
    coldStartTestSourceSha256: sha(coldStartTestSourcePath),
    osConnectivityTestSourceSha256: sha(osConnectivityTestSourcePath),
    transportSanitizerSha256: sha(transportSanitizerPath),
    transportSanitizerTestSha256: sha(transportSanitizerTestPath),
    appApkSha256: sha(appApk),
    testApkSha256: sha(testApk),
    fixtureHelperSha256: sha(fixturePath),
    backendEntrypointSha256: sha(bootPath),
    httpLifecycleHookSha256: sha(httpLifecycleHookPath),
    httpLifecycleHookTestSha256: sha(httpLifecycleHookTestPath),
    routeInspectorSha256: sha(routeInspectorPath),
    routeInspectorTestSha256: sha(routeInspectorTestPath),
    backendStartResultSha256: sha(backendStartResultPath),
    backendStartResultTestSha256: sha(backendStartResultTestPath),
    authInvocationAuditSha256: sha(authInvocationAuditPath),
    authInvocationAuditTestSha256: sha(authInvocationAuditTestPath),
    authPipelineTraceSha256: sha(authPipelineTracePath),
    runModeSha256: sha(runModePath),
    runModeTestSha256: sha(runModeTestPath),
    ...backendCodeDigests(),
  };
}
function fixtureEnvironment(databaseUrl, databaseName) {
  const allowed = ['PATH', 'HOME', 'TMPDIR', 'LANG', 'LC_ALL'];
  const environment = Object.fromEntries(allowed
    .filter((key) => process.env[key] !== undefined)
    .map((key) => [key, process.env[key]]));
  return {
    ...environment,
    NODE_ENV: 'test',
    DATABASE_URL: databaseUrl,
    LUMINO_BACKEND_ROOT: backend,
    LUMINO_EXPECTED_DATABASE: databaseName,
    LUMINO_EXPECTED_DATABASE_USER: 'postgres',
    LUMINO_LS07_SCHEDULE_SCENARIO: 'populated',
  };
}
function spawnResult(command, args, options = {}) {
  const effectiveArgs = command === 'adb' && scopedUserId !== null && scopedUserId > 0
    ? scopedAdbShellArgs(args, scopedUserId) : args;
  return new Promise((resolve, reject) => {
    const child = spawn(command, effectiveArgs, {
      cwd: options.cwd,
      env: options.env || process.env,
      stdio: [options.input === undefined ? 'ignore' : 'pipe', 'pipe', 'pipe'],
    });
    if (options.input !== undefined) child.stdin.end(options.input);
    const streamChunks = { stdout: [], stderr: [] };
    const combinedChunks = [];
    const byteCounts = { stdout: 0, stderr: 0 };
    let retainedBytes = 0;
    let tooLarge = false;
    const receive = (stream) => (data) => {
      byteCounts[stream] += data.length;
      if (options.discardOutput) return;
      if (retainedBytes + data.length <= 2_000_000) {
        streamChunks[stream].push(data);
        combinedChunks.push(data);
        retainedBytes += data.length;
      } else {
        tooLarge = true;
      }
    };
    child.stdout.on('data', receive('stdout'));
    child.stderr.on('data', receive('stderr'));
    child.once('error', () => {
      const error = new Error('Subprocess could not start.');
      error.processExitCode = null;
      error.processSignal = null;
      error.stdoutBytes = byteCounts.stdout;
      error.stderrBytes = byteCounts.stderr;
      error.outputLimitExceeded = false;
      reject(error);
    });
    child.once('close', (code, signal) => {
      const result = {
        code: code ?? 1,
        signal: signal ?? null,
        stdout: Buffer.concat(streamChunks.stdout).toString('utf8'),
        stderr: Buffer.concat(streamChunks.stderr).toString('utf8'),
        output: Buffer.concat(combinedChunks).toString('utf8'),
        stdoutBytes: byteCounts.stdout,
        stderrBytes: byteCounts.stderr,
      };
      if (tooLarge) {
        const error = new Error('Bounded subprocess output was exceeded.');
        error.processExitCode = result.code;
        error.processSignal = result.signal;
        error.stdoutBytes = result.stdoutBytes;
        error.stderrBytes = result.stderrBytes;
        error.outputLimitExceeded = true;
        reject(error);
      } else {
        resolve(result);
      }
    });
  });
}
const uiRemoteBase = '/sdcard/Download/ls-sp02-05-' + runId;
async function hostUiDump() {
  const path = uiRemoteBase + '-ui.xml';
  hostOsUiXmlPath = path;
  const dump = await spawnResult('adb', ['-s', serial, 'shell', 'uiautomator', 'dump', path]);
  if (dump.code !== 0) throw new Error('host_ui_dump_failed');
  const read = await spawnResult('adb', ['-s', serial, 'shell', 'cat', path]);
  if (read.code !== 0) throw new Error('host_ui_read_failed');
  try {
    return parseAllowlistedUiNodes(read.stdout);
  } finally {
    const removed = await spawnResult('adb', ['-s', serial, 'shell', 'rm', '-f', path]);
    const absent = await spawnResult('adb', ['-s', serial, 'shell', 'test', '-e', path]);
    hostOsUiXmlPath = null;
    if (removed.code !== 0 || absent.code !== 1) throw new Error('host_ui_xml_cleanup_unverified');
  }
}
async function waitForHostUi(predicate, label, timeoutMs = 30_000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const nodes = await hostUiDump();
    if (predicate(nodes)) return nodes;
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  throw new Error('host_ui_timeout_' + label);
}
async function observeHostLoginOutcome(timeoutMs = 30_000) {
  const deadline = Date.now() + timeoutMs;
  let nodes = [];
  let state = 'form_unchanged';
  let loadingObserved = false;
  while (Date.now() < deadline) {
    nodes = await hostUiDump();
    state = classifyLoginUi(nodes);
    loadingObserved ||= loginSubmitUiSignals(nodes).loadingVisible;
    if (state !== 'form_unchanged') return { state, nodes, loadingObserved };
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  return { state, nodes, loadingObserved };
}
async function hostTap(bounds) {
  const point = centerOf(bounds);
  if (!point) throw new Error('host_ui_target_bounds_missing');
  const result = await spawnResult('adb', ['-s', serial, 'shell', 'input', 'tap', String(point[0]), String(point[1])]);
  if (result.code !== 0) throw new Error('host_ui_tap_failed');
}
async function hostTapLabel(nodes, label) {
  const node = findUiNode(nodes, { label });
  if (!node?.bounds) throw new Error('host_ui_target_missing_' + label.toLowerCase().replace(/[^a-z0-9]+/g, '_'));
  await hostTap(node.bounds);
}
async function hostTypeSynthetic(value) {
  const result = await spawnResult('adb', ['-s', serial, ...syntheticInputArgs(value)], { discardOutput: true });
  if (result.code !== 0) throw new Error('host_synthetic_input_failed');
}
async function verifyUiInputCanaryAndRestart() {
  let nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Email' || item.label === 'Correo electrónico'), 'input_canary_login');
  const emailField = nodes.find((item) => item.editable && item.bounds);
  if (!emailField) throw new Error('host_input_canary_email_field_missing');
  await hostTap(emailField.bounds);
  let canary = 'synthetic.canary@example.invalid';
  await hostTypeSynthetic(canary);
  canary = '';
  const observation = loginCredentialPresence(await hostUiDump());
  hostOsUiEvidence.push({ phase: 'ui_input_canary', emailHasValue: observation.emailHasValue });
  if (!observation.emailHasValue) throw new Error('host_ui_input_canary_not_observed');
  const stopped = await spawnResult('adb', ['-s', serial, 'shell', 'am', 'force-stop', 'com.wokant.luminostudy.dev']);
  if (stopped.code !== 0) throw new Error('host_input_canary_app_restart_failed');
  const launch = await spawnResult('adb', ['-s', serial, 'shell', 'am', 'start', '--user', String(scopedUserId), '-W', '-n', 'com.wokant.luminostudy.dev/com.wokant.luminostudy.MainActivity']);
  if (launch.code !== 0 || !/^Status:\s*ok$/m.test(launch.output)) throw new Error('host_input_canary_app_restart_failed');
  nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Email' || item.label === 'Correo electrónico'), 'input_canary_fresh_login');
  return nodes;
}
async function hostImeAction(keyCode, category) {
  if (![61, 66].includes(keyCode)) throw new Error('host_ime_key_not_allowlisted');
  const result = await spawnResult('adb', ['-s', serial, 'shell', 'input', 'keyevent', String(keyCode)]);
  if (result.code !== 0) throw new Error(category);
}
async function hostDismissKeyboard(category) {
  const result = await spawnResult('adb', ['-s', serial, 'shell', 'input', 'keyevent', '4']);
  if (result.code !== 0) throw new Error(category);
}
async function hostSetAirplane(enabled) {
  const result = await spawnResult('adb', ['-s', serial, 'shell', 'cmd', 'connectivity', 'airplane-mode', enabled ? 'enable' : 'disable']);
  if (result.code !== 0) throw new Error('host_airplane_mode_command_failed');
  await waitFor(async () => {
    const state = await spawnResult('adb', ['-s', serial, 'shell', 'settings', 'get', 'global', 'airplane_mode_on']);
    return state.code === 0 && state.output.trim() === (enabled ? '1' : '0');
  }, 'airplane mode ' + (enabled ? 'enabled' : 'disabled'));
}
async function hostBackendProbe(shouldConnect) {
  const probe = await emulatorTcpProbe('emulator_backend_tcp', ports.backend);
  httpServiceProbeResults.push({ ...probe, expectedReachable: shouldConnect });
  if (probe.passed !== shouldConnect) throw new Error('host_network_probe_mismatch');
  return probe;
}
async function hostPostPhase(phase) {
  const response = await fetch('http://127.0.0.1:' + ports.bridge + '/os-connectivity-phase', {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ phase }), signal: AbortSignal.timeout(5_000),
  });
  if (response.status !== 204) throw new Error('host_os_phase_rejected');
}
async function captureHostAcademicScreenshot() {
  const remotePath = uiRemoteBase + '-academic.png';
  const localPath = join(evidence, 'host-os-callback-academic-screen.png');
  hostOsRemoteScreenshotPath = remotePath;
  hostOsLocalScreenshotPath = localPath;
  const capture = await spawnResult('adb', ['-s', serial, 'shell', 'screencap', '-p', remotePath]);
  if (capture.code !== 0) throw new Error('host_screenshot_capture_failed');
  const pull = await spawnResult('adb', ['-s', serial, 'pull', remotePath, localPath]);
  if (pull.code !== 0) throw new Error('host_screenshot_pull_failed');
  if (!existsSync(localPath)) throw new Error('host_screenshot_file_missing');
  chmodSync(localPath, 0o600);
  const bytes = readFileSync(localPath);
  const recorded = writePrivatePng('host-os-callback-academic-screen-verified.png', bytes);
  unlinkSync(localPath);
  hostOsLocalScreenshotPath = null;
  const remove = await spawnResult('adb', ['-s', serial, 'shell', 'rm', '-f', remotePath]);
  if (remove.code !== 0) throw new Error('host_screenshot_remote_cleanup_failed');
  hostOsRemoteScreenshotPath = null;
  return recorded;
}
async function runHostOsCallback() {
  hostOsCallbackAttempted = true;
  stage = 'HOST_OS_APP_LAUNCH';
  hostOsSubphase = 'verify_avd_identity';
  const avd = await spawnResult('adb', ['-s', serial, 'shell', 'getprop', 'ro.boot.qemu.avd_name']);
  if (avd.code !== 0 || avd.output.trim() !== 'LuminoStudy_SP02_Android36_Isolated') throw new Error('host_callback_avd_identity_mismatch');
  hostOsSubphase = 'verify_run_user_owner';
  const users = await spawnResult('adb', ['-s', serial, 'shell', 'pm', 'list', 'users']);
  if (users.code !== 0) throw new Error('host_callback_user_list_unverified');
  assertRunUserOwnership(parseAndroidUsers(users.output), scopedUserId,
    process.env.LS_SP02_05_ANDROID_USER_NAME || '');
  for (const [packageName, apkPath] of [
    ['com.wokant.luminostudy.dev', appApk], ['com.wokant.luminostudy.dev.test', testApk],
  ]) {
    hostOsSubphase = packageName.endsWith('.test') ? 'verify_test_apk_hash' : 'verify_app_apk_hash';
    const installed = await spawnResult('adb', ['-s', serial, 'shell', 'pm', 'path', '--user', String(scopedUserId), packageName]);
    const match = installed.output.match(/^package:(\/data\/app\/[A-Za-z0-9_./=~-]+\/base\.apk)\s*$/m);
    if (installed.code !== 0 || !match) throw new Error('host_callback_apk_path_unverified');
    const installedHash = await spawnResult('adb', ['-s', serial, 'shell', 'sha256sum', match[1]]);
    const digest = installedHash.output.match(/^([a-f0-9]{64})\s+/i)?.[1]?.toLowerCase();
    if (installedHash.code !== 0 || digest !== sha(apkPath)) {
      throw new Error('host_callback_installed_apk_hash_mismatch');
    }
  }
  hostOsSubphase = 'verify_foreground_user';
  const userCheck = await spawnResult('adb', ['-s', serial, 'shell', 'am', 'get-current-user']);
  if (scopedUserId === null || userCheck.code !== 0 || userCheck.output.trim() !== String(scopedUserId)) {
    throw new Error('host_callback_run_user_unverified');
  }
  hostOsSubphase = 'verify_airplane_baseline';
  const airplane = await spawnResult('adb', ['-s', serial, 'shell', 'settings', 'get', 'global', 'airplane_mode_on']);
  if (airplane.code !== 0 || airplane.output.trim() !== '0') throw new Error('host_callback_airplane_baseline_not_online');
  hostOsSubphase = 'verify_empty_app_state';
  const appState = await spawnResult('adb', ['-s', serial, 'shell', 'run-as', 'com.wokant.luminostudy.dev', 'test', '-e', 'shared_prefs/lumino_secure_session.xml']);
  if (appState.code !== 1) throw new Error('host_callback_app_session_not_empty');
  hostOsAirplaneBaseline = false;
  hostOsContextWasDelivered = true;
  bridgeState.fixtureContextDeliveredToAndroid = false;
  hostOsSubphase = 'verify_synthetic_context';
  const context = bridgeState.context;
  if (!context || !context.email || !context.password) throw new Error('host_callback_synthetic_context_unavailable');
  const fixtureValidity = syntheticCredentialValidity(context.email, context.password);
  hostOsUiEvidence.push({ phase: 'synthetic_fixture_validity', ...fixtureValidity });
  if (!fixtureValidity.syntheticEmailMatchesClientPattern || !fixtureValidity.syntheticPasswordMeetsMinLength) {
    throw new Error('host_synthetic_fixture_client_validation_failed');
  }
  hostOsSubphase = 'launch_main_activity';
  const launch = await spawnResult('adb', ['-s', serial, 'shell', 'am', 'start', '--user', String(scopedUserId), '-W', '-n', 'com.wokant.luminostudy.dev/com.wokant.luminostudy.MainActivity']);
  if (launch.code !== 0 || !/^Status:\s*ok$/m.test(launch.output)) throw new Error('host_callback_main_activity_launch_failed');
  let nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Email' || item.label === 'Correo electrónico'), 'login');
  hostOsUiReached = true;
  hostOsSubphase = 'login_ui_ready';
  hostOsSubphase = 'ui_input_canary';
  nodes = await verifyUiInputCanaryAndRestart();
  const editableNodes = nodes.filter((item) => item.editable && item.bounds);
  if (editableNodes.length < 2) throw new Error('host_callback_login_fields_missing');
  const loginSteps = hostLoginEntrySteps();
  const expectedLoginSteps = ['tap_email', 'type_email_input', 'ime_next', 'type_password_input',
    'ime_done_submit', 'wait_submit_result'];
  if (loginSteps.length !== expectedLoginSteps.length
    || loginSteps.some((step, index) => step !== expectedLoginSteps[index])) {
    throw new Error('host_login_sequence_canary_failed');
  }
  hostOsSubphase = 'login_email_entry';
  await hostTap(editableNodes[0].bounds);
  let emailInput = context.email;
  context.email = '';
  try { await hostTypeSynthetic(emailInput); } finally { emailInput = ''; }
  const emailObservation = loginCredentialPresence(await hostUiDump());
  hostOsUiEvidence.push({ phase: 'email_input_observed', emailHasValue: emailObservation.emailHasValue });
  if (!emailObservation.emailHasValue) throw new Error('host_email_input_not_observed');
  hostOsSubphase = 'login_ime_next';
  await hostImeAction(66, 'host_login_ime_next_failed');
  nodes = await waitForHostUi((items) => passwordFieldFocused(items), 'password_focus');
  hostOsSubphase = 'login_password_entry';
  let passwordInput = context.password;
  context.password = '';
  try { await hostTypeSynthetic(passwordInput); } finally { passwordInput = ''; }
  bridgeState.context = null;
  const passwordObservation = loginCredentialPresence(await hostUiDump());
  hostOsUiEvidence.push({ phase: 'password_input_observed', passwordHasValue: passwordObservation.passwordHasValue });
  if (!passwordObservation.passwordHasValue) throw new Error('host_password_input_not_observed');
  hostOsSubphase = 'login_ime_done_submit';
  await hostImeAction(66, 'host_login_ime_done_submit_failed');
  hostOsSubphase = 'login_observe_submit_result';
  const loginOutcome = await observeHostLoginOutcome();
  hostOsUiEvidence.push({ phase: 'login_submit_result', state: loginOutcome.state,
    loadingVisible: loginOutcome.loadingObserved || loginSubmitUiSignals(loginOutcome.nodes).loadingVisible,
    signInButtonReadyAfterSubmit: loginSubmitUiSignals(loginOutcome.nodes).signInButtonReadyAfterSubmit });
  if (loginOutcome.state !== 'institution') {
    hostOsSubphase = 'login_submit_' + loginOutcome.state;
    throw new Error('host_login_submit_' + loginOutcome.state);
  }
  nodes = loginOutcome.nodes;
  await hostTapLabel(nodes, 'Synthetic Schedule School');
  nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Student' || item.label === 'Estudiante'), 'student_role');
  await hostTapLabel(nodes, nodes.some((item) => item.label === 'Student') ? 'Student' : 'Estudiante');
  nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Synthetic Mobile Mathematics'), 'student_portal');
  const scheduleNode = findUiNode(nodes, { label: 'Schedule' }) || findUiNode(nodes, { label: 'Horario' });
  if (!scheduleNode?.bounds) throw new Error('host_callback_schedule_navigation_missing');
  await hostTap(scheduleNode.bounds);
  nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Synthetic Mobile Room 9A'), 'online_schedule');
  hostOsUiEvidence.push({ phase: 'online_schedule_loaded', room9AVisible: true });
  await hostPostPhase('online_schedule_loaded');
  await hostBackendProbe(true);
  stage = 'HOST_OS_NETWORK_LOSS';
  await hostPostPhase('network_loss_requested');
  await hostSetAirplane(true);
  hostOsAirplaneRestoration = 'REQUIRED';
  await hostBackendProbe(false);
  nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Synthetic Mobile Room 9A'), 'offline_cached_schedule');
  hostOsUiEvidence.push({ phase: 'offline_cache_visible', room9AVisible: true });
  await hostPostPhase('network_lost');
  stage = 'HOST_OS_NETWORK_RESTORE';
  await hostPostPhase('network_restore_requested');
  await hostSetAirplane(false);
  hostOsAirplaneRestoration = 'PASS';
  await hostBackendProbe(true);
  await hostPostPhase('system_network_validated');
  nodes = await waitForHostUi((items) => items.some((item) => item.label === 'Synthetic Mobile Room 9B'), 'automatic_schedule_refresh', 45_000);
  hostOsUiEvidence.push({ phase: 'schedule_recovered_in_ui', room9BVisible: true });
  await hostPostPhase('schedule_recovered_in_ui');
  hostOsScreenshot = await captureHostAcademicScreenshot();
  const audit = readBackendHttpAudit();
  backendHttpAuditEvents = audit;
  backendHttpAuditValid = true;
  const loginResponses = audit.filter((event) => event.method === 'POST' && event.path === '/api/v1/auth/mobile/login' && event.status === 200);
  const scheduleResponses = audit.filter((event) => event.method === 'GET' && event.path === '/api/v1/student-portal/schedule' && event.status === 200);
  const authMeResponses = audit.filter((event) => event.method === 'GET' && event.path === '/api/v1/auth/me' && event.status === 200);
  const phasesValid = validateHostCallbackPhases(osConnectivityPhases);
  const screenshotValid = Boolean(hostOsScreenshot?.sha256);
  const checks = { phasesValid, syntheticContextPassedToHostRunner: hostOsContextWasDelivered,
    fixtureUpdatedAfterOffline: osConnectivityFixtureUpdated, scheduleResponses: scheduleResponses.length,
    loginResponses: loginResponses.length, authMeResponses: authMeResponses.length,
    screenshotValid, airplaneRestored: hostOsAirplaneRestoration === 'PASS' };
  writePrivate('host-os-connectivity-validation.json', { runId, mode: 'host_orchestrated_os_callback', junit: 'NOT_APPLICABLE', checks, screenshot: hostOsScreenshot, uiPhases: hostOsUiEvidence });
  if (!phasesValid || !osConnectivityFixtureUpdated || loginResponses.length !== 1 || scheduleResponses.length < 2 || authMeResponses.length < 2
    || !screenshotValid || hostOsAirplaneRestoration !== 'PASS') throw new Error('host_os_callback_not_reconciled');
  hostOsCallbackPassed = true;
  terminal = { phase: 'HOST_OS_CALLBACK', result: 'EVIDENCE_COMPLETE_PENDING_CLEANUP', junit: 'NOT_APPLICABLE', checks };
}
async function availablePort() {
  return new Promise((resolve, reject) => {
    const server = createNetServer();
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => {
      const port = server.address().port;
      server.close(() => resolve(port));
    });
  });
}
async function isPortAvailable(port) {
  return new Promise((resolve) => {
    const server = createNetServer();
    server.once('error', () => resolve(false));
    server.listen(port, '127.0.0.1', () => server.close(() => resolve(true)));
  });
}
async function waitFor(check, label) {
  const until = Date.now() + 30_000;
  while (Date.now() < until) {
    if (await check()) return;
    await new Promise((resolve) => setTimeout(resolve, 250));
  }
  throw new Error('Timeout waiting for ' + label + '.');
}
function writePrivate(name, value) {
  const path = join(evidence, name);
  writeFileSync(path, JSON.stringify(value, null, 2) + '\n', { flag: 'wx', mode: 0o600 });
  chmodSync(path, 0o600);
  const stat = lstatSync(path);
  if (stat.isSymbolicLink() || !stat.isFile() || (stat.mode & 0o777) !== 0o600 || realpathSync(path) !== path) {
    throw new Error('Evidence file failed restricted-permission validation.');
  }
}
function writePrivatePng(name, bytes) {
  if (!(bytes instanceof Buffer) || bytes.length < 8 || bytes.length > 1_000_000
    || !bytes.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]))) {
    throw new Error('Run-owned UI image failed PNG validation.');
  }
  const path = join(evidence, name);
  writeFileSync(path, bytes, { flag: 'wx', mode: 0o600 });
  chmodSync(path, 0o600);
  const stat = lstatSync(path);
  if (stat.isSymbolicLink() || !stat.isFile() || (stat.mode & 0o777) !== 0o600 || realpathSync(path) !== path) {
    throw new Error('Run-owned UI image failed restricted-permission validation.');
  }
  return { name, bytes: bytes.length, sha256: createHash('sha256').update(bytes).digest('hex') };
}
function captureBackendChildOutput(stream, chunk) {
  const bytes = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk);
  const byteCountKey = `${stream}Bytes`;
  const chunks = backendChildOutput[stream];
  const currentSize = chunks.reduce((size, item) => size + item.length, 0);
  const room = Math.max(0, backendChildCaptureLimit - currentSize);
  if (room > 0) chunks.push(Buffer.from(bytes.subarray(0, room)));
  backendChildOutput[byteCountKey] += bytes.length;
  if (bytes.length > room) backendChildOutput.outputTruncated = true;
}
function finalizeBackendChildDiagnostic(exitCode, signal) {
  const stdout = Buffer.concat(backendChildOutput.stdout).toString('utf8');
  const stderr = Buffer.concat(backendChildOutput.stderr).toString('utf8');
  backendChildDiagnostic = sanitizeBackendChildDiagnostic({
    runId,
    exitCode,
    signal,
    stdout,
    stderr,
    stdoutBytes: backendChildOutput.stdoutBytes,
    stderrBytes: backendChildOutput.stderrBytes,
    outputTruncated: backendChildOutput.outputTruncated,
    backendRoot: backend,
    harnessRoot: android,
  });
  backendChildOutput.stdout.length = 0;
  backendChildOutput.stderr.length = 0;
}
function readBackendHttpLifecycle(path) {
  const allowedPaths = new Set([
    '/api/v1/auth/me', '/api/v1/auth/mobile/login',
    '/api/v1/auth/mobile/offline-keys', '/api/v1/auth/mobile/offline-grants/challenge',
    '/api/v1/auth/mobile/offline-grants', '/api/v1/auth/mobile/offline-grants/status',
    '/api/v1/student-portal/subjects', '/api/v1/student-portal/schedule',
  ]);
  const allowedExceptions = new Set([
    'BadRequestException', 'UnauthorizedException', 'ForbiddenException', 'NotFoundException',
    'ConflictException', 'TooManyRequestsException', 'HttpException', 'Error', 'Exception',
  ]);
  const allowedStatuses = new Set([400, 401, 403, 404, 409, 429, 500, 503]);
  const allowedCategories = {
    hostCategory: new Set(['loopback', 'emulatorGateway', 'other']),
    httpVersion: new Set(['1.0', '1.1', '2.0', 'other']),
    contentTypeCategory: new Set(['application_json', 'other', 'missing']),
    contentTypeCharsetCategory: new Set(['utf8', 'other', 'missing']),
    transferEncodingCategory: new Set(['chunked', 'other', 'missing']),
    acceptCategory: new Set(['json', 'wildcard', 'other', 'missing']),
  };
  const metadataKeys = [
    'apiVersionPresent', 'authorizationPresent', 'acceptCategory', 'contentLengthPresent',
    'contentTypeCategory', 'contentTypeCharsetCategory', 'cookiePresent', 'correlationId',
    'encodedPathPresent', 'hostCategory', 'httpVersion', 'method', 'path', 'queryPresent',
    'rawPathMatchesExpected', 'runId', 'trailingSlash', 'transferEncodingCategory',
  ];
  const lines = readFileSync(path, 'utf8').split('\n').filter(Boolean);
  if (lines.length > 200) throw new Error('Backend lifecycle event limit exceeded.');
  return lines.map((line) => {
    const event = JSON.parse(line);
    const responseEvent = event.event === 'response_finished';
    const expectedKeys = [...metadataKeys, 'event', 'monotonicNs', ...(responseEvent
      ? ['exceptionClass', 'exceptionStatus', 'matchedRouteIsMobileLogin', 'routeMatched', 'status'] : [])].sort();
    if (event.runId !== runId || !correlationPattern.test(event.correlationId)
      || !['GET', 'POST'].includes(event.method) || !allowedPaths.has(event.path)
      || !['request_received', 'response_finished'].includes(event.event)
      || Object.keys(event).sort().join(',') !== expectedKeys.join(',')
      || metadataKeys.some((key) => ['correlationId', 'method', 'path', 'runId'].includes(key)
        ? false : typeof event[key] !== 'boolean' && !allowedCategories[key]?.has(event[key]))
      || Object.entries(allowedCategories).some(([key, values]) => !values.has(event[key]))
      || (event.matchedRouteIsMobileLogin === true
        && (!responseEvent || event.method !== 'POST' || event.path !== '/api/v1/auth/mobile/login' || !event.routeMatched))
      || (responseEvent && (!(event.exceptionClass === null || allowedExceptions.has(event.exceptionClass))
        || !(event.exceptionStatus === null || allowedStatuses.has(event.exceptionStatus))
        || typeof event.routeMatched !== 'boolean' || typeof event.matchedRouteIsMobileLogin !== 'boolean'
        || (event.exceptionClass === null && event.exceptionStatus !== null)))
      || !/^\d+$/.test(event.monotonicNs)
      || (responseEvent
        ? !Number.isInteger(event.status) || event.status < 100 || event.status > 599
        : Object.hasOwn(event, 'status'))) {
      throw new Error('Backend lifecycle event failed allowlist validation.');
    }
    return {
      runId: event.runId,
      correlationId: event.correlationId.toLowerCase(),
      method: event.method,
      path: event.path,
      rawPathMatchesExpected: event.rawPathMatchesExpected,
      queryPresent: event.queryPresent,
      encodedPathPresent: event.encodedPathPresent,
      trailingSlash: event.trailingSlash,
      hostCategory: event.hostCategory,
      httpVersion: event.httpVersion,
      contentTypeCategory: event.contentTypeCategory,
      contentTypeCharsetCategory: event.contentTypeCharsetCategory,
      contentLengthPresent: event.contentLengthPresent,
      transferEncodingCategory: event.transferEncodingCategory,
      acceptCategory: event.acceptCategory,
      authorizationPresent: event.authorizationPresent,
      cookiePresent: event.cookiePresent,
      apiVersionPresent: event.apiVersionPresent,
      event: event.event,
      ...(responseEvent ? {
        status: event.status,
        routeMatched: event.routeMatched,
        matchedRouteIsMobileLogin: event.matchedRouteIsMobileLogin,
        exceptionClass: event.exceptionClass,
        exceptionStatus: event.exceptionStatus,
      } : {}),
      monotonicNs: event.monotonicNs,
    };
  });
}
function readBackendAuthInvocationEvents(path) {
  const components = new Set(['auth_controller_mobile_login', 'auth_service_authenticate']);
  const outcomes = new Set(['entered', 'returned', 'exception']);
  const exceptionClasses = new Set([
    'BadRequestException', 'UnauthorizedException', 'ForbiddenException', 'NotFoundException',
    'ConflictException', 'TooManyRequestsException', 'HttpException', 'Error', 'Exception',
  ]);
  const statuses = new Set([400, 401, 403, 404, 409, 429, 500, 503]);
  const lines = readFileSync(path, 'utf8').split('\n').filter(Boolean);
  if (lines.length > 100) throw new Error('Backend invocation event limit exceeded.');
  return lines.map((line) => {
    const event = JSON.parse(line);
    if (!event || event.runId !== runId || !correlationPattern.test(event.correlationId)
      || !components.has(event.component) || !outcomes.has(event.outcome)) {
      throw new Error('Backend invocation event failed allowlist validation.');
    }
    const expectedKeys = event.outcome === 'exception'
      ? 'component,correlationId,exceptionClass,outcome,runId,status'
      : 'component,correlationId,outcome,runId';
    if (Object.keys(event).sort().join(',') !== expectedKeys
      || (event.outcome === 'exception'
        && (!exceptionClasses.has(event.exceptionClass) || !(event.status === null || statuses.has(event.status))))) {
      throw new Error('Backend invocation event shape was invalid.');
    }
    return {
      runId,
      correlationId: event.correlationId.toLowerCase(),
      component: event.component,
      outcome: event.outcome,
      ...(event.outcome === 'exception' ? { exceptionClass: event.exceptionClass, status: event.status } : {}),
    };
  });
}

function readBackendAuthPipelineEvents(path) {
  const allowedStages = new Set([
    'request_context_middleware', 'jwt_auth_guard', 'rate_limit_guard', 'validation_pipe',
    'auth_controller_mobile_login', 'auth_service_authenticate', 'db_user_find_unique',
    'db_user_update', 'db_refresh_session_create', 'db_audit_log_create', 'http_exception_filter',
  ]);
  const allowedOutcomes = new Set(['entered', 'completed', 'exception']);
  const allowedClasses = new Set(['BadRequestException', 'UnauthorizedException', 'ForbiddenException',
    'NotFoundException', 'TooManyRequestsException', 'HttpException', 'Error']);
  const allowedStatuses = new Set([400, 401, 403, 404, 429, 500, 503]);
  const lines = readFileSync(path, 'utf8').split('\n').filter(Boolean);
  if (lines.length > 200) throw new Error('Auth pipeline trace event limit exceeded.');
  const events = lines.map((line) => JSON.parse(line));
  if (events.some((event) => event.runId !== runId || !correlationPattern.test(event.correlationId)
    || !allowedStages.has(event.stage) || !allowedOutcomes.has(event.outcome)
    || Object.keys(event).some((key) => !['runId', 'correlationId', 'stage', 'outcome', 'exceptionClass', 'status'].includes(key))
    || (event.outcome !== 'exception' && ('exceptionClass' in event || 'status' in event))
    || (event.outcome === 'exception' && (!allowedClasses.has(event.exceptionClass)
      || (event.status !== null && !allowedStatuses.has(event.status)))))) {
    throw new Error('Auth pipeline trace failed allowlist validation.');
  }
  return events;
}
function recordBackendProcessState(phase) {
  const state = {
    runId,
    phase,
    alive: Boolean(backendProcess && backendProcess.exitCode === null && backendProcess.signalCode === null),
    exitCode: Number.isInteger(backendProcess?.exitCode) ? backendProcess.exitCode : null,
    signal: ['SIGTERM', 'SIGKILL', 'SIGINT', 'SIGABRT'].includes(backendProcess?.signalCode)
      ? backendProcess.signalCode : null,
  };
  backendProcessStates.push(state);
  return state;
}
function recordProbe(probe) {
  httpServiceProbeResults.push(probe);
  writePrivate('probe-' + probe.probeId + '.json', probe);
  return probe.passed;
}
async function emulatorTcpProbe(probeId, port) {
  const startedAt = performance.now();
  let commandExitCode = null;
  try {
    const result = await spawnResult('adb', [
      '-s', serial, 'shell', 'toybox', 'nc', '-z', '-w', '2', deviceBridgeHost, String(port),
    ]);
    commandExitCode = result.code;
  } catch {
    commandExitCode = null;
  }
  return classifyTcpProbe({
    runId, probeId, commandExitCode, latencyMs: performance.now() - startedAt,
  });
}
function adbReversePortStatus(output, port) {
  const token = 'tcp:' + port;
  const matches = output.split(/\r?\n/).map((line) => line.trim().split(/\s+/))
    .filter((parts) => parts[0] === serial && parts.slice(1).includes(token));
  if (matches.length === 0) return 'absent';
  if (matches.length === 1 && matches[0].length === 3
    && matches[0][1] === token && matches[0][2] === token) return 'exact';
  return 'conflict';
}
function classifyOwnedFileAbsence(removeCode, checks) {
  if (removeCode !== 0 || !Array.isArray(checks)) return 'FAIL';
  if (checks.some((check) => check.code === 0)) return 'FAIL';
  if (checks.some((check) => check.code !== 1)) return 'UNVERIFIED';
  return 'PASS';
}
async function readAdbReversePortStatus(port) {
  const listed = await spawnResult('adb', ['-s', serial, 'reverse', '--list']);
  if (listed.code !== 0) throw new Error('Owned ADB reverse mappings could not be verified.');
  return adbReversePortStatus(listed.output, port);
}
async function verifyApiAndBridgeReverse(apiExpected) {
  const [api, bridgePort] = await Promise.all([
    readAdbReversePortStatus(ports.backend),
    readAdbReversePortStatus(ports.bridge),
  ]);
  if (api !== (apiExpected ? 'exact' : 'absent') || bridgePort !== 'exact') {
    throw new Error('Run-owned API/bridge reverse mappings failed exact verification.');
  }
}
async function transitionApiReverse(mapped) {
  await verifyApiAndBridgeReverse(!mapped);
  if (mapped) {
    const added = await spawnResult('adb', ['-s', serial, 'reverse', 'tcp:' + ports.backend, 'tcp:' + ports.backend]);
    if (added.code !== 0) throw new Error('Run-owned API reverse mapping could not be restored.');
  } else {
    const removed = await spawnResult('adb', ['-s', serial, 'reverse', '--remove', 'tcp:' + ports.backend]);
    if (removed.code !== 0) throw new Error('Run-owned API reverse mapping could not be removed.');
  }
  bridgeState.apiReverseMapped = mapped;
  await verifyApiAndBridgeReverse(mapped);
  const probe = await spawnResult('adb', [
    '-s', serial, 'shell', 'toybox', 'nc', '-z', '-w', '2', deviceBridgeHost, String(ports.backend),
  ]);
  const probeOutput = `${probe.stdout ?? ''}\n${probe.stderr ?? ''}`;
  if (/not found|unknown option|usage:/i.test(probeOutput)
    || (mapped ? probe.code !== 0 : probe.code !== 1)) {
    throw new Error('Device API TCP reachability did not match the requested reverse mapping state.');
  }
  return { apiReverseMapped: mapped, apiTcpReachable: mapped, bridgeReverseMapped: true };
}
function academicHttpRequestCount() {
  return readBackendHttpAudit().filter((event) => event.method === 'GET'
    && ['/api/v1/student-portal/subjects', '/api/v1/student-portal/schedule'].includes(event.path)).length;
}
function readBackendHttpAudit() {
  const path = join(evidence, backendHttpAuditFileName);
  const contents = readFileSync(path, 'utf8');
  const allowedPaths = new Set([
    '/api/v1/auth/mobile/login', '/auth/mobile/login', '/api/v1/auth/me',
    '/api/v1/auth/mobile/offline-keys', '/api/v1/auth/mobile/offline-grants/challenge',
    '/api/v1/auth/mobile/offline-grants', '/api/v1/auth/mobile/offline-grants/status',
    '/api/v1/student-portal/subjects', '/api/v1/student-portal/schedule',
  ]);
  const events = contents.split('\n').filter(Boolean).map((line) => JSON.parse(line));
  if (events.length > 100 || events.some((event) => !event || event.runId !== runId
    || event.backendCodeHash !== candidateSnapshot?.backendCodeFingerprintSha256
    || !correlationPattern.test(event.correlationId) || !['GET', 'POST'].includes(event.method)
    || !allowedPaths.has(event.path) || !Number.isInteger(event.status) || event.status < 100 || event.status > 599
    || Object.keys(event).sort().join(',') !== 'backendCodeHash,correlationId,method,path,runId,status')) {
    throw new Error('Run-owned Backend HTTP audit validation failed.');
  }
  return events;
}
function sanitizedFailureClass(output, succeeded) {
  if (succeeded) return null;
  if (/\bAssertionError\b/.test(output)) return 'AssertionError';
  if (/\b[A-Za-z_$][\w$]*Exception\b/.test(output)) return 'Exception';
  return 'instrumentation_status';
}
async function bridgeRequest(request, response) {
  response.setHeader('Cache-Control', 'no-store');
  response.setHeader('Connection', 'close');
  if (productionOsConnectivityOnly && request.url !== '/health') {
    const suppliedToken = request.headers['x-lumino-test-token'];
    const expectedToken = Buffer.from(bridgeToken, 'hex');
    const receivedToken = typeof suppliedToken === 'string' && /^[0-9a-f]{64}$/.test(suppliedToken)
      ? Buffer.from(suppliedToken, 'hex') : Buffer.alloc(expectedToken.length);
    if (receivedToken.length !== expectedToken.length || !timingSafeEqual(receivedToken, expectedToken)) {
      response.writeHead(403).end();
      return;
    }
  }
  if (request.method === 'GET' && request.url === '/context' && bridgeState.context) {
    const context = bridgeState.context;
    bridgeState.context = null;
    if (hostLoginComparison || productionOsConnectivityOnly) bridgeState.fixtureContextDeliveredToAndroid = true;
    const body = JSON.stringify(context);
    response.writeHead(200, {
      'content-type': 'application/json',
      'content-length': Buffer.byteLength(body),
    });
    response.end(body);
    return;
  }
  if (request.method === 'GET' && request.url === '/health') {
    response.writeHead(204).end();
    return;
  }
  if (request.method === 'POST' && request.url === '/os-connectivity-phase' && physicalOsValidation) {
    try {
      let raw = '';
      for await (const chunk of request) {
        raw += chunk;
        if (raw.length > 256) throw new Error();
      }
      const phase = JSON.parse(raw)?.phase;
      const allowed = new Set([
        'online_subjects_loaded', 'online_schedule_loaded', 'network_loss_requested', 'network_lost',
        'offline_schedule_visible', 'offline_subjects_visible', 'offline_subjects_visible_before_reconnect',
        'offline_process_stop_requested', 'offline_process_stopped', 'offline_main_activity_relaunched',
        'offline_subjects_visible_after_relaunch', 'offline_schedule_visible_after_relaunch',
        'network_restore_requested',
        'system_network_validated', 'subjects_recovered_in_ui', 'online_schedule_updated_loaded',
        'offline_subjects_visible_after_second_loss', 'offline_schedule_visible_after_second_loss',
        'schedule_recovered_in_ui',
      ]);
      if (typeof phase !== 'string' || !allowed.has(phase)) throw new Error();
      let fixtureRoomUpdated = false;
      let fixtureSubjectUpdated = false;
      let apiTransition = null;
      let academicRequestCount = null;
      let noAcademicHttpWhileOffline = null;
      let academicHttpAfterReconnectObserved = null;
      if (phase === 'network_loss_requested') {
        if (isolatedPackageMode) apiTransition = await transitionApiReverse(false);
      } else if (phase === 'network_restore_requested') {
        academicRequestCount = academicHttpRequestCount();
        noAcademicHttpWhileOffline = offlineAcademicRequestBaseline !== null
          && academicRequestCount === offlineAcademicRequestBaseline;
        if (!noAcademicHttpWhileOffline) throw new Error();
        if (isolatedPackageMode) apiTransition = await transitionApiReverse(true);
      } else if (phase === 'network_lost') {
        offlineAcademicRequestBaseline = academicHttpRequestCount();
        academicRequestCount = offlineAcademicRequestBaseline;
      } else if (phase === 'subjects_recovered_in_ui' || phase === 'schedule_recovered_in_ui') {
        academicRequestCount = academicHttpRequestCount();
        academicHttpAfterReconnectObserved = offlineAcademicRequestBaseline !== null
          && academicRequestCount > offlineAcademicRequestBaseline;
        if (!academicHttpAfterReconnectObserved) throw new Error();
        academicHttpAfterReconnect = true;
      }
      if (phase === 'network_lost') {
        const studentId = bridgeState.fixtureStudentId;
        if (typeof studentId !== 'string') throw new Error();
        const previousRoom = osConnectivityFixtureUpdateCount === 0
          ? 'Synthetic Mobile Room 9A' : 'Synthetic Mobile Room 9B';
        const nextRoom = osConnectivityFixtureUpdateCount === 0
          ? 'Synthetic Mobile Room 9B' : 'Synthetic Mobile Room 9C';
        if (osConnectivityFixtureUpdateCount > 1) throw new Error();
        const candidates = await prisma.scheduleEntry.findMany({
          where: { classroom: { enrollments: { some: { studentId, status: 'ACTIVE' } } } },
          select: { id: true },
        });
        if (candidates.length !== 1) throw new Error();
        const changed = await prisma.scheduleEntry.updateMany({
          where: { id: candidates[0].id, room: previousRoom },
          data: { room: nextRoom },
        });
        if (changed.count !== 1) throw new Error();
        fixtureRoomUpdated = true;
        if (osConnectivityFixtureUpdateCount === 0) {
          const subjectAssignments = await prisma.teachingAssignment.findMany({
            where: {
              classroom: { enrollments: { some: { studentId, status: 'ACTIVE' } } },
              subject: { name: 'Synthetic Mobile Mathematics' },
            },
            select: { subjectId: true },
          });
          if (subjectAssignments.length !== 1) throw new Error();
          const subjectChanged = await prisma.subject.updateMany({
            where: { id: subjectAssignments[0].subjectId, name: 'Synthetic Mobile Mathematics' },
            data: { name: 'Synthetic Mobile Mathematics Updated' },
          });
          if (subjectChanged.count !== 1) throw new Error();
          fixtureSubjectUpdated = true;
        }
        osConnectivityFixtureUpdateCount += 1;
        osConnectivityFixtureUpdated = true;
      }
      osConnectivityPhases.push({
        runId,
        phase,
        monotonicNs: process.hrtime.bigint().toString(),
        fixtureRoomUpdated,
        fixtureSubjectUpdated,
        ...(apiTransition ? { ...apiTransition } : {}),
        ...(academicRequestCount === null ? {} : { academicRequestCount }),
        ...(noAcademicHttpWhileOffline === null ? {} : { noAcademicHttpWhileOffline }),
        ...(academicHttpAfterReconnectObserved === null ? {} : { academicHttpAfterReconnectObserved }),
      });
      writePrivate('os-connectivity-phases.json', { runId, events: osConnectivityPhases });
      response.writeHead(204).end();
    } catch {
      response.writeHead(400).end();
    }
    return;
  }
  const visualNames = new Map([
    ['/visual/subjects-offline', 'subjects-offline.png'],
    ['/visual/schedule-offline', 'schedule-offline.png'],
    ['/visual/schedule-503', 'schedule-503.png'],
    ['/visual/schedule-recovered', 'schedule-recovered.png'],
  ]);
  if (request.method === 'POST' && visualNames.has(request.url)) {
    try {
      const chunks = [];
      let size = 0;
      for await (const chunk of request) {
        size += chunk.length;
        if (size > 1_000_000) throw new Error('image_limit');
        chunks.push(chunk);
      }
      const record = writePrivatePng(visualNames.get(request.url), Buffer.concat(chunks, size));
      bridgeState.uiScreenshots ??= [];
      bridgeState.uiScreenshots.push(record);
      response.writeHead(204).end();
    } catch {
      response.writeHead(400).end();
    }
    return;
  }
  if (request.method === 'GET' && request.url === '/backend-auth-probe') {
    const correlationId = request.headers['x-correlation-id'];
    if (typeof correlationId !== 'string' || !correlationPattern.test(correlationId)) {
      response.writeHead(400).end();
      return;
    }
    recordBackendProcessState('before_bridge_backend_auth_forward');
    const probe = await executeHttpProbe({
      runId,
      probeId: 'bridge_backend_auth',
      url: 'http://127.0.0.1:' + ports.backend + '/api/v1/auth/me',
      expectedStatus: 401,
      headers: { 'X-Correlation-ID': correlationId },
    });
    const sanitizedProbe = { ...probe, correlationId: correlationId.toLowerCase() };
    bridgeState.backendAuthProbeForward = sanitizedProbe;
    bridgeState.backendAuthProbeForwards ??= [];
    bridgeState.backendAuthProbeForwards.push(sanitizedProbe);
    writePrivate(bridgeAuthProbeArtifactName(sanitizedProbe.correlationId), sanitizedProbe);
    recordBackendProcessState('after_bridge_backend_auth_forward');
    response.writeHead(probe.actualStatus ?? 504).end();
    return;
  }
  if (request.method === 'POST' && request.url === '/active-session') {
    try {
      let raw = '';
      for await (const chunk of request) { raw += chunk; if (raw.length > 2048) throw new Error(); }
      const userId = JSON.parse(raw).userId;
      if (typeof userId !== 'string' || !/^[0-9a-f-]{36}$/i.test(userId)) throw new Error();
      const session = await prisma.refreshSession.findFirst({
        where: { userId, revokedAt: null }, orderBy: { createdAt: 'desc' }, select: { id: true, scope: true },
      });
      if (!session || session.scope !== 'MOBILE') throw new Error();
      response.writeHead(200, { 'content-type': 'application/json' });
      response.end(JSON.stringify({ sessionId: session.id }));
    } catch { response.writeHead(401).end('{}'); }
    return;
  }
  if (request.method === 'POST' && request.url === '/results') {
    let raw = '';
    let bodyTooLarge = false;
    try {
      for await (const chunk of request) {
        if (!bodyTooLarge && raw.length + chunk.length <= 8192) raw += chunk;
        else bodyTooLarge = true;
      }
      const validation = handleAndroidTestReceipt(bodyTooLarge ? 'x'.repeat(8193) : raw, runId);
      if (validation.status !== 200) {
        response.writeHead(validation.status, { 'content-type': 'application/json' })
          .end(JSON.stringify({ rejectionCode: validation.rejectionCode }));
        return;
      }
      const { events, phases, failure, probeFailure, probes, transportEvents } = validation.receipt;
      bridgeState.events = events;
      bridgeState.phases = phases;
      bridgeState.failure = failure;
      bridgeState.probeFailure = probeFailure;
      bridgeState.probes = probes;
      bridgeState.transportEvents = transportEvents;
      bridgeState.receiptReceived = true;
      writePrivate('http-events.json', {
        schemaVersion: 5, runId, source: 'android-test-client', events, phases,
        failure, probeFailure, probes, transportEvents,
      });
      response.writeHead(200, { 'content-type': 'application/json' });
      response.end('{}');
    } catch {
      response.writeHead(400, { 'content-type': 'application/json' }).end(JSON.stringify({ rejectionCode: 'other' }));
    }
    return;
  }
  response.writeHead(404).end();
}
async function startPostgres() {
  stage = 'POSTGRES_START';
  const dbName = 'lumino_' + runId.slice(0, 12);
  const start = await spawnResult('docker', [
    'run', '-d', '--rm', '--name', container,
    '--label', 'com.wokant.owner=lumino-study', '--label', 'com.wokant.run-id=' + runId,
    '--label', 'com.wokant.purpose=ls-sp02-05-android-live-test',
    '-e', 'POSTGRES_HOST_AUTH_METHOD=trust', '-e', 'POSTGRES_DB=' + dbName,
    '-p', '127.0.0.1::5432', 'postgres:16-alpine',
  ]);
  if (start.code !== 0) throw new Error('Run-owned synthetic PostgreSQL failed to start.');
  ownedContainer = true;
  await waitFor(async () => (await spawnResult('docker', ['exec', container, 'pg_isready', '-U', 'postgres', '-d', dbName])).code === 0, 'isolated PostgreSQL');
  const mapped = await spawnResult('docker', ['port', container, '5432/tcp']);
  const match = mapped.output.match(/^127\.0\.0\.1:(\d+)\s*$/m);
  if (mapped.code !== 0 || !match) throw new Error('PostgreSQL is not loopback mapped.');
  return { dbName, dbPort: Number(match[1]) };
}
function classifyOwnedContainer(inspection, name, ownerId) {
  if (inspection.code === 0) {
    return inspection.stdout.trim() === ownerId ? 'owned' : 'unverified';
  }
  const absentErrors = ['No such object: ', 'No such container: ']
    .map((prefix) => 'Error response from daemon: ' + prefix + name);
  return absentErrors.includes(inspection.stderr.trim()) ? 'absent' : 'unverified';
}

async function cleanup() {
  let backendProcessClean = true;
  if (bridge) await new Promise((resolve) => bridge.close(resolve));
  if (backendProcess) {
    if (!backendProcessClosed && backendProcess.exitCode === null && backendProcess.signalCode === null) {
      const closeObserved = new Promise((resolve) => {
        const timer = setTimeout(() => resolve(false), 4000);
        backendProcess.once('close', () => {
          backendProcessClosed = true;
          clearTimeout(timer);
          resolve(true);
        });
      });
      backendProcess.kill('SIGTERM');
      await closeObserved;
    }
    backendProcessClean = backendProcessClosed || backendProcess.exitCode !== null || backendProcess.signalCode !== null;
  }
  if (prisma) await prisma.$disconnect().catch(() => {});
  let deviceReverseClean = true;
  for (const port of [...ownedReversePorts].reverse()) {
    try {
      const status = await readAdbReversePortStatus(port);
      if (status === 'conflict') {
        deviceReverseClean = false;
        continue;
      }
      if (status === 'exact') {
        const removed = await spawnResult('adb', ['-s', serial, 'reverse', '--remove', 'tcp:' + port]);
        if (removed.code !== 0 || await readAdbReversePortStatus(port) !== 'absent') deviceReverseClean = false;
      }
    } catch {
      deviceReverseClean = false;
    }
  }
  let dockerClean = true;
  if (ownedContainer) {
    const inspectContainer = async () => classifyOwnedContainer(
      await spawnResult('docker', ['inspect', '--type', 'container', '--format', '{{ index .Config.Labels "com.wokant.run-id" }}', container]),
      container,
      runId,
    );
    let state = await inspectContainer();
    if (state === 'owned') {
      await spawnResult('docker', ['stop', container]);
      // Docker removes a --rm container asynchronously after the stop response.
      for (let attempt = 0; attempt < 12; attempt += 1) {
        state = await inspectContainer();
        if (state !== 'owned') break;
        await new Promise((resolve) => setTimeout(resolve, 250));
      }
    }
    dockerClean = state === 'absent';
  }
  let backendSocketClean = 'NOT_REQUIRED';
  if (Number.isInteger(ports.backend)) {
    try {
      const socket = await spawnResult('lsof', ['-nP', '-iTCP:' + ports.backend, '-sTCP:LISTEN', '-t']);
      if (socket.code === 1 && socket.stdoutBytes === 0 && socket.stderrBytes === 0) backendSocketClean = true;
      else if (socket.code === 0 && socket.stdout.trim()) backendSocketClean = false;
      else backendSocketClean = 'UNVERIFIED';
    } catch {
      backendSocketClean = 'UNVERIFIED';
    }
  }
  let appDatabaseClean = 'NOT_REQUIRED';
  let appFilesClean = 'NOT_REQUIRED';
  if (instrumentationAttempted || hostOsCallbackAttempted) {
    const databaseFiles = [
      'databases/ls-sp02-05-' + runId + '.db',
      'databases/ls-sp02-05-' + runId + '.db-wal',
      'databases/ls-sp02-05-' + runId + '.db-shm',
      'databases/ls-sp02-05-cold-start-' + runId + '.db',
      'databases/ls-sp02-05-cold-start-' + runId + '.db-wal',
      'databases/ls-sp02-05-cold-start-' + runId + '.db-shm',
      ...(productionAppStateWasClean ? [
        'databases/lumino_offline_v1.db',
        'databases/lumino_offline_v1.db-wal',
        'databases/lumino_offline_v1.db-shm',
      ] : []),
    ];
    const databaseJournalFiles = [
      'databases/ls-sp02-05-' + runId + '.db-journal',
      'databases/ls-sp02-05-cold-start-' + runId + '.db-journal',
      ...(productionAppStateWasClean ? ['databases/lumino_offline_v1.db-journal'] : []),
    ];
    try {
      if (physicalOsValidation) {
        await spawnResult('adb', ['-s', serial, 'shell', 'am', 'force-stop', applicationId]);
      }
      const remove = await spawnResult('adb', [
        '-s', serial, 'shell', 'run-as', applicationId, 'rm', '-f', ...databaseFiles,
      ]);
      const checks = await Promise.all(databaseFiles.map((file) => spawnResult('adb', [
        '-s', serial, 'shell', 'run-as', applicationId, 'test', '-e', file,
      ])));
      const journalChecks = await Promise.all(databaseJournalFiles.map((file) => spawnResult('adb', [
        '-s', serial, 'shell', 'run-as', applicationId, 'test', '-e', file,
      ])));
      appDatabaseClean = journalChecks.some((check) => check.code === 0) ? 'FAIL'
        : journalChecks.some((check) => check.code !== 1) ? 'UNVERIFIED'
          : remove.code === 0 && checks.every((check) => check.code === 1) ? 'PASS' : 'FAIL';
    } catch {
      appDatabaseClean = 'UNVERIFIED';
    }
    const appFiles = [
      'files/ls-sp02-05-os-reconnect-' + runId + '.png',
      'files/ls-sp02-05-cold-start-' + runId + '-public-jwk.json',
      'files/ls-sp02-05-cold-start-' + runId + '-ui.png',
      ...(productionAppStateWasClean ? [
        'shared_prefs/lumino_secure_session.xml',
        'shared_prefs/lumino_mobile_context.xml',
        'shared_prefs/lumino_pending_revocations.xml',
      ] : []),
    ];
    try {
      const remove = await spawnResult('adb', [
        '-s', serial, 'shell', 'run-as', applicationId, 'rm', '-f', ...appFiles,
      ]);
      const checks = await Promise.all(appFiles.map((file) => spawnResult('adb', [
        '-s', serial, 'shell', 'run-as', applicationId, 'test', '-e', file,
      ])));
      appFilesClean = classifyOwnedFileAbsence(remove.code, checks);
    } catch {
      appFilesClean = 'UNVERIFIED';
    }
  }
  cleanupState = { backendProcessClean, backendSocketClean, dockerClean, appDatabaseClean, appFilesClean, deviceReverseClean };
  return cleanupState;
}
async function main() {
  if (isolatedPackageMode && !physicalOsValidation) {
    failureCategory = 'isolated_package_requires_os_connectivity_mode';
    throw new Error('The isolated application package is limited to the OS callback test mode.');
  }
  if (isolatedPackageMode && !productionOsConnectivityOnly) {
    failureCategory = 'isolated_package_requires_approved_physical_s21_callback';
    throw new Error('The isolated package mode is limited to the approved OS callback path.');
  }
  if (!scopedUserIdModeAllowed(scopedUserId, isolatedPackageMode, packagesPrepared)) {
    failureCategory = 'android_user_scope_or_package_preparation_invalid';
    throw new Error('Android user scope requires prepared packages and user 0 only with an isolated, allowlisted package mode.');
  }
  if (scopedUserId > 0 && serial !== 'emulator-5554') {
    failureCategory = 'secondary_user_mode_requires_approved_emulator';
    throw new Error('Secondary-user mode is limited to the approved emulator.');
  }
  if (physicalOsValidation && serial !== 'emulator-5554'
    && (!isolatedPackageMode || !productionOsConnectivityOnly)) {
    failureCategory = 'os_connectivity_mode_requires_emulator_or_isolated_s21';
    throw new Error('Physical OS callback validation requires the authorized isolated S21 package mode.');
  }
  if (isolatedPackageMode) {
    const model = await spawnResult('adb', ['-s', serial, 'shell', 'getprop', 'ro.product.model']);
    const foreground = await spawnResult('adb', ['-s', serial, 'shell', 'am', 'get-current-user']);
    const avd = serial === 'emulator-5554'
      ? await spawnResult('adb', ['-s', serial, 'shell', 'getprop', 'ro.boot.qemu.avd_name'])
      : null;
    const approvedPixelEmulator = serial === 'emulator-5554'
      && model.code === 0 && model.output.trim() === 'sdk_gphone64_arm64'
      && avd?.code === 0 && avd.output.trim() === 'Pixel_8_API_36';
    const approvedPhysicalS21 = serial !== 'emulator-5554'
      && model.code === 0 && model.output.trim() === 'SM-G991U';
    if ((!approvedPixelEmulator && !approvedPhysicalS21)
      || foreground.code !== 0 || foreground.output.trim() !== '0') {
      failureCategory = 'isolated_device_identity_or_user_scope_mismatch';
      throw new Error('Isolated callback execution requires the approved Pixel_8_API_36 or Galaxy S21 in Android user 0.');
    }
    preflight.checks.approvedPixelEmulatorIdentity = approvedPixelEmulator;
    preflight.checks.approvedPhysicalS21Identity = approvedPhysicalS21;
    preflight.checks.approvedAndroidUser0 = true;
  }
  for (const root of [android, backend, iosHelpers, evidenceRoot]) {
    if (realpathSync(root) !== root) throw new Error('Authorized root failed realpath validation.');
  }
  preflight.checks.authorizedRoots = true;
  mkdirSync(evidence, { mode: 0o700 }); chmodSync(evidence, 0o700);
  if ((lstatSync(evidence).mode & 0o777) !== 0o700 || realpathSync(evidence) !== evidence) throw new Error('Evidence directory mode validation failed.');
  evidenceDirectoryReady = true;
  const pinnedNodeVersion = readFileSync(join(backend, '..', '.nvmrc'), 'utf8').trim();
  if (process.versions.node !== pinnedNodeVersion) throw new Error('Runner Node runtime does not match Backend .nvmrc.');
  preflight.checks.backendNodeVersionPinned = true;
  const backendHttpAuditPath = join(evidence, backendHttpAuditFileName);
  writeFileSync(backendHttpAuditPath, '', { encoding: 'utf8', flag: 'wx', mode: 0o600 });
  chmodSync(backendHttpAuditPath, 0o600);
  if ((lstatSync(backendHttpAuditPath).mode & 0o777) !== 0o600 || realpathSync(backendHttpAuditPath) !== backendHttpAuditPath) {
    throw new Error('Backend HTTP audit file failed restricted-permission validation.');
  }
  const backendHttpLifecyclePath = join(evidence, 'backend-http-lifecycle.jsonl');
  writeFileSync(backendHttpLifecyclePath, '', { encoding: 'utf8', flag: 'wx', mode: 0o600 });
  chmodSync(backendHttpLifecyclePath, 0o600);
  if ((lstatSync(backendHttpLifecyclePath).mode & 0o777) !== 0o600
    || realpathSync(backendHttpLifecyclePath) !== backendHttpLifecyclePath) {
    throw new Error('Backend HTTP lifecycle file failed restricted-permission validation.');
  }
  const backendAuthInvocationPath = join(evidence, 'backend-auth-invocations.jsonl');
  writeFileSync(backendAuthInvocationPath, '', { encoding: 'utf8', flag: 'wx', mode: 0o600 });
  chmodSync(backendAuthInvocationPath, 0o600);
  if ((lstatSync(backendAuthInvocationPath).mode & 0o777) !== 0o600
    || realpathSync(backendAuthInvocationPath) !== backendAuthInvocationPath) {
    throw new Error('Backend Auth invocation evidence file failed restricted-permission validation.');
  }
  backendAuthPipelineEvidencePath = join(evidence, 'backend-auth-pipeline-trace.jsonl');
  writeFileSync(backendAuthPipelineEvidencePath, '', { encoding: 'utf8', flag: 'wx', mode: 0o600 });
  chmodSync(backendAuthPipelineEvidencePath, 0o600);
  if ((lstatSync(backendAuthPipelineEvidencePath).mode & 0o777) !== 0o600
    || realpathSync(backendAuthPipelineEvidencePath) !== backendAuthPipelineEvidencePath) {
    throw new Error('Backend Auth pipeline trace file failed restricted-permission validation.');
  }
  const backendRouteRegistrationPath = join(evidence, backendRouteRegistrationFileName);
  candidateSnapshot = captureCandidateSnapshot();
  if (physicalOsValidation) {
    const expectedUrl = `http://${deviceBridgeHost}:${productionOsApiPort}/api/v1/`;
    if (!Number.isInteger(productionOsApiPort) || productionOsApiPort === 3215
      || !readFileSync(buildConfigPath, 'utf8').includes(`API_BASE_URL = "${expectedUrl}"`)
  || (isolatedPackageMode && !readFileSync(buildConfigPath, 'utf8').includes(`APPLICATION_ID = "${applicationId}"`))) {
      throw new Error('candidate_app_api_url_does_not_match_run_owned_backend');
    }
    preflight.expectedDevApiBaseUrl = expectedUrl;
    preflight.checks.generatedBuildConfigUsesRunOwnedBackend = true;
  }
  const checkIsolatedCandidate = hostLoginDiagnosticOnly || isolatedPackageMode;
  if (checkIsolatedCandidate && Object.entries(isolatedCandidatePins)
    .some(([key, hash]) => candidateSnapshot[key] !== hash)) {
    throw new Error('Isolated candidate or test artifacts changed after the approved preflight.');
  }
  if (!checkIsolatedCandidate && !physicalOsValidation && (candidateSnapshot.candidateHead !== expectedCandidateHead
    || candidateSnapshot.testSourceSha256 !== expectedTestSourceHash
    || candidateSnapshot.fixtureHelperSha256 !== fixtureHash
    || candidateSnapshot.backendEntrypointSha256 !== bootHash
    || candidateSnapshot.appApkSha256 !== expectedAppApkHash
    || candidateSnapshot.testApkSha256 !== expectedTestApkHash)) {
    throw new Error('Candidate or test artifacts changed after the approved preflight.');
  }
  preflight.checks.candidateCapturedAtPreflight = true;
  preflight.candidate = candidateSnapshot;
  preflight.checks.candidateAndArtifactsVerified = true;
  if (sha(fixturePath) !== fixtureHash || sha(bootPath) !== bootHash) throw new Error('Reused helper SHA mismatch.');
  if (checkIsolatedCandidate
    && (sha(appApk) !== isolatedCandidatePins.appApkSha256 || sha(testApk) !== isolatedCandidatePins.testApkSha256)) {
    throw new Error('Isolated APK changed after focused preflight.');
  }
  if (!checkIsolatedCandidate && !physicalOsValidation
    && (sha(appApk) !== expectedAppApkHash || sha(testApk) !== expectedTestApkHash)) {
    throw new Error('APK changed after focused preflight.');
  }
  copyFileSync(fixturePath, join(evidence, 'ls-sp01-07-schedule-fixture.mjs'));
  copyFileSync(bootPath, join(evidence, 'ls-sp02-05-android-backend-entrypoint.ts'));
  copyFileSync(httpLifecycleHookPath, join(evidence, 'ls-sp02-05-http-lifecycle-hook.cjs'));
  copyFileSync(httpLifecycleHookTestPath, join(evidence, 'ls-sp02-05-http-lifecycle-hook.test.cjs'));
  copyFileSync(routeInspectorPath, join(evidence, 'ls-sp02-05-route-inspector.cjs'));
  copyFileSync(routeInspectorTestPath, join(evidence, 'ls-sp02-05-route-inspector.test.cjs'));
  copyFileSync(backendStartResultPath, join(evidence, 'ls-sp02-05-backend-start-result.mjs'));
  copyFileSync(backendStartResultTestPath, join(evidence, 'ls-sp02-05-backend-start-result.test.mjs'));
  copyFileSync(authInvocationAuditPath, join(evidence, 'ls-sp02-05-auth-invocation-audit.cjs'));
  copyFileSync(authInvocationAuditTestPath, join(evidence, 'ls-sp02-05-auth-invocation-audit.test.cjs'));
  copyFileSync(authPipelineTracePath, join(evidence, 'ls-sp02-05-auth-pipeline-trace.cjs'));
  copyFileSync(runModePath, join(evidence, 'ls-sp02-05-android-run-mode.mjs'));
  copyFileSync(runModeTestPath, join(evidence, 'ls-sp02-05-android-run-mode.test.mjs'));
  copyFileSync(transportSanitizerPath, join(evidence, 'SanitizedTransportFailure.kt'));
  copyFileSync(transportSanitizerTestPath, join(evidence, 'SanitizedTransportFailureTest.kt'));
  copyFileSync(testSourcePath, join(evidence, 'SubjectsScheduleBackendOfflineIntegrationTest.kt'));
  copyFileSync(coldStartTestSourcePath, join(evidence, 'OfflineColdStartHiltTest.kt'));
  copyFileSync(osConnectivityTestSourcePath, join(evidence, 'ConnectivityOsCallbackInstrumentedTest.kt'));
  copyFileSync(runnerPath, join(evidence, 'ls-sp02-05-android-live-runner.mjs'));
  copyFileSync(httpProbePath, join(evidence, 'ls-sp02-05-android-http-probe.mjs'));
  copyFileSync(httpProbeTestPath, join(evidence, 'ls-sp02-05-android-http-probe.test.mjs'));
  copyFileSync(instrumentationParserPath, join(evidence, 'ls-sp02-05-android-instrumentation-result.mjs'));
  copyFileSync(instrumentationParserTestPath, join(evidence, 'ls-sp02-05-android-instrumentation-result.test.mjs'));
  copyFileSync(backendChildDiagnosticPath, join(evidence, 'ls-sp02-05-backend-child-diagnostic.mjs'));
  copyFileSync(backendChildDiagnosticTestPath, join(evidence, 'ls-sp02-05-backend-child-diagnostic.test.mjs'));
  copyFileSync(testPhaseContractPath, join(evidence, 'ls-sp02-05-android-test-phase-contract.mjs'));
  copyFileSync(testPhaseContractTestPath, join(evidence, 'ls-sp02-05-android-test-phase-contract.test.mjs'));
  copyFileSync(testReceiptParserPath, join(evidence, 'ls-sp02-05-android-test-receipt.mjs'));
  copyFileSync(testReceiptParserTestPath, join(evidence, 'ls-sp02-05-android-test-receipt.test.mjs'));
  copyFileSync(receiptValidatorPath, join(evidence, 'ls-sp02-05-android-receipt-validator.mjs'));
  copyFileSync(receiptValidatorTestPath, join(evidence, 'ls-sp02-05-android-receipt-validator.test.mjs'));
  copyFileSync(hostScheduleDiagnosticPath, join(evidence, 'ls-sp02-05-host-schedule-diagnostic.mjs'));
  copyFileSync(hostScheduleDiagnosticTestPath, join(evidence, 'ls-sp02-05-host-schedule-diagnostic.test.mjs'));
  copyFileSync(hostUiHelperPath, join(evidence, 'ls-sp02-05-android-host-ui.mjs'));
  copyFileSync(hostUiHelperTestPath, join(evidence, 'ls-sp02-05-android-host-ui.test.mjs'));
  chmodSync(join(evidence, 'ls-sp01-07-schedule-fixture.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-backend-entrypoint.ts'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-http-lifecycle-hook.cjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-http-lifecycle-hook.test.cjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-route-inspector.cjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-route-inspector.test.cjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-backend-start-result.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-backend-start-result.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-auth-invocation-audit.cjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-auth-invocation-audit.test.cjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-auth-pipeline-trace.cjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-run-mode.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-run-mode.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-receipt-validator.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-receipt-validator.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-test-receipt.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-test-receipt.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-instrumentation-result.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-instrumentation-result.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-backend-child-diagnostic.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-backend-child-diagnostic.test.mjs'), 0o600);
  chmodSync(join(evidence, 'SanitizedTransportFailure.kt'), 0o600);
  chmodSync(join(evidence, 'SanitizedTransportFailureTest.kt'), 0o600);
  chmodSync(join(evidence, 'SubjectsScheduleBackendOfflineIntegrationTest.kt'), 0o600);
  chmodSync(join(evidence, 'OfflineColdStartHiltTest.kt'), 0o600);
  chmodSync(join(evidence, 'ConnectivityOsCallbackInstrumentedTest.kt'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-live-runner.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-http-probe.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-http-probe.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-instrumentation-result.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-instrumentation-result.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-host-schedule-diagnostic.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-host-schedule-diagnostic.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-host-ui.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-host-ui.test.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-test-phase-contract.mjs'), 0o600);
  chmodSync(join(evidence, 'ls-sp02-05-android-test-phase-contract.test.mjs'), 0o600);
  preflight.checks.restrictedEvidenceReady = true;
  preflight.checks.backendHttpAuditReady = true;
  if (!runMode.useAndroidDevice) {
    preflight.checks.androidDeviceNotUsed = true;
  } else {
    const devices = await spawnResult('adb', ['devices']);
    if (devices.code !== 0 || !new RegExp('^\\s*' + serial + '\\s+device$', 'm').test(devices.output)) throw new Error('Selected Android device unavailable.');
    preflight.checks.androidDeviceReady = true;
  }
  if ((await spawnResult('docker', ['image', 'inspect', 'postgres:16-alpine'])).code !== 0) throw new Error('Pinned PostgreSQL image unavailable.');
  preflight.checks.pinnedPostgresImageAvailable = true;

  const pg = await startPostgres();
  preflight.checks.runOwnedPostgresReady = true;
  const databaseUrl = 'postgresql://postgres@127.0.0.1:' + pg.dbPort + '/' + pg.dbName + '?schema=public';
  if (physicalOsValidation) {
    if (!Number.isInteger(productionOsApiPort) || productionOsApiPort < 1024
      || productionOsApiPort > 65535 || productionOsApiPort === 3215) {
      failureCategory = 'run_owned_dev_api_port_invalid';
      throw new Error('OS callback mode requires an explicitly selected non-historical run-owned dev API port.');
    }
    if (!(await isPortAvailable(productionOsApiPort))) {
      failureCategory = 'run_owned_dev_api_port_occupied';
      throw new Error('The selected run-owned OS callback API port is occupied.');
    }
    ports.backend = productionOsApiPort;
    preflight.checks.runOwnedDevApiPortVerifiedFree = true;
    preflight.expectedDevApiBaseUrl = `http://${deviceBridgeHost}:${productionOsApiPort}/api/v1/`;
  } else {
    ports.backend = await availablePort();
  }
  ports.bridge = hostLoginDiagnosticOnly ? null : await availablePort();
  if (isolatedPackageMode) {
    const existing = await spawnResult('adb', ['-s', serial, 'reverse', '--list']);
    if (existing.code !== 0) throw new Error('Existing ADB reverse mappings could not be verified.');
    for (const port of [ports.backend, ports.bridge]) {
      if (adbReversePortStatus(existing.output, port) !== 'absent') {
        throw new Error('A run-selected ADB reverse port is already mapped.');
      }
      const mapped = await spawnResult('adb', ['-s', serial, 'reverse', 'tcp:' + port, 'tcp:' + port]);
      if (mapped.code !== 0) throw new Error('Run-owned ADB reverse mapping could not be created.');
      ownedReversePorts.push(port);
    }
    const verified = await spawnResult('adb', ['-s', serial, 'reverse', '--list']);
    if (verified.code !== 0 || ownedReversePorts.some((port) => adbReversePortStatus(verified.output, port) !== 'exact')) {
      throw new Error('Run-owned ADB reverse mappings did not verify.');
    }
    bridgeState.apiReverseMapped = true;
    bridgeState.bridgeReverseMapped = true;
  }
  const env = {
    ...process.env,
    NODE_ENV: 'test', PORT: String(ports.backend), CORS_ORIGIN: 'http://' + deviceBridgeHost,
    DATABASE_URL: databaseUrl, JWT_SECRET: randomBytes(48).toString('base64url'),
    JWT_ACCESS_TTL: '15m', JWT_ACCESS_TTL_SECONDS: '900',
    LUMINO_BACKEND_ROOT: backend, LUMINO_EXPECTED_DATABASE: pg.dbName,
    LUMINO_EXPECTED_DATABASE_USER: 'postgres', LUMINO_LS07_SCHEDULE_SCENARIO: 'populated',
  };
  stage = 'MIGRATE';
  const migrate = await spawnResult(join(backend, 'node_modules/.bin/prisma'), ['migrate', 'deploy', '--schema', '../prisma/schema.prisma'], { cwd: backend, env });
  if (migrate.code !== 0) throw new Error('Isolated database migrations failed.');
  preflight.checks.migrationsApplied = true;
  stage = 'FIXTURE_SEED';
  let seeded;
  try {
    seeded = await spawnResult(process.execPath, [fixturePath], {
      cwd: backend,
      env: fixtureEnvironment(databaseUrl, pg.dbName),
    });
  } catch (error) {
    diagnostics.push({
      phase: 'FIXTURE_SEED', category: 'spawn_or_output_limit',
      helperExitCode: error.processExitCode ?? null, helperSignal: error.processSignal ?? null,
      stdoutBytes: Number.isSafeInteger(error.stdoutBytes) ? error.stdoutBytes : 0,
      stderrBytes: Number.isSafeInteger(error.stderrBytes) ? error.stderrBytes : 0,
      rawOutputPersisted: false, stderrPersisted: false,
    });
    throw new Error('Fixture helper process unavailable; sanitized diagnostics retained.');
  }
  if (seeded.code !== 0) {
    diagnostics.push({
      phase: 'FIXTURE_SEED', category: 'helper_nonzero_exit',
      helperExitCode: seeded.code, helperSignal: seeded.signal,
      stdoutBytes: seeded.stdoutBytes, stderrBytes: seeded.stderrBytes,
      rawOutputPersisted: false,
      stderrPersisted: false,
    });
    throw new Error('Synthetic fixture seeding failed; sanitized exit record retained.');
  }
  let fixture;
  try {
    fixture = JSON.parse(seeded.stdout);
  } catch {
    diagnostics.push({
      phase: 'FIXTURE_SEED', category: 'fixture_stdout_not_json',
      helperExitCode: seeded.code, helperSignal: seeded.signal,
      stdoutBytes: seeded.stdoutBytes, stderrBytes: seeded.stderrBytes,
      rawOutputPersisted: false, stderrPersisted: false,
    });
    throw new Error('Fixture helper stdout was not valid JSON; sanitized diagnostics retained.');
  }
  if (!fixture || typeof fixture !== 'object' || typeof fixture.email !== 'string' || typeof fixture.password !== 'string') {
    diagnostics.push({
      phase: 'FIXTURE_SEED', category: 'fixture_shape_invalid',
      helperExitCode: seeded.code, helperSignal: seeded.signal,
      stdoutBytes: seeded.stdoutBytes, stderrBytes: seeded.stderrBytes,
      rawOutputPersisted: false, stderrPersisted: false,
    });
    throw new Error('Fixture helper output shape was invalid; sanitized diagnostics retained.');
  }
  preflight.checks.fixtureSeeded = true;
  let user;
  try {
    const { PrismaClient } = backendRequire('@prisma/client');
    prisma = new PrismaClient({ datasources: { db: { url: databaseUrl } } });
    await prisma.$connect();
    user = await prisma.user.findUnique({
      where: { email: fixture.email },
      select: {
        id: true, authVersion: true, status: true,
        studentProfile: { select: { id: true, schoolId: true } },
        memberships: { where: { status: 'ACTIVE' }, select: { schoolId: true } },
        userRoles: { select: { role: true, schoolId: true } },
      },
    });
    if (!user?.studentProfile || user.status !== 'ACTIVE') throw new Error();
  } catch {
    diagnostics.push({
      phase: 'FIXTURE_DB_VERIFY', category: 'db_connect_or_context_query_failure',
      helperExitCode: seeded.code, helperSignal: seeded.signal,
      stdoutBytes: seeded.stdoutBytes, stderrBytes: seeded.stderrBytes,
      rawOutputPersisted: false, stderrPersisted: false,
    });
    throw new Error('Synthetic fixture DB verification failed; sanitized diagnostics retained.');
  }
  preflight.checks.fixtureContextVerifiedFromDatabase = true;
  const activeMembershipCount = user.memberships.filter((membership) => membership.schoolId === user.studentProfile.schoolId).length;
  const studentRoleCount = user.userRoles.filter((role) => role.role === 'STUDENT'
    && role.schoolId === user.studentProfile.schoolId).length;
  preflight.checks.fixtureActiveUser = user.status === 'ACTIVE';
  preflight.checks.fixtureStudentProfilePresent = Boolean(user.studentProfile.id);
  preflight.checks.fixtureActiveMembershipCount = activeMembershipCount;
  preflight.checks.fixtureMatchingStudentRoleCount = studentRoleCount;
  if (activeMembershipCount < 1 || studentRoleCount < 1) {
    failureCategory = 'fixture_context_not_authorized';
    throw new Error('Synthetic fixture authorization context did not verify.');
  }
  bridgeState.context = {
    baseUrl: 'http://' + deviceBridgeHost + ':' + ports.backend + '/api/v1/',
    email: fixture.email, password: fixture.password, schoolId: user.studentProfile.schoolId,
    userId: user.id, studentId: user.studentProfile.id, authVersion: user.authVersion,
  };
  bridgeState.fixtureStudentId = user.studentProfile.id;
  if (runMode.useContextBridge) {
    bridge = createServer((req, res) => { void bridgeRequest(req, res); });
    await new Promise((resolve, reject) => { bridge.once('error', reject); bridge.listen(ports.bridge, '127.0.0.1', resolve); });
    preflight.checks.contextBridgeReady = true;
  } else {
    preflight.checks.contextBridgeNotUsed = true;
  }

  stage = 'BACKEND_START';
  const ready = join(evidence, 'backend-ready.json');
  const diagnostic = join(evidence, 'backend-bootstrap-diagnostic.json');
  const lifecycleReady = join(evidence, 'backend-http-lifecycle-ready.json');
  const bootEnv = {
    ...env,
    LUMINO_TEST_READY_FILE: ready,
    LUMINO_TEST_DIAGNOSTIC_FILE: diagnostic,
    LUMINO_TEST_HTTP_AUDIT_FILE: backendHttpAuditPath,
    LUMINO_TEST_HTTP_LIFECYCLE_FILE: backendHttpLifecyclePath,
    LUMINO_TEST_HTTP_LIFECYCLE_READY_FILE: lifecycleReady,
    LUMINO_TEST_ROUTE_REGISTRATION_FILE: backendRouteRegistrationPath,
    LUMINO_TEST_AUTH_INVOCATION_FILE: backendAuthInvocationPath,
    LUMINO_TEST_AUTH_PIPELINE_TRACE_FILE: backendAuthPipelineEvidencePath,
    LUMINO_TEST_BACKEND_CODE_HASH: candidateSnapshot.backendCodeFingerprintSha256,
    LUMINO_TEST_RUN_ID: runId,
  };
  backendProcess = spawn(process.execPath, ['-r', httpLifecycleHookPath, '-r', 'ts-node/register', '-r', 'tsconfig-paths/register', bootPath], { cwd: backend, env: bootEnv, stdio: ['ignore', 'pipe', 'pipe'] });
  backendProcess.once('close', () => { backendProcessClosed = true; });
  backendProcess.once('exit', (code, signal) => {
    if (stage !== 'BACKEND_START') return;
    backendStartResult = sanitizeBackendStartResult({
      runId,
      exitCode: Number.isInteger(code) ? code : null,
      signal: ['SIGABRT', 'SIGINT', 'SIGKILL', 'SIGTERM'].includes(signal) ? signal : null,
    });
  });
  backendProcess.stdout.on('data', (chunk) => captureBackendChildOutput('stdout', chunk));
  backendProcess.stderr.on('data', (chunk) => captureBackendChildOutput('stderr', chunk));
  await waitFor(() => backendProcess.exitCode !== null || backendProcess.signalCode !== null
    || (() => { try { return readFileSync(ready).length > 0; } catch { return false; } })(), 'isolated Backend');
  if (backendProcess.exitCode !== null || backendProcess.signalCode !== null) {
    if (!backendProcessClosed) {
      await new Promise((resolveClose) => backendProcess.once('close', resolveClose));
    }
    backendStartResult ??= sanitizeBackendStartResult({
      runId,
      exitCode: Number.isInteger(backendProcess.exitCode) ? backendProcess.exitCode : null,
      signal: ['SIGABRT', 'SIGINT', 'SIGKILL', 'SIGTERM'].includes(backendProcess.signalCode)
        ? backendProcess.signalCode : null,
    });
    finalizeBackendChildDiagnostic(backendStartResult.childExitCode, backendStartResult.childSignal);
    writePrivate('backend-start-process.json', backendChildDiagnostic);
    failureCategory = backendStartResult.category;
    throw new Error('Backend child exited before readiness; sanitized exit result retained.');
  }
  if (!readFileSync(ready, 'utf8').includes(runId)) throw new Error('Backend readiness proof did not match this run.');
  if (!readFileSync(lifecycleReady, 'utf8').includes(runId)) throw new Error('Run-owned HTTP lifecycle preload was not installed.');
  const routeRegistrationStat = lstatSync(backendRouteRegistrationPath);
  if (routeRegistrationStat.isSymbolicLink() || !routeRegistrationStat.isFile()
    || (routeRegistrationStat.mode & 0o777) !== 0o600
    || realpathSync(backendRouteRegistrationPath) !== backendRouteRegistrationPath) {
    throw new Error('Run-owned route-registration receipt failed restricted-permission validation.');
  }
  backendRouteRegistration = JSON.parse(readFileSync(backendRouteRegistrationPath, 'utf8'));
  const routeRegistrationKeys = Object.keys(backendRouteRegistration).sort().join(',');
  if (backendRouteRegistration.schemaVersion !== 1 || backendRouteRegistration.runId !== runId
    || backendRouteRegistration.backendCodeHash !== candidateSnapshot.backendCodeFingerprintSha256
    || routeRegistrationKeys !== 'authControllerMetadataValid,authMeRouteRegistered,backendCodeHash,mobileLoginRouteRegistered,runId,schemaVersion'
    || typeof backendRouteRegistration.authMeRouteRegistered !== 'boolean'
    || typeof backendRouteRegistration.mobileLoginRouteRegistered !== 'boolean'
    || typeof backendRouteRegistration.authControllerMetadataValid !== 'boolean') {
    throw new Error('Run-owned route-registration receipt failed allowlist validation.');
  }
  preflight.checks.backendAuthControllerMetadataValid = backendRouteRegistration.authControllerMetadataValid;
  preflight.checks.backendAuthMeRouteRegistered = backendRouteRegistration.authMeRouteRegistered;
  preflight.checks.backendMobileLoginRouteRegistered = backendRouteRegistration.mobileLoginRouteRegistered;
  writePrivate('backend-route-registration-summary.json', backendRouteRegistration);
  if (!backendRouteRegistration.authMeRouteRegistered || !backendRouteRegistration.mobileLoginRouteRegistered
    || !backendRouteRegistration.authControllerMetadataValid) {
    failureCategory = 'backend_auth_route_registration_mismatch';
    throw new Error('Run-owned Backend Auth route registration did not match its controller metadata.');
  }
  preflight.checks.backendReady = true;
  preflight.checks.backendHttpLifecycleHookReady = true;
  recordBackendProcessState('after_backend_ready');

  if (runMode.useContextBridge) {
    stage = 'HTTP_BRIDGE_HOST_PROBE';
    recordBackendProcessState('before_bridge_host_probe');
    const bridgeHostProbe = await executeHttpProbe({
      runId, probeId: 'bridge_host_health',
      url: 'http://127.0.0.1:' + ports.bridge + '/health', expectedStatus: 204,
    });
    recordProbe(bridgeHostProbe);
    preflight.checks.bridgeHttpHealthReachable = bridgeHostProbe.passed;
    if (!bridgeHostProbe.passed) {
      failureCategory = bridgeHostProbe.category;
      throw new Error('Bridge host HTTP preflight failed.');
    }

    stage = 'EMULATOR_BRIDGE_TCP_PROBE';
    const bridgeTcpProbe = await emulatorTcpProbe('emulator_bridge_tcp', ports.bridge);
    recordProbe(bridgeTcpProbe);
    preflight.checks.emulatorCanReachBridge = bridgeTcpProbe.passed;
    if (!bridgeTcpProbe.passed) {
      failureCategory = bridgeTcpProbe.category;
      throw new Error('Emulator could not reach the run-owned bridge port.');
    }

    stage = 'EMULATOR_BACKEND_TCP_PROBE';
    recordBackendProcessState('before_emulator_backend_tcp_probe');
    const backendTcpProbe = await emulatorTcpProbe('emulator_backend_tcp', ports.backend);
    recordBackendProcessState('after_emulator_backend_tcp_probe');
    recordProbe(backendTcpProbe);
    preflight.checks.emulatorCanReachBackend = backendTcpProbe.passed;
    if (!backendTcpProbe.passed) {
      failureCategory = backendTcpProbe.category;
      throw new Error('Emulator could not reach the run-owned Backend port.');
    }
  }

  if (hostLoginDiagnosticOnly) {
    stage = 'HOST_ONLY_AUTH_PREFLIGHT';
    const hostAuthCorrelation = randomUUID();
    const hostAuthProbe = await executeHttpProbe({
      runId, probeId: 'backend_host_auth',
      url: 'http://127.0.0.1:' + ports.backend + '/api/v1/auth/me', expectedStatus: 401,
      headers: { 'X-Correlation-ID': hostAuthCorrelation },
    });
    const hostAuthReceipt = { ...hostAuthProbe, correlationId: hostAuthCorrelation };
    writePrivate('probe-host_auth_me.json', hostAuthReceipt);
    httpServiceProbeResults.push(hostAuthReceipt);

    const emptyLoginCorrelation = randomUUID();
    const emptyLoginProbe = await executeHttpProbe({
      runId, probeId: 'backend_host_login_route',
      url: 'http://127.0.0.1:' + ports.backend + '/api/v1/auth/mobile/login', expectedStatus: 400,
      method: 'POST', body: '{}',
      headers: { 'Content-Type': 'application/json', 'X-Correlation-ID': emptyLoginCorrelation },
    });
    const emptyLoginReceipt = { ...emptyLoginProbe, correlationId: emptyLoginCorrelation };
    writePrivate('probe-host_login_route_validation.json', emptyLoginReceipt);
    httpServiceProbeResults.push(emptyLoginReceipt);
    backendHttpLifecycleEvents = readBackendHttpLifecycle(backendHttpLifecyclePath);
    const expectedReceipts = [
      { correlationId: hostAuthCorrelation, method: 'GET', path: '/api/v1/auth/me', status: 401 },
      { correlationId: emptyLoginCorrelation, method: 'POST', path: '/api/v1/auth/mobile/login', status: 400 },
    ];
    preflight.checks.hostAuthProbeExpectedStatus = hostAuthProbe.passed;
    preflight.checks.hostLoginValidationExpectedStatus = emptyLoginProbe.passed;
    preflight.checks.hostProbeLifecycleCorrelated = expectedReceipts.every((expected) =>
      backendHttpLifecycleEvents.some((event) => event.correlationId === expected.correlationId
        && event.method === expected.method && event.path === expected.path && event.event === 'request_received')
      && backendHttpLifecycleEvents.some((event) => event.correlationId === expected.correlationId
        && event.method === expected.method && event.path === expected.path
        && event.event === 'response_finished' && event.status === expected.status));
    if (!hostAuthProbe.passed || !emptyLoginProbe.passed || !preflight.checks.hostProbeLifecycleCorrelated) {
      failureCategory = 'host_only_auth_preflight_failed';
      throw new Error('Run-owned host-only Auth preflight did not reconcile.');
    }
  }

  if (runHostBridgeAuthPreflight) {
    stage = 'BACKEND_AUTH_HOST_PROBE';
    const hostCorrelation = randomUUID();
    const hostProbe = await executeHttpProbe({
      runId, probeId: 'backend_host_auth',
      url: 'http://127.0.0.1:' + ports.backend + '/api/v1/auth/me', expectedStatus: 401,
      headers: { 'X-Correlation-ID': hostCorrelation },
    });
    const hostReceipt = { ...hostProbe, correlationId: hostCorrelation };
    writePrivate('probe-backend_host_auth.json', hostReceipt);
    httpServiceProbeResults.push(hostReceipt);

    stage = 'BACKEND_AUTH_BRIDGE_PROBE';
    const bridgeCorrelation = randomUUID();
    const bridgeProbe = await executeHttpProbe({
      runId, probeId: 'bridge_backend_auth',
      url: 'http://127.0.0.1:' + ports.bridge + '/backend-auth-probe', expectedStatus: 401,
      headers: { 'X-Correlation-ID': bridgeCorrelation, 'X-Lumino-Test-Token': bridgeToken },
    });
    const bridgeReceipt = { ...bridgeProbe, correlationId: bridgeCorrelation };
    writePrivate('probe-bridge_backend_auth.json', bridgeReceipt);
    httpServiceProbeResults.push(bridgeReceipt);
    const lifecycleEvents = readBackendHttpLifecycle(backendHttpLifecyclePath);
    backendHttpLifecycleEvents = lifecycleEvents;
    writePrivate('backend-http-lifecycle-summary.json', {
      runId,
      hostCorrelation,
      bridgeCorrelation,
      events: lifecycleEvents.filter((event) => [hostCorrelation, bridgeCorrelation].includes(event.correlationId)),
    });
    preflight.checks.backendAuthHostProbe = hostProbe.passed;
    preflight.checks.backendAuthBridgeProbe = bridgeProbe.passed;
    preflight.checks.backendLifecycleHostRequestReceived = lifecycleEvents.some((event) =>
      event.correlationId === hostCorrelation && event.event === 'request_received');
    preflight.checks.backendLifecycleHostResponseFinished = lifecycleEvents.some((event) =>
      event.correlationId === hostCorrelation && event.event === 'response_finished' && event.status === 401);
    preflight.checks.backendLifecycleBridgeRequestReceived = lifecycleEvents.some((event) =>
      event.correlationId === bridgeCorrelation && event.event === 'request_received');
    preflight.checks.backendLifecycleBridgeResponseFinished = lifecycleEvents.some((event) =>
      event.correlationId === bridgeCorrelation && event.event === 'response_finished' && event.status === 401);
    if (!hostProbe.passed || !bridgeProbe.passed) {
      const unfinishedHostRequest = preflight.checks.backendLifecycleHostRequestReceived
        && !preflight.checks.backendLifecycleHostResponseFinished;
      const unfinishedBridgeRequest = preflight.checks.backendLifecycleBridgeRequestReceived
        && !preflight.checks.backendLifecycleBridgeResponseFinished;
      failureCategory = unfinishedHostRequest || unfinishedBridgeRequest
        ? 'backend_pipeline_no_response'
        : !hostProbe.passed ? hostProbe.category : bridgeProbe.category;
      throw new Error('Backend Auth host/bridge preflight did not receive the expected response.');
    }
    if (!preflight.checks.backendLifecycleHostRequestReceived
      || !preflight.checks.backendLifecycleHostResponseFinished
      || !preflight.checks.backendLifecycleBridgeRequestReceived
      || !preflight.checks.backendLifecycleBridgeResponseFinished) {
      failureCategory = 'backend_lifecycle_event_missing';
      throw new Error('Backend HTTP lifecycle evidence did not reconcile for host and bridge probes.');
    }

    stage = 'BACKEND_MOBILE_LOGIN_ROUTE_PROBE';
    const loginRouteCorrelation = randomUUID();
    const loginRouteProbe = await executeHttpProbe({
      runId, probeId: 'backend_host_login_route',
      url: 'http://127.0.0.1:' + ports.backend + '/api/v1/auth/mobile/login',
      expectedStatus: 400, method: 'POST', body: '{}',
      headers: { 'Content-Type': 'application/json', 'X-Correlation-ID': loginRouteCorrelation },
    });
    const loginRouteReceipt = { ...loginRouteProbe, correlationId: loginRouteCorrelation };
    writePrivate('probe-backend_host_login_route.json', loginRouteReceipt);
    httpServiceProbeResults.push(loginRouteReceipt);
    backendHttpLifecycleEvents = readBackendHttpLifecycle(backendHttpLifecyclePath);
    const loginRequestReceived = backendHttpLifecycleEvents.some((event) => event.correlationId === loginRouteCorrelation
      && event.method === 'POST' && event.path === '/api/v1/auth/mobile/login' && event.event === 'request_received');
    const loginResponseFinished = backendHttpLifecycleEvents.some((event) => event.correlationId === loginRouteCorrelation
      && event.method === 'POST' && event.path === '/api/v1/auth/mobile/login'
      && event.event === 'response_finished' && event.status === 400);
    preflight.checks.backendMobileLoginProbeExpectedStatus = loginRouteProbe.passed;
    preflight.checks.backendMobileLoginRequestReceived = loginRequestReceived;
    preflight.checks.backendMobileLoginResponseFinished = loginResponseFinished;
    writePrivate('backend-mobile-login-route-probe-summary.json', {
      runId, correlationId: loginRouteCorrelation,
      expectedStatus: 400, actualStatus: loginRouteProbe.actualStatus,
      category: loginRouteProbe.category, requestReceived: loginRequestReceived,
      responseFinished: loginResponseFinished,
    });
    if (!loginRouteProbe.passed || !loginRequestReceived || !loginResponseFinished) {
      failureCategory = loginRouteProbe.actualStatus === 404 ? 'backend_login_route_runtime_404'
        : !loginRequestReceived ? 'backend_login_route_request_not_observed'
          : !loginResponseFinished ? 'backend_login_route_response_not_finished' : loginRouteProbe.category;
      throw new Error('Run-owned Backend mobile login route probe did not reconcile.');
    }
  }

  preflight.checks.backendAuthProbeDeferredToInstrumentedOkHttp = !runHostBridgeAuthPreflight && !hostLoginDiagnosticOnly;
  preflight.checks.emulatorBridgeHttpHealthDeferredToInstrumentedOkHttp = !runHostBridgeAuthPreflight && !hostLoginDiagnosticOnly;

  writePrivate('http-service-preflight.json', {
    runId,
    result: hostLoginDiagnosticOnly ? 'PASS_TO_HOST_ONLY_LOGIN_DIAGNOSTIC'
      : hostLoginComparison ? 'PASS_TO_HOST_AND_ANDROID_LOGIN_COMPARISON' : 'PASS_TO_INSTRUMENTED_AUTH_PROBE',
    probes: httpServiceProbeResults,
    backendProcessStates,
    authProbe: hostLoginBeforeInstrumentation
      ? 'Host-only direct login will use the fixture in memory after 401/400 preflight probes.'
      : 'Android test APK OkHttp through run-owned bridge; must return 401 before live login/data requests',
  });
  preflight.result = 'PASS';
  writePrivate('preflight.json', {
    runId, result: 'PASS', candidate: candidateSnapshot,
    endpoints: {
      backend: {
        bindAddress: '127.0.0.1', port: ports.backend,
        emulatorTcpProbe: !hostLoginDiagnosticOnly,
        authHttpProbe: hostLoginDiagnosticOnly ? 'host-only bounded direct probes' : 'test-APK OkHttp through bridge',
      },
      ...(hostLoginDiagnosticOnly ? {} : {
        bridge: { bindAddress: '127.0.0.1', port: ports.bridge, hostHttpProbeStatus: 204, emulatorTcpProbe: true, emulatorHttpHealthProbe: 'test-APK OkHttp' },
      }),
    },
    syntheticPostgres: 'run-owned ephemeral container, host loopback only',
    backend: 'run-owned local synthetic service ready',
    fixture: 'seeded and DB-resolved in memory only',
    bridge: hostLoginDiagnosticOnly ? 'not used by host-only diagnostic' : 'host loopback, in-memory payload, no capability/credentials in args or persisted evidence',
    checks: preflight.checks,
    liveTestExecuted: false,
    hostAndBridgeAuthProbesExecuted: runHostBridgeAuthPreflight,
    hostOnlyAuthProbesExecuted: hostLoginDiagnosticOnly,
  });
  if (hostLoginBeforeInstrumentation) {
    stage = 'HOST_LOGIN_DIAGNOSTIC';
    hostLoginDiagnosticAttempted = true;
    const correlationId = randomUUID();
    let accessTokenForSchedule = '';
    let loginPayload = JSON.stringify({ email: bridgeState.context.email, password: bridgeState.context.password });
    try {
      const response = await fetch('http://127.0.0.1:' + ports.backend + '/api/v1/auth/mobile/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Correlation-ID': correlationId },
        body: loginPayload,
        signal: AbortSignal.timeout(10_000),
      });
      hostLoginDiagnostic = {
        runId, correlationId, method: 'POST', path: '/api/v1/auth/mobile/login', status: response.status,
        client: 'Node fetch, host loopback', payloadFields: ['email', 'password'],
        explicitHeaderNames: ['Content-Type', 'X-Correlation-ID'],
        fixtureHelperShaMatched: candidateSnapshot.fixtureHelperSha256 === fixtureHash,
        androidWillReceiveSameFixtureContext: hostLoginComparison && bridgeState.context !== null,
        requestBodyPersisted: false, responseBodyPersisted: false, credentialsPersisted: false,
      };
      if (response.status === 200) {
        const login = await response.json();
        const accessToken = typeof login?.accessToken === 'string' ? login.accessToken : '';
        const refreshToken = typeof login?.refreshToken === 'string' ? login.refreshToken : '';
        let claims = null;
        try { claims = JSON.parse(Buffer.from(accessToken.split('.')[1] ?? '', 'base64url').toString('utf8')); } catch {}
        hostLoginDiagnostic.loginShapeValid = login?.sessionScope === 'MOBILE' && accessToken.length > 0 && refreshToken.length > 0;
        hostLoginDiagnostic.studentRoleAuthorized = Array.isArray(claims?.roles)
          && claims.roles.some((role) => role.role === 'STUDENT' && role.schoolId === user.studentProfile.schoolId);
        hostLoginDiagnostic.mobileScopeClaimValid = claims?.sessionScope === 'MOBILE';
        accessTokenForSchedule = accessToken;
        loginPayload = '';
        if (!hostLoginDiagnostic.loginShapeValid || !hostLoginDiagnostic.studentRoleAuthorized
          || !hostLoginDiagnostic.mobileScopeClaimValid) failureCategory = 'host_login_context_validation_failed';
      } else {
        loginPayload = '';
        await response.body?.cancel();
        failureCategory = response.status === 404 ? 'host_login_http_404' : 'host_login_unexpected_http_status';
      }
    } catch (error) {
      loginPayload = '';
      if (!failureCategory) failureCategory = error?.name === 'TimeoutError' ? 'host_login_timeout' : 'host_login_transport_or_parse_failure';
      if (hostLoginDiagnostic === null) hostLoginDiagnostic = {
        runId, correlationId, method: 'POST', path: '/api/v1/auth/mobile/login', status: null,
        client: 'Node fetch, host loopback', payloadFields: ['email', 'password'],
        explicitHeaderNames: ['Content-Type', 'X-Correlation-ID'],
        fixtureHelperShaMatched: candidateSnapshot.fixtureHelperSha256 === fixtureHash,
        androidWillReceiveSameFixtureContext: hostLoginComparison && bridgeState.context !== null,
        requestBodyPersisted: false, responseBodyPersisted: false, credentialsPersisted: false,
      };
    }
    try {
      backendHttpLifecycleEvents = readBackendHttpLifecycle(backendHttpLifecyclePath);
      backendAuthPipelineEvents = readBackendAuthPipelineEvents(backendAuthPipelineEvidencePath);
    } catch {
      failureCategory = 'host_login_trace_invalid';
      throw new Error('Host-only login trace could not be reconciled.');
    }
    const matchingHttp = backendHttpLifecycleEvents.filter((event) => event.correlationId === correlationId);
    const matchingPipeline = backendAuthPipelineEvents.filter((event) => event.correlationId === correlationId);
    hostLoginDiagnostic.backendRequestReceived = matchingHttp.some((event) => event.event === 'request_received'
      && event.method === 'POST' && event.path === '/api/v1/auth/mobile/login');
    hostLoginDiagnostic.backendResponseFinished = matchingHttp.some((event) => event.event === 'response_finished'
      && event.method === 'POST' && event.path === '/api/v1/auth/mobile/login'
      && event.status === hostLoginDiagnostic.status);
    hostLoginDiagnostic.pipelineStages = matchingPipeline.map(({ stage, outcome, exceptionClass, status }) => ({
      stage, outcome, ...(exceptionClass ? { exceptionClass } : {}), ...(Number.isInteger(status) ? { status } : {}),
    }));
    hostLoginDiagnostic.traceEventCount = matchingPipeline.length;
    hostLoginDiagnostic.correlated = hostLoginDiagnostic.backendRequestReceived && hostLoginDiagnostic.backendResponseFinished;
    writePrivate('host-login-diagnostic.json', hostLoginDiagnostic);
    if (!hostLoginDiagnostic.correlated) {
      failureCategory = 'host_login_lifecycle_not_reconciled';
      throw new Error('Host-only synthetic login did not reconcile with the run-owned Backend lifecycle.');
    }
    if (hostLoginDiagnostic.status !== 200 || hostLoginDiagnostic.traceEventCount === 0
      || !hostLoginDiagnostic.loginShapeValid || !hostLoginDiagnostic.studentRoleAuthorized
      || !hostLoginDiagnostic.mobileScopeClaimValid) {
      failureCategory ??= 'host_login_unexpected_http_status';
      throw new Error('Host-only synthetic login returned a non-success result or no pipeline trace.');
    }
    hostLoginDiagnosticPassed = true;
    if (hostLoginDiagnosticOnly) {
      stage = 'HOST_SCHEDULE_DIAGNOSTIC';
      const scheduleCorrelationId = randomUUID();
      let scheduleBody = null;
      try {
        const response = await fetch('http://127.0.0.1:' + ports.backend + '/api/v1/student-portal/schedule', {
          method: 'GET',
          headers: {
            Authorization: 'Bearer ' + accessTokenForSchedule,
            'X-School-Id': user.studentProfile.schoolId,
            'X-Correlation-ID': scheduleCorrelationId,
          },
          signal: AbortSignal.timeout(10_000),
        });
        if (response.status === 200) scheduleBody = await response.json();
        else await response.body?.cancel();
        hostScheduleDiagnostic = summarizeScheduleResponse({
          runId, correlationId: scheduleCorrelationId, status: response.status, body: scheduleBody,
        });
      } catch {
        hostScheduleDiagnostic = {
          runId, correlationId: scheduleCorrelationId, status: null, bodyShape: 'unavailable',
          rowCount: null, firstRowFields: [], firstRowFieldTypes: {}, dayOfWeek: null,
          startsAt: null, endsAt: null, timeValuesValid: false,
        };
      } finally {
        accessTokenForSchedule = '';
        scheduleBody = null;
      }
      try {
        backendHttpLifecycleEvents = readBackendHttpLifecycle(backendHttpLifecyclePath);
      } catch {
        failureCategory = 'host_schedule_lifecycle_trace_invalid';
        throw new Error('Host schedule lifecycle evidence was unavailable or invalid.');
      }
      const matchingScheduleHttp = backendHttpLifecycleEvents.filter((event) => event.correlationId === scheduleCorrelationId);
      hostScheduleDiagnostic.backendRequestReceived = matchingScheduleHttp.some((event) => event.event === 'request_received'
        && event.method === 'GET' && event.path === '/api/v1/student-portal/schedule');
      hostScheduleDiagnostic.backendResponseFinished = matchingScheduleHttp.some((event) => event.event === 'response_finished'
        && event.method === 'GET' && event.path === '/api/v1/student-portal/schedule'
        && event.status === hostScheduleDiagnostic.status);
      hostScheduleDiagnostic.correlated = hostScheduleDiagnostic.backendRequestReceived
        && hostScheduleDiagnostic.backendResponseFinished;
      hostScheduleDiagnosticPassed = validateScheduleDiagnostic(hostScheduleDiagnostic)
        && hostScheduleDiagnostic.correlated;
      writePrivate('host-schedule-diagnostic.json', hostScheduleDiagnostic);
      if (!hostScheduleDiagnosticPassed) {
        failureCategory = !hostScheduleDiagnostic.backendRequestReceived ? 'host_schedule_request_not_observed'
          : !hostScheduleDiagnostic.backendResponseFinished ? 'host_schedule_response_not_finished'
            : 'host_schedule_unexpected_shape_or_values';
        throw new Error('Run-owned host Schedule diagnostic did not match the allowlisted fixture shape.');
      }
    }
    if (hostLoginDiagnosticOnly) return;
  }
  if (physicalOsValidation && !apksInstalled) {
    stage = 'APK_INSTALL_PREFLIGHT';
    if (scopedUserId === null || scopedUserId === 0) {
      if (isolatedPackageMode) {
        const existingPackage = await spawnResult('adb', [
          '-s', serial, 'shell', 'pm', 'path', '--user', '0', 'com.wokant.luminostudy.dev.sp02physical',
        ]);
        const isolatedAppDigest = await installedApkDigest(applicationId);
        const isolatedTestDigest = await installedApkDigest(testApplicationId);
        const isolatedPackagesAbsent = isolatedAppDigest === null && isolatedTestDigest === null;
        const isolatedPackagesMatch = isolatedAppDigest === sha(appApk) && isolatedTestDigest === sha(testApk);
        if (existingPackage.code !== 0 || !/^package:\/data\/app\//m.test(existingPackage.output)
          || !(isolatedPackagesAbsent || isolatedPackagesMatch)) {
          failureCategory = 'isolated_package_install_target_not_pristine';
          throw new Error('Existing app must remain installed; isolated package IDs must be absent or match the exact approved APK hashes.');
        }
        preflight.checks.existingPackagePreservedAndIsolatedPackageHashesVerified = isolatedPackagesMatch;
        preflight.checks.existingPackagePreservedAndIsolatedIdsAbsent = isolatedPackagesAbsent;
        if (isolatedPackagesMatch) {
          apksInstalled = true;
          preflight.checks.isolatedApksAlreadyInstalledAndUnchanged = true;
        }
      }
      if (!apksInstalled) {
        const appInstall = await spawnResult('adb', ['-s', serial, 'install', '-r', appApk]);
        const testInstall = await spawnResult('adb', ['-s', serial, 'install', '-r', testApk]);
        if (appInstall.code !== 0 || testInstall.code !== 0) throw new Error('APK installation failed.');
        apksInstalled = true;
        preflight.checks.isolatedApksInstalled = true;
      }
    } else {
      const packages = await spawnResult('adb', [
        '-s', serial, 'shell', 'pm', 'list', 'packages', '--user', String(scopedUserId),
      ]);
      const packageList = packages.output ?? '';
      if (packages.code !== 0 || !packageList.includes('package:com.wokant.luminostudy.dev')
        || !packageList.includes('package:com.wokant.luminostudy.dev.test')) {
        failureCategory = 'secondary_user_packages_not_prepared';
        throw new Error('App and test APKs are not installed for the run-owned Android user.');
      }
      const foreground = await spawnResult('adb', ['-s', serial, 'shell', 'am', 'get-current-user']);
      if (foreground.code !== 0 || foreground.output.trim() !== String(scopedUserId)) {
        failureCategory = 'secondary_user_not_foreground';
        throw new Error('Run-owned Android user is not the foreground user.');
      }
    }
    apksInstalled = true;
    const existingStatePaths = [
      'shared_prefs/lumino_secure_session.xml',
      'shared_prefs/lumino_mobile_context.xml',
      'shared_prefs/lumino_pending_revocations.xml',
      'databases/lumino_offline_v1.db',
      'databases/lumino_offline_v1.db-wal',
      'databases/lumino_offline_v1.db-shm',
    ];
    const existingState = await Promise.all(existingStatePaths.map((path) => spawnResult('adb', [
      '-s', serial, 'shell', 'run-as', applicationId, 'test', '-e', path,
    ])));
    if (existingState.some((result) => result.code === 0)) {
      failureCategory = 'production_app_test_state_not_empty';
      throw new Error('Production Application OS callback test requires an empty synthetic app session/cache.');
    }
    if (existingState.some((result) => result.code !== 1)) {
      failureCategory = 'production_app_test_state_unverified';
      throw new Error('Production Application pre-test state could not be verified safely.');
    }
    const journalPaths = [
      'databases/ls-sp02-05-' + runId + '.db-journal',
      'databases/ls-sp02-05-cold-start-' + runId + '.db-journal',
      'databases/lumino_offline_v1.db-journal',
    ];
    const journalState = await Promise.all(journalPaths.map((path) => spawnResult('adb', [
      '-s', serial, 'shell', 'run-as', applicationId, 'test', '-e', path,
    ])));
    if (journalState.some((result) => result.code === 0)) {
      failureCategory = 'synthetic_database_journal_preexisting';
      throw new Error('A SQLite journal exists before the isolated callback scenario; it will not be deleted.');
    }
    if (journalState.some((result) => result.code !== 1)) {
      failureCategory = 'synthetic_database_journal_state_unverified';
      throw new Error('SQLite journal absence could not be verified safely before the callback scenario.');
    }
    preflight.checks.syntheticDatabaseJournalsAbsent = true;
    productionAppStateWasClean = true;
    preflight.checks.productionAppSyntheticStateWasEmpty = true;
  }
  const hostEntryPhase = hostModeEntryPhase(runMode);
  if (hostEntryPhase) {
    stage = hostEntryPhase;
    await runHostOsCallback();
    return;
  }
  if (!runMode.allowInstrumentation) return;

  stage = 'APK_INSTALL';
  if (!apksInstalled) {
    if (scopedUserId === null || scopedUserId === 0) {
      const appInstall = await spawnResult('adb', ['-s', serial, 'install', '-r', appApk]);
      const testInstall = await spawnResult('adb', ['-s', serial, 'install', '-r', testApk]);
      if (appInstall.code !== 0 || testInstall.code !== 0) throw new Error('APK installation failed.');
    } else {
      const packages = await spawnResult('adb', [
        '-s', serial, 'shell', 'pm', 'list', 'packages', '--user', String(scopedUserId),
      ]);
      const packageList = packages.output ?? '';
      if (packages.code !== 0 || !packageList.includes('package:com.wokant.luminostudy.dev')
        || !packageList.includes('package:com.wokant.luminostudy.dev.test')) {
        failureCategory = 'secondary_user_packages_not_prepared';
        throw new Error('App and test APKs are not installed for the run-owned Android user.');
      }
      const foreground = await spawnResult('adb', ['-s', serial, 'shell', 'am', 'get-current-user']);
      if (foreground.code !== 0 || foreground.output.trim() !== String(scopedUserId)) {
        failureCategory = 'secondary_user_not_foreground';
        throw new Error('Run-owned Android user is not the foreground user.');
      }
    }
    apksInstalled = true;
  }
  stage = 'LIVE_INSTRUMENTATION';
  instrumentationAttempted = true;
  const result = await spawnResult('adb', buildInstrumentationArgs({
    serial,
    testPackage: testApplicationId,
    runnerClass: isolatedPackageMode
      ? 'androidx.test.runner.AndroidJUnitRunner'
      : 'com.wokant.luminostudy.LuminoHiltTestRunner',
    testMethod,
    extras: [
      '-e', 'bridgePort', String(ports.bridge), '-e', 'runId', runId,
      ...(productionOsConnectivityOnly
        ? ['-e', 'applicationMode', 'production-application', '-e', 'apiPort', String(ports.backend), '-e', 'deviceHost', deviceBridgeHost, '-e', 'bridgeToken', bridgeToken] : []),
    ],
  }));
  const parsedResult = parseInstrumentationResult(result.output, result.code);
  const instrumentationSucceeded = parsedResult.passed;
  terminal = {
    phase: 'LIVE_INSTRUMENTATION',
    testMethod: testMethod.split('#')[1],
    failureClass: sanitizedFailureClass(result.output, instrumentationSucceeded),
    adbExitCode: result.code,
    instrumentationCode: parsedResult.instrumentationCode,
    tests: parsedResult.tests,
    failures: parsedResult.failures,
    errors: parsedResult.errors,
    sanitizedFailure: parsedResult.failure,
    receiptPublication: parsedResult.receiptPublication,
    receiptShape: parsedResult.receiptShape,
  };
  if (diagnosticCaptureOnly) {
    const diagnostic = parsedResult.failure;
    diagnosticCapturePassed = result.code === 0
      && parsedResult.instrumentationCode === -1
      && parsedResult.tests === 1 && parsedResult.failures === 1 && parsedResult.errors === 0
      && diagnostic?.phase === 'diagnostic_sentinel'
      && diagnostic?.exceptionClass === 'AssertionError'
      && diagnostic?.frame?.class === 'com.wokant.luminostudy.offline.SubjectsScheduleBackendOfflineIntegrationTest'
      && diagnostic?.frame?.method === 'diagnosticCaptureSentinelFailure';
    terminal.diagnosticCaptureExpectedFailure = true;
    terminal.diagnosticCaptureVerified = diagnosticCapturePassed;
    if (!diagnosticCapturePassed) {
      failureCategory = 'diagnostic_capture_unverified';
      throw new Error('Sanitized diagnostic failure capture did not match the fixed sentinel.');
    }
    liveTestPassed = true;
    return;
  }
  if (productionOsConnectivityOnly) {
    if (result.code !== 0 || parsedResult.instrumentationCode !== -1 || parsedResult.tests === null) {
      failureCategory = 'instrumentation_result_unreconciled';
      throw new Error('Android instrumentation returned no reconciled JUnit terminal result.');
    }
    try {
      backendHttpAuditEvents = readBackendHttpAudit();
      backendHttpAuditValid = true;
    } catch {
      failureCategory = 'os_callback_backend_audit_invalid';
      throw new Error('Run-owned Backend request audit was unavailable for OS callback verification.');
    }
    const requiredPhases = [
      'online_subjects_loaded', 'online_schedule_loaded',
      'network_loss_requested', 'network_lost', 'offline_subjects_visible', 'offline_schedule_visible',
      'offline_subjects_visible_before_reconnect', 'offline_process_stop_requested', 'offline_process_stopped',
      'offline_main_activity_relaunched', 'offline_subjects_visible_after_relaunch',
      'offline_schedule_visible_after_relaunch',
      'network_restore_requested', 'system_network_validated', 'subjects_recovered_in_ui',
      'online_schedule_updated_loaded', 'network_loss_requested', 'network_lost',
      'offline_subjects_visible_after_second_loss', 'offline_schedule_visible_after_second_loss',
      'network_restore_requested',
      'system_network_validated', 'schedule_recovered_in_ui',
    ];
    const phaseNames = osConnectivityPhases.map((item) => item.phase);
    const phaseOrderValid = requiredPhases.every((phase, index) => phaseNames[index] === phase)
      && osConnectivityPhases.length === requiredPhases.length
      && osConnectivityPhases.every((item, index) => item.runId === runId
        && /^\d+$/.test(item.monotonicNs)
        && (index === 0 || BigInt(item.monotonicNs) > BigInt(osConnectivityPhases[index - 1].monotonicNs)));
    const scheduleRequests = backendHttpAuditEvents.filter((event) => event.method === 'GET'
      && event.path === '/api/v1/student-portal/schedule' && event.status === 200);
    const subjectRequests = backendHttpAuditEvents.filter((event) => event.method === 'GET'
      && event.path === '/api/v1/student-portal/subjects' && event.status === 200);
    const authMeRequests = backendHttpAuditEvents.filter((event) => event.method === 'GET'
      && event.path === '/api/v1/auth/me' && event.status === 200);
    const offlineWindowEvents = osConnectivityPhases.filter((item) => item.phase === 'network_restore_requested');
    const noAcademicHttpDuringOffline = offlineWindowEvents.length === 2
      && offlineWindowEvents.every((item) => item.noAcademicHttpWhileOffline === true);
    const academicHttpAfterReconnectVerified = osConnectivityPhases.some((item) =>
      item.phase === 'subjects_recovered_in_ui' && item.academicHttpAfterReconnectObserved === true)
      && osConnectivityPhases.some((item) =>
        item.phase === 'schedule_recovered_in_ui' && item.academicHttpAfterReconnectObserved === true);
    const apiReverseTransitions = osConnectivityPhases.filter((item) =>
      item.phase === 'network_loss_requested' || item.phase === 'network_restore_requested');
    const apiReverseTransitionVerified = !isolatedPackageMode || (apiReverseTransitions.length === 4
      && apiReverseTransitions.every((item, index) => item.apiReverseMapped === (index % 2 === 1)
        && item.apiTcpReachable === (index % 2 === 1) && item.bridgeReverseMapped === true));
    const osConnectivityValidation = {
      runId,
      applicationMode: 'production-application',
      expectedDevApiBaseUrl: preflight.expectedDevApiBaseUrl ?? null,
      fixtureContextDelivered: bridgeState.fixtureContextDeliveredToAndroid === true,
      fixtureRoomUpdatedWhileOffline: osConnectivityFixtureUpdated,
      fixtureUpdateCount: osConnectivityFixtureUpdateCount,
      fixtureSubjectUpdated: osConnectivityPhases.some((item) => item.fixtureSubjectUpdated === true),
      phaseOrderValid,
      phaseCount: osConnectivityPhases.length,
      validatedAuthMeResponses: authMeRequests.length,
      successfulSubjectResponses: subjectRequests.length,
      successfulScheduleResponses: scheduleRequests.length,
      offlineSubjectsVisible: phaseNames.includes('offline_subjects_visible'),
      offlineScheduleVisible: phaseNames.includes('offline_schedule_visible')
        && phaseNames.includes('offline_schedule_visible_after_second_loss'),
      refreshedSubjectsVisible: phaseNames.includes('subjects_recovered_in_ui'),
      refreshedRoomVisibleInUi: phaseNames.includes('schedule_recovered_in_ui'),
      coldStartAfterProcessTermination: phaseNames.includes('offline_process_stopped')
        && phaseNames.includes('offline_main_activity_relaunched'),
      offlineSubjectsAfterRelaunch: phaseNames.includes('offline_subjects_visible_after_relaunch'),
      offlineScheduleAfterRelaunch: phaseNames.includes('offline_schedule_visible_after_relaunch'),
      noAcademicHttpDuringOffline,
      academicHttpAfterReconnectVerified,
      apiReverseTransitionVerified,
    };
    writePrivate('os-connectivity-validation.json', osConnectivityValidation);
    if (!phaseOrderValid || !bridgeState.fixtureContextDeliveredToAndroid || !osConnectivityFixtureUpdated
      || osConnectivityFixtureUpdateCount !== 2 || authMeRequests.length < 3
      || subjectRequests.length < 2 || scheduleRequests.length < 3
      || !osConnectivityPhases.some((item) => item.fixtureSubjectUpdated === true)
      || !phaseNames.includes('offline_subjects_visible')
      || !phaseNames.includes('subjects_recovered_in_ui')
      || !phaseNames.includes('offline_schedule_visible_after_second_loss')
      || !phaseNames.includes('schedule_recovered_in_ui')
      || !noAcademicHttpDuringOffline || !academicHttpAfterReconnectVerified || !apiReverseTransitionVerified) {
      failureCategory = 'os_network_callback_refresh_not_reconciled';
      throw new Error('Production Application OS network restoration did not reconcile Backend and UI evidence.');
    }
    liveTestPassed = true;
    return;
  }
  try {
    backendHttpAuditEvents = readBackendHttpAudit();
    backendAuthInvocationEvents = readBackendAuthInvocationEvents(backendAuthInvocationPath);
    backendHttpAuditValid = true;
    const clientLogin = bridgeState.events?.find((event) => event.method === 'POST' && event.path === '/auth/mobile/login');
    const loginInvocationEvents = backendAuthInvocationEvents.filter((event) =>
      event.correlationId === clientLogin?.correlationId);
    writePrivate('backend-auth-invocation-login-summary.json', {
      runId,
      correlationId: clientLogin?.correlationId ?? null,
      events: loginInvocationEvents,
    });
    const serverLogin = backendHttpAuditEvents.find((event) => event.method === 'POST'
      && ['/api/v1/auth/mobile/login', '/auth/mobile/login'].includes(event.path)
      && event.correlationId === clientLogin?.correlationId && event.status === clientLogin?.status);
    backendLoginCorrelationVerified = Boolean(clientLogin && serverLogin);
    emulatorHttpBridgeProbeVerified = bridgeState.events?.some((event) => event.method === 'GET'
      && event.path === '/bridge/health' && event.status === 204) === true;
    const clientBackendProbe = bridgeState.events?.find((event) => event.method === 'GET'
      && event.path === '/bridge/backend-auth-probe' && event.status === 401);
    const probeReceipt = bridgeState.probes?.find((probe) => probe.probeId === 'backend_auth_through_bridge'
      && probe.actualStatus === 401 && probe.category === 'expected_status');
    const bridgeForwardProbe = bridgeState.backendAuthProbeForward;
    const serverBackendProbe = backendHttpAuditEvents.find((event) => event.method === 'GET'
      && event.path === '/api/v1/auth/me' && event.correlationId === clientBackendProbe?.correlationId
      && event.status === 401);
    backendAuthProbeCorrelationVerified = Boolean(clientBackendProbe && probeReceipt && bridgeForwardProbe
      && bridgeForwardProbe.correlationId === clientBackendProbe.correlationId
      && probeReceipt.correlationId === clientBackendProbe.correlationId
      && bridgeForwardProbe.actualStatus === 401 && bridgeForwardProbe.category === 'expected_status'
      && serverBackendProbe);
    emulatorHttpBackendProbeVerified = backendAuthProbeCorrelationVerified;
  } catch {
    failureCategory = 'backend_http_audit_invalid';
    throw new Error('Run-owned Backend HTTP audit was unavailable or invalid.');
  }
  liveTestPassed = instrumentationSucceeded && bridgeState.receiptReceived === true
    && backendLoginCorrelationVerified && emulatorHttpBridgeProbeVerified
    && backendAuthProbeCorrelationVerified && emulatorHttpBackendProbeVerified;
  if (bridgeState.receiptReceived !== true) {
    failureCategory = terminal.receiptPublication?.outcome === 'rejected'
      ? 'client_receipt_rejected_' + (terminal.receiptPublication.rejectionCode ?? 'other')
      : terminal.receiptPublication?.outcome === 'transport_failure'
        ? 'client_receipt_transport_failure'
        : terminal.receiptPublication?.outcome === 'accepted'
          ? 'bridge_receipt_not_persisted'
          : 'no_sanitized_http_event_receipt';
    throw new Error('No sanitized Android HTTP event receipt.');
  }
  if (!backendAuthProbeCorrelationVerified) {
    failureCategory = bridgeState.probeFailure
      ? 'client_backend_auth_probe_transport_failure'
      : bridgeState.backendAuthProbeForward?.category ?? 'backend_auth_probe_correlation_missing';
    throw new Error('OkHttp Backend Auth probe did not correlate to an HTTP 401 through the run-owned bridge.');
  }
  if (!backendLoginCorrelationVerified) {
    failureCategory = bridgeState.failure ? 'client_login_transport_failure' : 'backend_login_correlation_missing';
    throw new Error('Client login event did not correlate with Backend audit.');
  }
  if (!emulatorHttpBridgeProbeVerified || !emulatorHttpBackendProbeVerified) {
    failureCategory = 'emulator_http_preflight_unverified';
    throw new Error('Emulator HTTP preflight was not correlated with its synthetic services.');
  }
  if (!instrumentationSucceeded) {
    failureCategory = 'instrumentation_failed';
    throw new Error('Focused live integration failed.');
  }
}

let failure = false;
try { await main(); }
catch (error) {
  failure = true;
  failedAtStage = stage;
  if (!failureCategory) {
    const safeErrorCategory = /^[a-z0-9_]{1,80}$/.test(error?.message ?? '') ? error.message : null;
    const safeErrorCode = typeof error?.code === 'string' && /^[A-Z0-9_]{1,32}$/.test(error.code)
      ? `system_${error.code.toLowerCase()}` : null;
    failureCategory = safeErrorCategory ?? diagnostics.at(-1)?.category ?? safeErrorCode ?? (stage === 'FIXTURE_SEED' || stage === 'FIXTURE_DB_VERIFY'
      ? 'fixture_preflight_failure'
      : stage === 'LIVE_INSTRUMENTATION'
        ? 'instrumentation_or_event_receipt_failure'
        : 'run_stage_failure');
  }
  primaryFailureCategory = failureCategory;
}
finally {
  failedAtStage ??= stage;
  stage = 'CLEANUP';
  if (hostOsUiXmlPath) {
    const removed = await spawnResult('adb', ['-s', serial, 'shell', 'rm', '-f', hostOsUiXmlPath]).catch(() => null);
    diagnostics.push({ phase: 'HOST_UI_XML_CLEANUP', category: removed?.code === 0 ? 'removed' : 'unverified' });
    hostOsUiXmlPath = null;
  }
  if (hostOsRemoteScreenshotPath) {
    const removed = await spawnResult('adb', ['-s', serial, 'shell', 'rm', '-f', hostOsRemoteScreenshotPath]).catch(() => null);
    diagnostics.push({ phase: 'HOST_SCREENSHOT_CLEANUP', category: removed?.code === 0 ? 'removed' : 'unverified' });
    hostOsRemoteScreenshotPath = null;
  }
  if (hostOsLocalScreenshotPath) {
    try { unlinkSync(hostOsLocalScreenshotPath); } catch {}
    hostOsLocalScreenshotPath = null;
  }
  if (hostOsAirplaneBaseline !== null) {
    try {
      const state = await spawnResult('adb', ['-s', serial, 'shell', 'settings', 'get', 'global', 'airplane_mode_on']);
      if (state.code !== 0 || !['0', '1'].includes(state.output.trim())) throw new Error();
      if ((state.output.trim() === '1') !== hostOsAirplaneBaseline) await hostSetAirplane(hostOsAirplaneBaseline);
      hostOsAirplaneRestoration = 'PASS';
    } catch {
      hostOsAirplaneRestoration = 'UNVERIFIED';
      failureCategory ??= 'host_airplane_restore_unverified';
      failure = true;
    }
  }
  if ((hostLoginDiagnosticOnly || physicalOsValidation) && bridgeState.context) {
    bridgeState.context.email = '';
    bridgeState.context.password = '';
    bridgeState.context = null;
  }
  const cleaned = await cleanup().catch(() => {
    cleanupState = { backendProcessClean: false, backendSocketClean: 'UNVERIFIED', dockerClean: false, appDatabaseClean: instrumentationAttempted ? 'UNVERIFIED' : 'NOT_REQUIRED', appFilesClean: instrumentationAttempted ? 'UNVERIFIED' : 'NOT_REQUIRED' };
    return cleanupState;
  });
  if (evidenceDirectoryReady) {
    try {
      backendHttpLifecycleEvents = readBackendHttpLifecycle(join(evidence, 'backend-http-lifecycle.jsonl'));
    } catch {
      backendHttpLifecycleEvents = [];
      diagnostics.push({ phase: 'HTTP_LIFECYCLE_READ', category: 'sanitized_receipt_invalid' });
    }
    if (hostLoginDiagnosticAttempted && backendAuthPipelineEvidencePath) {
      try { backendAuthPipelineEvents = readBackendAuthPipelineEvents(backendAuthPipelineEvidencePath); }
      catch { diagnostics.push({ phase: 'AUTH_PIPELINE_TRACE_READ', category: 'sanitized_receipt_invalid' }); }
    }
  }
  const candidateAfter = (() => {
    try { return captureCandidateSnapshot(); } catch { return null; }
  })();
  const candidateStable = candidateSnapshot !== null && candidateAfter !== null
    && Object.keys(candidateSnapshot).every((key) => candidateSnapshot[key] === candidateAfter[key]);
  const cleanupPassed = cleaned.backendProcessClean
    && (cleaned.backendSocketClean === true || cleaned.backendSocketClean === 'NOT_REQUIRED')
    && cleaned.dockerClean
    && cleaned.deviceReverseClean
    && ['PASS', 'NOT_REQUIRED'].includes(cleaned.appDatabaseClean)
    && ['PASS', 'NOT_REQUIRED'].includes(cleaned.appFilesClean);
  const hostCallbackResult = hostOsConnectivityOnly ? hostCallbackTerminal({
    phases: osConnectivityPhases, junitResult: 'NOT_APPLICABLE',
    uiReached: hostOsUiReached,
    auditVerified: hostOsCallbackPassed && backendHttpAuditValid,
    screenshotVerified: Boolean(hostOsScreenshot?.sha256), cleanupVerified: cleanupPassed,
  }) : null;
  if (hostCallbackResult) terminal = hostCallbackResult;
  const requestedModePassed = hostOsConnectivityOnly ? hostCallbackResult.result === 'HOST_OS_CALLBACK_PASS' : productionOsConnectivityOnly
    ? liveTestPassed
    : diagnosticCaptureOnly
    ? diagnosticCapturePassed
    : hostLoginDiagnosticOnly
    ? hostLoginDiagnosticPassed && hostScheduleDiagnosticPassed
    : hostLoginComparison ? hostLoginDiagnosticPassed && liveTestPassed : liveTestPassed;
  const result = !failure && requestedModePassed && cleanupPassed && candidateStable
      ? (hostOsConnectivityOnly ? 'HOST_OS_CALLBACK_PASS' : productionOsConnectivityOnly ? 'OS_CONNECTIVITY_CALLBACK_PASS'
        : diagnosticCaptureOnly ? 'DIAGNOSTIC_CAPTURE_PASS'
      : hostLoginDiagnosticOnly ? 'HOST_SCHEDULE_DIAGNOSTIC_PASS' : 'PASS')
    : preflight.result === 'PASS' && !instrumentationAttempted && !hostLoginDiagnosticAttempted
      && !hostOsCallbackAttempted ? 'PREFLIGHT_PASS' : 'FAIL';
  const state = ['PASS', 'OS_CONNECTIVITY_CALLBACK_PASS', 'HOST_OS_CALLBACK_PASS', 'HOST_LOGIN_DIAGNOSTIC_PASS', 'HOST_SCHEDULE_DIAGNOSTIC_PASS', 'DIAGNOSTIC_CAPTURE_PASS', 'PREFLIGHT_PASS'].includes(result) ? 'COMPLETED' : 'FAILED';
  if (!cleanupPassed || !candidateStable) {
    const failedBeforeCleanup = failure;
    failure = true;
    cleanupFailureCategory = !cleanupPassed ? 'owned_resource_cleanup_failed' : 'candidate_changed_during_run';
    if (!failedBeforeCleanup) {
      failureCategory = cleanupFailureCategory;
      failedAtStage = 'CLEANUP';
    }
  }
  failureCategories = separateFailureCategories(primaryFailureCategory, cleanupFailureCategory);
  if (evidenceDirectoryReady && realpathSync(dirname(evidence)) === evidenceRoot && lstatSync(evidence).isDirectory()) {
    const manifest = {
      schemaVersion: 1,
      runId,
      parentRunId: /^[0-9a-f]{32}$/.test(process.env.LS_SP02_05_PARENT_RUN_ID ?? '')
        ? process.env.LS_SP02_05_PARENT_RUN_ID : null,
      nodeRuntime: { version: process.versions.node, modulesAbi: process.versions.modules },
      preflightRunId: preflight.runId,
      preflight,
      candidate: candidateSnapshot,
      candidateAfter,
      candidateStable,
      selectedDevice: hostLoginDiagnosticOnly ? 'not-used-host-only' : serial === 'emulator-5554' ? 'approved-emulator-5554' : 'configured-device',
      androidUserId: scopedUserId ?? 0,
      runOwnedPorts: { backend: ports.backend ?? null, bridge: ports.bridge ?? null },
      testMethod: hostLoginDiagnosticOnly ? 'host-only-synthetic-mobile-schedule' : testMethod.split('#')[1],
      fixtureSeeded: preflight.checks.fixtureSeeded === true,
      backendReady: preflight.checks.backendReady === true,
      sanitizedHttpEvents: Array.isArray(bridgeState.events) ? bridgeState.events : [],
      sanitizedTestPhases: Array.isArray(bridgeState.phases) ? bridgeState.phases : [],
      osConnectivityPhases,
      osConnectivityFixtureUpdated,
      hostOsCallbackAttempted,
      hostOsCallbackPassed,
      hostOsUiReached,
      hostOsCallbackTerminal: hostOsConnectivityOnly ? terminal : null,
      hostOsUiEvidence,
      hostOsAirplaneRestoration,
      hostOsScreenshot,
      productionAppStateWasClean,
      sanitizedClientTransportFailure: bridgeState.failure ?? null,
      sanitizedProbeTransportFailure: bridgeState.probeFailure ?? null,
      sanitizedProbeResults: Array.isArray(bridgeState.probes) ? bridgeState.probes : [],
      bridgeBackendAuthProbeForward: bridgeState.backendAuthProbeForward ?? null,
      bridgeBackendAuthProbeForwards: Array.isArray(bridgeState.backendAuthProbeForwards)
        ? bridgeState.backendAuthProbeForwards : [],
      sanitizedTransportEvents: Array.isArray(bridgeState.transportEvents) ? bridgeState.transportEvents : [],
      backendHttpAuditEvents,
      backendHttpAuditValid,
      backendHttpLifecycleEvents,
      backendAuthInvocationEvents,
      backendAuthPipelineEvents,
      hostLoginDiagnosticAttempted,
      hostLoginDiagnostic,
      hostScheduleDiagnosticAttempted: hostLoginDiagnosticOnly && hostLoginDiagnosticAttempted,
      hostScheduleDiagnostic,
      hostScheduleDiagnosticPassed,
      androidFixtureContextDelivered: bridgeState.fixtureContextDeliveredToAndroid === true,
      backendAuthPipelineEvents,
      backendRouteRegistration,
      backendLoginCorrelationVerified,
      backendAuthProbeCorrelationVerified,
      emulatorHttpBridgeProbeVerified,
      emulatorHttpBackendProbeVerified,
      httpServiceProbeResults,
      backendProcessStates,
      backendStartResult,
      backendChildDiagnostic,
      httpEventReceiptReceived: bridgeState.receiptReceived === true,
      uiScreenshots: bridgeState.uiScreenshots ?? [],
      diagnostics,
      terminal,
      sanitizedInstrumentationFailure: terminal?.sanitizedFailure ?? null,
      failurePhase: failure ? failedAtStage : null,
      failureCategory: failure ? failureCategory : null,
      cleanupFailureCategory,
      hostOsSubphase,
      ...failureCategories,
      result,
      runnerExitCode: state === 'COMPLETED' ? 0 : 1,
      cleanup: cleaned,
      secretsOrBodiesPersisted: false,
      rawSubprocessOutputPersisted: false,
      backendChildDiagnostic,
      backendGrantIssuerEnabled: false,
      testOnlyLocalSignerUsed: true,
      backend: 'run-owned local synthetic NestJS + PostgreSQL',
      limitations: hostOsConnectivityOnly
        ? ['Host orchestrated UI automation used the real app and Android OS airplane-mode transition; result is not JUnit and does not prove cold-start across process termination.']
        : productionOsConnectivityOnly
        ? ['OS callback evidence uses the production Application and a real emulator airplane-mode transition; the app does not emit a client correlation UUID, so server evidence is reconciled by run ID, endpoint/status, fixture mutation, and resulting UI data.']
        : hostLoginDiagnosticOnly
        ? ['Host-only synthetic login diagnostic; no Android APK, Retrofit, Room, grant issuance, or offline flow was executed.']
        : [
          'The test uses the production repository and Retrofit API client, but injects a test-only offline context resolver and test-only signed grant. It does not prove Backend grant issuance or Hilt/MainActivity wiring.',
          'Room is closed and reopened within one instrumentation process; this is not a process-kill cold-start test.',
        ],
      recordedAt: new Date().toISOString(),
    };
    const terminalStatus = {
      runId,
      state,
      result,
      runnerExitCode: state === 'COMPLETED' ? 0 : 1,
      phase: failedAtStage,
      failureCategory: failure ? failureCategory : null,
      cleanupFailureCategory,
      failureSubphase: hostOsSubphase,
      primaryFailureCategory: failureCategories.primaryFailureCategory,
      terminalFailureCategory: failureCategories.terminalFailureCategory,
      testMethod: hostLoginDiagnosticOnly ? 'host-only-synthetic-mobile-schedule' : testMethod.split('#')[1],
      failureClass: terminal?.failureClass ?? null,
      sanitizedInstrumentationFailure: terminal?.sanitizedFailure ?? null,
      adbExitCode: terminal?.adbExitCode ?? null,
      instrumentationCode: terminal?.instrumentationCode ?? null,
      tests: terminal?.tests ?? null,
      failures: terminal?.failures ?? null,
      backendChildDiagnostic,
      cleanup: cleaned,
      candidateStable,
      noSensitiveOutputPersisted: true,
    };
    try {
      writePrivate('run-manifest.json', manifest);
      writePrivate('terminal-status.json', terminalStatus);
      writePrivate('runner-terminal.json', {
        runId, state, phase: failedAtStage, failureCategory: terminalStatus.failureCategory,
        terminal, cleanup: cleaned, runManifestPersisted: true,
        noSensitiveOutputPersisted: true, recordedAt: manifest.recordedAt,
      });
    } catch {
      failure = true;
      failureCategory = 'evidence_persistence_failure';
    }
  }
  process.stdout.write(JSON.stringify({
    runId, state: failure ? 'FAILED' : state, stage: failedAtStage,
    failureCategory: failure ? failureCategory : null,
    preflightChecks: preflight.checks,
    evidenceDirectoryReady,
    terminal, cleanup: cleaned,
    diagnostic: failure ? 'Sanitized failure; consult run-owned records.' : undefined,
  }) + '\n');
  if (failure || state === 'FAILED') process.exitCode = 1;
}
