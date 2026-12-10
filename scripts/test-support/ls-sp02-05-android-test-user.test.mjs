import test from 'node:test';
import assert from 'node:assert/strict';
import {
  airplaneModeMatchesBaseline,
  airplaneModeRestoreArgs,
  assertOwnerBaseline,
  assertRunUserOwnership,
  assertScopedInstallExistingOnly,
  parseAndroidUsers,
  parseCreatedUserId,
  scopedAdbShellArgs,
  scopedUserIdModeAllowed,
} from './ls-sp02-05-android-test-user.mjs';

test('parses only Android user id and label', () => {
  assert.deepEqual(parseAndroidUsers([
    'Users:',
    '  UserInfo{0:Owner:4c13} running',
    '  UserInfo{12:LS-SP02-05-0123456789abcdef0123456789abcdef:10} disabled',
  ].join('\n')), [
    { id: 0, name: 'Owner' },
    { id: 12, name: 'LS-SP02-05-0123456789abcdef0123456789abcdef' },
  ]);
});

test('requires exact owner-only baseline before creating a run user', () => {
  assert.doesNotThrow(() => assertOwnerBaseline([{ id: 0, name: 'Owner' }], 0));
  assert.throws(() => assertOwnerBaseline([{ id: 0, name: 'Owner' }, { id: 10, name: 'Other' }], 0),
    /android_user_baseline_unexpected/);
  assert.throws(() => assertOwnerBaseline([{ id: 0, name: 'Owner' }], 10),
    /android_user_baseline_unexpected/);
});

test('accepts only a run label and exact user id pair as cleanup ownership', () => {
  const runName = 'LS-SP02-05-0123456789abcdef0123456789abcdef';
  assert.equal(assertRunUserOwnership([{ id: 12, name: runName }], 12, runName), true);
  assert.throws(() => assertRunUserOwnership([{ id: 12, name: runName }], 13, runName),
    /run_user_ownership_unverified/);
  assert.throws(() => assertRunUserOwnership([{ id: 12, name: 'LS-SP02-05-other' }], 12, runName),
    /run_user_ownership_unverified/);
});

test('parses create-user output without accepting user zero', () => {
  assert.equal(parseCreatedUserId('Success: created user id 12'), 12);
  assert.throws(() => parseCreatedUserId('Success: created user id 0'), /created_user_id_unavailable/);
  assert.throws(() => parseCreatedUserId('Success'), /created_user_id_unavailable/);
});

test('allows user zero only for prepared isolated package mode and keeps positive secondary-user mode', () => {
  assert.equal(scopedUserIdModeAllowed(0, true, true), true);
  assert.equal(scopedUserIdModeAllowed(0, false, true), false);
  assert.equal(scopedUserIdModeAllowed(0, true, false), false);
  assert.equal(scopedUserIdModeAllowed(12, false, true), true);
  assert.equal(scopedUserIdModeAllowed(12, true, true), false);
  assert.equal(scopedUserIdModeAllowed(12, false, false), false);
  assert.equal(scopedUserIdModeAllowed(null, false, false), true);
  assert.equal(scopedUserIdModeAllowed(-1, false, true), false);
  assert.equal(scopedUserIdModeAllowed(1.5, false, true), false);
});

test('scopes run-as, instrumentation, and force-stop to the exact user', () => {
  assert.deepEqual(scopedAdbShellArgs(['-s', 'emulator-5554', 'shell', 'run-as', 'pkg', 'cat', 'files/x'], 12),
    ['-s', 'emulator-5554', 'shell', 'run-as', 'pkg', '--user', '12', 'cat', 'files/x']);
  assert.deepEqual(scopedAdbShellArgs(['-s', 'emulator-5554', 'shell', 'am', 'instrument', '-w', 'runner'], 12),
    ['-s', 'emulator-5554', 'shell', 'am', 'instrument', '--user', '12', '-w', 'runner']);
  assert.deepEqual(scopedAdbShellArgs(['-s', 'emulator-5554', 'shell', 'am', 'force-stop', 'pkg'], 12),
    ['-s', 'emulator-5554', 'shell', 'am', 'force-stop', '--user', '12', 'pkg']);
  assert.deepEqual(scopedAdbShellArgs(['-s', 'emulator-5554', 'shell', 'settings', 'get', 'global', 'airplane_mode_on'], 12),
    ['-s', 'emulator-5554', 'shell', 'settings', 'get', 'global', 'airplane_mode_on']);
});

test('rejects unscoped package mutation in a secondary user flow', () => {
  assert.doesNotThrow(() => assertScopedInstallExistingOnly(['pm', 'install-existing', '--user', '12', 'pkg']));
  for (const operation of ['install', 'uninstall', 'clear']) {
    assert.throws(() => assertScopedInstallExistingOnly(['pm', operation, '--user', '12', 'pkg']),
      /secondary_user_wrapper_must_use_install_existing_and_owned_user_cleanup/);
  }
  assert.throws(() => assertScopedInstallExistingOnly(['pm', 'install-existing', 'pkg']),
    /package_install_not_scoped_to_run_user/);
});

test('restores global airplane mode only when its boolean baseline was confirmed', () => {
  assert.equal(airplaneModeRestoreArgs(null, true), null);
  assert.equal(airplaneModeRestoreArgs(false, false), null);
  assert.deepEqual(airplaneModeRestoreArgs(false, true),
    ['shell', 'cmd', 'connectivity', 'airplane-mode', 'disable']);
  assert.deepEqual(airplaneModeRestoreArgs(true, false),
    ['shell', 'cmd', 'connectivity', 'airplane-mode', 'enable']);
  assert.equal(airplaneModeMatchesBaseline(false, '0'), true);
  assert.equal(airplaneModeMatchesBaseline(true, '1'), true);
  assert.equal(airplaneModeMatchesBaseline(null, '0'), false);
  assert.throws(() => airplaneModeRestoreArgs(false, null), /airplane_mode_state_unconfirmed/);
});
