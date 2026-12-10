export function selectRunMode(args) {
  const hostLoginDiagnosticOnly = args.includes('--host-login-diagnostic-only');
  const hostLoginComparison = args.includes('--host-login-compare');
  const diagnosticCaptureOnly = args.includes('--diagnostic-capture-only');
  const productionOsConnectivityOnly = args.includes('--production-os-connectivity');
  const hostOsConnectivityOnly = args.includes('--host-os-connectivity');
  if ([hostLoginDiagnosticOnly, hostLoginComparison, diagnosticCaptureOnly, productionOsConnectivityOnly, hostOsConnectivityOnly].filter(Boolean).length > 1) {
    throw new TypeError('Select one host login mode.');
  }
  return Object.freeze({
    hostLoginDiagnosticOnly,
    hostLoginComparison,
    diagnosticCaptureOnly,
    productionOsConnectivityOnly,
    hostOsConnectivityOnly,
    hostLoginBeforeInstrumentation: hostLoginDiagnosticOnly || hostLoginComparison,
    runHostBridgeAuthPreflight: !hostLoginDiagnosticOnly
      && (hostLoginComparison || args.includes('--host-bridge-auth-preflight') || args.includes('--preflight-only')),
    useAndroidDevice: !hostLoginDiagnosticOnly,
    useContextBridge: !hostLoginDiagnosticOnly,
    allowInstrumentation: !hostLoginDiagnosticOnly && !hostOsConnectivityOnly && !args.includes('--preflight-only'),
  });
}

export function hostModeEntryPhase(mode) {
  return mode?.hostOsConnectivityOnly === true && mode?.allowInstrumentation === false
    ? 'HOST_OS_CONNECTIVITY_CALLBACK' : null;
}
