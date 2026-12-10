const outcomes = new Set(['accepted', 'rejected', 'transport_failure', 'invalid_arguments', 'unexpected_failure']);
const exceptionClasses = new Set([
  'IOException', 'UnknownHostException', 'SocketTimeoutException', 'ConnectException', 'Exception',
]);
const rejectionCodes = new Set([
  'body_limit', 'run_id_mismatch', 'events_shape/count', 'phases_shape/count',
  'probe_shape', 'transport_shape/count', 'correlation_or_sequence', 'other',
]);

export function parseSanitizedReceiptPublication(output) {
  const prefix = 'INSTRUMENTATION_STATUS: ls_sp02_05_receipt=';
  const line = output.split(/\r?\n/).find((item) => item.startsWith(prefix));
  if (!line) return null;
  try {
    const marker = JSON.parse(line.slice(prefix.length));
    if (!marker || Object.keys(marker).sort().join(',') !== 'exceptionClass,outcome,rejectionCode,status'
      || !outcomes.has(marker.outcome)) return null;
    const status = marker.status === null || Number.isInteger(marker.status) && marker.status >= 100 && marker.status <= 599
      ? marker.status : null;
    const exceptionClass = marker.exceptionClass === null || exceptionClasses.has(marker.exceptionClass)
      ? marker.exceptionClass : null;
    const rejectionCode = marker.rejectionCode === null || rejectionCodes.has(marker.rejectionCode)
      ? marker.rejectionCode : null;
    if (marker.outcome === 'accepted' && status !== 200) return null;
    if (marker.outcome === 'accepted' && rejectionCode !== null) return null;
    if (marker.outcome === 'rejected' && (!Number.isInteger(status) || status < 400 || !rejectionCodes.has(rejectionCode))) return null;
    if (marker.outcome === 'transport_failure' && !exceptionClass) return null;
    if (marker.outcome !== 'rejected' && rejectionCode !== null) return null;
    return { outcome: marker.outcome, status, exceptionClass, rejectionCode };
  } catch {
    return null;
  }
}
