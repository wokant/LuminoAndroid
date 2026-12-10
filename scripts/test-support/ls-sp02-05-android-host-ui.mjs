const allowedText = new Set([
  'Email', 'Correo electrónico', 'Password', 'Contraseña', 'Sign in', 'Iniciar sesión', 'Acceder',
  'Select your institution', 'Selecciona tu institución', 'Student', 'Estudiante',
  'Schedule', 'Horario', 'Synthetic Schedule School', 'Synthetic Mobile Mathematics',
  'Synthetic Mobile Room 9A', 'Synthetic Mobile Room 9B',
]);
const loginErrorCategoryByText = new Map([
  ['Ingresa un correo electrónico válido.', 'invalid_email'],
  ['Enter a valid email address.', 'invalid_email'],
  ['La contraseña debe tener al menos 12 caracteres.', 'password_too_short'],
  ['Your password must be at least 12 characters.', 'password_too_short'],
  ['Revisa el correo y la contraseña ingresados.', 'request_failure'],
  ['Check the email and password you entered.', 'request_failure'],
  ['Las credenciales no son válidas o la cuenta no tiene acceso móvil autorizado.', 'request_failure'],
  ['These credentials are invalid or the account is not authorized for mobile access.', 'request_failure'],
  ['No se pudo completar el inicio de sesión. Inténtalo más tarde.', 'request_failure'],
  ['Sign in could not be completed. Try again later.', 'request_failure'],
  ['No se pudo iniciar sesión. Inténtalo nuevamente.', 'request_failure'],
  ['Could not sign in. Please try again.', 'request_failure'],
  ['La solicitud tardó demasiado. Verifica tu conexión e inténtalo de nuevo.', 'request_failure'],
  ['The request took too long. Check your connection and try again.', 'request_failure'],
  ['No se pudo conectar con Lumino Study. Verifica tu conexión.', 'request_failure'],
  ['Could not connect to Lumino Study. Check your connection.', 'request_failure'],
  ['El servicio devolvió una respuesta que no se pudo validar.', 'request_failure'],
  ['The service returned a response that could not be validated.', 'request_failure'],
  ['Este ambiente no tiene un servicio configurado.', 'request_failure'],
  ['This environment does not have a configured service.', 'request_failure'],
  ['No se pudo completar la solicitud. Inténtalo nuevamente.', 'request_failure'],
  ['The request could not be completed. Please try again.', 'request_failure'],
]);

function attributes(xmlTag) {
  const result = {};
  for (const match of xmlTag.matchAll(/([a-zA-Z][\w:-]*)="([^"<>]{0,2048})"/g)) result[match[1]] = match[2];
  return result;
}

