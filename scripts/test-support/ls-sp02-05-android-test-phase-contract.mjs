export const androidTestPhases = Object.freeze([
  'diagnostic_sentinel', 'test_setup', 'test_entered', 'join_api_path_assertion_one', 'join_api_path_assertion_two',
  'instrumentation_arguments_read', 'bridge_port_validated', 'run_id_validated',
  'before_bridge_context', 'after_bridge_context', 'before_bridge_http_probe', 'after_bridge_http_probe',
  'before_backend_http_probe', 'after_backend_http_probe', 'before_login', 'after_login',
  'before_auth_me', 'after_auth_me', 'before_grant_acceptance', 'after_grant_acceptance',
  'before_subjects_200', 'after_subjects_200', 'before_schedule_200', 'after_schedule_200',
  'before_room_reopen', 'after_room_reopen', 'before_subjects_offline_read', 'after_subjects_offline_read',
  'before_schedule_offline_read', 'after_schedule_offline_read', 'before_subjects_reconnect', 'after_subjects_reconnect',
  'before_schedule_reconnect', 'after_schedule_reconnect', 'before_schedule_503',
  'after_schedule_503_ui', 'after_schedule_retry_200',
  'os_run_id_validated', 'os_ports_validated', 'os_api_url_validated',
  'os_context_loaded', 'os_network_validated', 'await_owner_authenticated_subjects',
  'owner_authenticated_subjects_ready',
  'os_schedule_loaded', 'os_network_lost', 'os_network_restored',
  'os_schedule_network_lost', 'os_schedule_network_restored',
  'os_schedule_refreshed', 'os_logout_in_progress',
]);

const phaseSet = new Set(androidTestPhases);

export function sanitizeAndroidTestPhases(value) {
  if (!Array.isArray(value) || value.length > phaseSet.size || new Set(value).size !== value.length
    || value.some((phase) => !phaseSet.has(phase))) {
    throw new Error('Invalid phase list.');
  }
  return value;
}
