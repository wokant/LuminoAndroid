const userInfo = /^\s*UserInfo\{(\d+):([^:}]+):/;

export function parseAndroidUsers(output) {
  return output.split(/\r?\n/).flatMap((line) => {
    const match = line.match(userInfo);
    return match ? [{ id: Number(match[1]), name: match[2] }] : [];
  });
}

export function parseCreatedUserId(output) {
  const match = output.match(/\bcreated user id\s+(\d+)\b/i);
  const userId = Number(match?.[1]);
  if (!Number.isInteger(userId) || userId <= 0) throw new Error('created_user_id_unavailable');
  return userId;
}

export function assertOwnerBaseline(users, foregroundUserId) {
  if (foregroundUserId !== 0 || users.length !== 1 || users[0]?.id !== 0) {
    throw new Error('android_user_baseline_unexpected');
  }
}

export function assertRunUserOwnership(users, userId, runUserName) {
  if (!Number.isInteger(userId) || userId <= 0
    || typeof runUserName !== 'string' || !/^LS-SP02-05-[0-9a-f]{32}$/.test(runUserName)) {
    throw new Error('run_user_identity_invalid');
  }
  const matches = users.filter((user) => user.id === userId && user.name === runUserName);
  if (matches.length !== 1) throw new Error('run_user_ownership_unverified');
  return true;
}

export function scopedAdbShellArgs(args, userId) {
  if (!Number.isInteger(userId) || userId <= 0) throw new Error('secondary_user_id_required');
  const command = [...args];
  const runAsIndex = command.findIndex((value, index) => value === 'run-as' && index > 0);
  if (runAsIndex >= 0) {
    if (command[runAsIndex + 2] === '--user') throw new Error('duplicate_run_as_user_scope');
    command.splice(runAsIndex + 2, 0, '--user', String(userId));
    return command;
  }
  const instrumentIndex = command.findIndex((value, index) => value === 'instrument' && index > 0);
  if (instrumentIndex >= 0) {
    if (command[instrumentIndex + 1] === '--user') throw new Error('duplicate_instrument_user_scope');
    command.splice(instrumentIndex + 1, 0, '--user', String(userId));
    return command;
  }
  const forceStopIndex = command.findIndex((value, index) => value === 'force-stop' && index > 0);
  if (forceStopIndex >= 0) {
    if (command[forceStopIndex + 1] === '--user') throw new Error('duplicate_force_stop_user_scope');
    command.splice(forceStopIndex + 1, 0, '--user', String(userId));
    return command;
  }
  return command;
}

export function assertScopedInstallExistingOnly(args) {
  if (args.includes('install') || args.includes('uninstall') || args.includes('clear')) {
    throw new Error('secondary_user_wrapper_must_use_install_existing_and_owned_user_cleanup');
  }
  if (!args.includes('install-existing') || !args.includes('--user')) {
    throw new Error('package_install_not_scoped_to_run_user');
  }
  return true;
}

export function scopedUserIdModeAllowed(userId, isolatedPackageMode, packagesPrepared) {
  if (userId === null) return true;
  if (!Number.isInteger(userId) || !packagesPrepared) return false;
  if (userId === 0) return isolatedPackageMode === true;
  return userId > 0 && isolatedPackageMode !== true;
}

export function airplaneModeRestoreArgs(baseline, current) {
  if (baseline === null || baseline === undefined) return null;
  if (typeof baseline !== 'boolean' || typeof current !== 'boolean') {
    throw new Error('airplane_mode_state_unconfirmed');
  }
  return baseline === current
    ? null
    : ['shell', 'cmd', 'connectivity', 'airplane-mode', baseline ? 'enable' : 'disable'];
}

export function airplaneModeMatchesBaseline(baseline, observed) {
  return typeof baseline === 'boolean' && observed === (baseline ? '1' : '0');
}