export function parseAllowlistedUiNodes(xml) {
  if (typeof xml !== 'string' || xml.length > 1_000_000 || !xml.startsWith('<?xml')) throw new Error('ui_xml_invalid');
  const roots = [];
  const stack = [];
  for (const match of xml.matchAll(/<\/node\s*>|<node\b[^>]*>/g)) {
    if (match[0].startsWith('</')) { stack.pop(); continue; }
    const attrs = attributes(match[0]);
    const node = { attrs, parent: stack.at(-1) ?? null, children: [] };
    if (node.parent) node.parent.children.push(node); else roots.push(node);
    if (!/\/\s*>$/.test(match[0])) stack.push(node);
  }

  function labelFor(attrs) {
    const text = attrs.text ?? '';
    const description = attrs['content-desc'] ?? '';
    const resourceId = attrs['resource-id'] ?? '';
    return allowedText.has(text) ? text : allowedText.has(description) ? description
      : /password/i.test(resourceId) ? 'Password' : /email/i.test(resourceId) ? 'Email'
        : /sign_in/i.test(resourceId) ? 'Sign in' : /nav_schedule/i.test(resourceId) ? 'Schedule' : null;
  }
  function errorCategoryFor(attrs) {
    return loginErrorCategoryByText.get(attrs.text ?? '')
      ?? loginErrorCategoryByText.get(attrs['content-desc'] ?? '')
      ?? null;
  }
  const rawNodes = [];
  const visit = (node) => { rawNodes.push(node); node.children.forEach(visit); };
  roots.forEach(visit);
  const signInLabels = new Set(['Sign in', 'Iniciar sesión', 'Acceder']);
  const signInTargets = new Map();
  for (const textNode of rawNodes.filter((node) => signInLabels.has(labelFor(node.attrs)))) {
    let target = textNode;
    while (target && target.attrs.clickable !== 'true') target = target.parent;
    signInTargets.set(target ?? textNode, target ? labelFor(textNode.attrs) : null);
  }

  const nodes = [];
  for (const node of rawNodes) {
    const attrs = node.attrs;
    const text = attrs.text ?? '';
    const description = attrs['content-desc'] ?? '';
    const resourceId = attrs['resource-id'] ?? '';
    const label = labelFor(attrs);
    const loginErrorCategory = errorCategoryFor(attrs);
    const loadingIndicator = /(?:ProgressBar|CircularProgressIndicator|ProgressIndicator)/i.test(attrs['class'] ?? '');
    const safeStringResource = (attrs.text ?? attrs['content-desc'] ?? '').length > 0
      && /^com\.wokant\.luminostudy(?:\.dev)?:id\/(?:error|message)[a-z0-9_]*$/i.test(resourceId)
      && loginErrorCategory === null && label === null;
    const editable = attrs['class']?.endsWith('EditText') === true;
    const signInTargetLabel = signInTargets.get(node);
    const signInTarget = signInTargetLabel !== undefined && signInTargetLabel !== null;
    const signInLabelFallback = signInTargets.has(node);
    const allowlisted = editable || label !== null || loginErrorCategory !== null || safeStringResource
      || loadingIndicator || /(?:email|password|sign_in|nav_schedule)$/i.test(resourceId) || signInTarget || signInLabelFallback;
    if (!allowlisted) continue;
    const boundMatch = (attrs.bounds ?? '').match(/^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$/);
    nodes.push({
      label: signInTarget ? signInTargetLabel : label,
      resourceId: /(?:email|password|sign_in|nav_schedule)$/i.test(resourceId) ? resourceId.slice(-80) : null,
      bounds: boundMatch ? boundMatch.slice(1).map(Number) : null,
      editable,
      hasValue: editable && ((attrs.text ?? '').length > 0 || (attrs['content-desc'] ?? '').length > 0),
      focused: editable && attrs.focused === 'true',
      clickable: attrs.clickable === 'true',
      enabled: attrs.enabled === 'true',
      signInTarget,
      loginErrorCategory,
      safeStringResource,
      loadingIndicator,
    });
  }
  return nodes;
}

export function findUiBounds(nodes, label) {
  return nodes.find((node) => node.label === label && node.bounds)?.bounds ?? null;
}

export function findUiNode(nodes, { label, resourceIdSuffix } = {}) {
  return nodes.find((node) => (label && node.label === label)
    || (resourceIdSuffix && node.resourceId?.endsWith(resourceIdSuffix))) ?? null;
}

export function centerOf(bounds) {
  if (!Array.isArray(bounds) || bounds.length !== 4 || bounds.some((value) => !Number.isInteger(value))) return null;
  return [Math.floor((bounds[0] + bounds[2]) / 2), Math.floor((bounds[1] + bounds[3]) / 2)];
}

export function assertSyntheticInput(value) {
  if (typeof value !== 'string' || value.length < 1 || value.length > 120 || !/^[A-Za-z0-9@._+-]+$/.test(value)) {
    throw new Error('synthetic_input_not_safe_for_device_entry');
  }
  return true;
}

export function syntheticInputArgs(value) {
  assertSyntheticInput(value);
  return Object.freeze(['shell', 'input', 'text', value]);
}

export function hostLoginEntrySteps() {
  return Object.freeze(['tap_email', 'type_email_input', 'ime_next', 'type_password_input',
    'ime_done_submit', 'wait_submit_result']);
}

export function signInButton(nodes) {
  const candidates = (Array.isArray(nodes) ? nodes : []).filter((node) =>
    ['Sign in', 'Iniciar sesión', 'Acceder'].includes(node?.label) && node?.bounds);
  return candidates.find((node) => node.signInTarget) ?? candidates.find((node) => node.clickable) ?? candidates[0] ?? null;
}

export function signInButtonState(nodes) {
  const button = signInButton(nodes);
  if (!button) return 'missing';
  if (!button.enabled) return 'disabled';
  if (!button.clickable) return 'not_clickable';
  return 'ready';
}

export function loginCredentialPresence(nodes) {
  const fields = (Array.isArray(nodes) ? nodes : []).filter((node) => node?.editable && node?.bounds);
  return Object.freeze({ emailHasValue: fields[0]?.hasValue === true, passwordHasValue: fields[1]?.hasValue === true });
}

export function syntheticCredentialValidity(email, password) {
  return Object.freeze({
    syntheticEmailMatchesClientPattern: typeof email === 'string' && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim()),
    syntheticPasswordMeetsMinLength: typeof password === 'string' && password.length >= 12,
  });
}

export function classifyLoginUi(nodes) {
  const items = Array.isArray(nodes) ? nodes : [];
  if (items.some((node) => ['Select your institution', 'Selecciona tu institución'].includes(node?.label))) {
    return 'institution';
  }
  for (const category of ['invalid_email', 'password_too_short', 'request_failure']) {
    if (items.some((node) => node?.loginErrorCategory === category)) return category;
  }
  if (items.some((node) => node?.safeStringResource)) return 'other_safe_string_resource';
  return 'form_unchanged';
}

export function loginSubmitUiSignals(nodes) {
  const items = Array.isArray(nodes) ? nodes : [];
  return Object.freeze({
    loadingVisible: items.some((node) => node?.loadingIndicator === true),
    signInButtonReadyAfterSubmit: signInButtonState(items) === 'ready',
  });
}

export function passwordFieldFocused(nodes) {
  const editables = Array.isArray(nodes) ? nodes.filter((node) => node?.editable && node?.bounds) : [];
  return editables.length >= 2 && editables[1].focused === true;
}

export function validateHostCallbackPhases(phases) {
  const expected = ['online_schedule_loaded', 'network_loss_requested', 'network_lost',
    'network_restore_requested', 'system_network_validated', 'schedule_recovered_in_ui'];
  return Array.isArray(phases) && phases.length === expected.length
    && phases.every((item, index) => item?.phase === expected[index] && /^\d+$/.test(item.monotonicNs)
      && (index === 0 || BigInt(item.monotonicNs) > BigInt(phases[index - 1].monotonicNs)));
}

export function separateFailureCategories(primaryFailureCategory, cleanupFailureCategory) {
  const safe = (value) => value === null || value === undefined
    || (typeof value === 'string' && /^[a-z0-9_]{1,80}$/.test(value));
  if (!safe(primaryFailureCategory) || !safe(cleanupFailureCategory)) throw new Error('failure_category_invalid');
  return Object.freeze({
    primaryFailureCategory: primaryFailureCategory ?? null,
    cleanupFailureCategory: cleanupFailureCategory ?? null,
    terminalFailureCategory: primaryFailureCategory ?? cleanupFailureCategory ?? null,
  });
}

export function hostCallbackTerminal({ phases, junitResult, uiReached, auditVerified, screenshotVerified, cleanupVerified }) {
  const pass = validateHostCallbackPhases(phases) && junitResult === 'NOT_APPLICABLE'
    && uiReached === true && auditVerified === true && screenshotVerified === true && cleanupVerified === true;
  return Object.freeze({ mode: 'host_orchestrated_os_callback', result: pass ? 'HOST_OS_CALLBACK_PASS' : 'FAIL', junit: 'NOT_APPLICABLE' });
}
