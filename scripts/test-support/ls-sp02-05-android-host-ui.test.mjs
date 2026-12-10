import test from 'node:test';
import assert from 'node:assert/strict';
import { assertSyntheticInput, centerOf, classifyLoginUi, findUiBounds, findUiNode, hostCallbackTerminal, hostLoginEntrySteps, loginCredentialPresence, loginSubmitUiSignals, parseAllowlistedUiNodes, passwordFieldFocused, separateFailureCategories, signInButton, signInButtonState, syntheticCredentialValidity, syntheticInputArgs, validateHostCallbackPhases } from './ls-sp02-05-android-host-ui.mjs';

test('parses only allowlisted labels and bounds without retaining unknown text', () => {
  const nodes = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Email" class="android.widget.EditText" bounds="[1,2][30,40]" />'
    + '<node text="Synthetic Mobile Room 9B" bounds="[2,3][40,50]" />'
    + '<node text="synthetic-password-should-not-survive" bounds="[0,0][1,1]" />'
    + '</hierarchy>');
  assert.equal(findUiBounds(nodes, 'Email').join(','), '1,2,30,40');
  assert.deepEqual(nodes.map((item) => item.label), ['Email', 'Synthetic Mobile Room 9B']);
  assert.equal(JSON.stringify(nodes).includes('synthetic-password'), false);
  assert.deepEqual(centerOf(findUiBounds(nodes, 'Email')), [15, 21]);
  assert.equal(findUiNode(nodes, { label: 'Synthetic Mobile Room 9B' })?.label, 'Synthetic Mobile Room 9B');
});

test('synthetic credentials are constrained for ADB device input', () => {
  assert.equal(assertSyntheticInput('synthetic.student+test@example.invalid'), true);
  assert.throws(() => assertSyntheticInput('x;cat /data/data'), /synthetic_input/);
  const args = syntheticInputArgs('synthetic.canary@example.invalid');
  assert.deepEqual(args.slice(0, 3), ['shell', 'input', 'text']);
  assert.equal(args[3].length, 'synthetic.canary@example.invalid'.length);
  assert.throws(() => syntheticInputArgs('x;cat /data/data'), /synthetic_input/);
});

test('host login follows email, IME Next, password and IME Done submission in order', () => {
  assert.deepEqual(hostLoginEntrySteps(), ['tap_email','type_email_input','ime_next','type_password_input','ime_done_submit','wait_submit_result']);
  assert.equal(hostLoginEntrySteps().some((step) => step.includes('back')), false);
  assert.equal(JSON.stringify(hostLoginEntrySteps()).includes('synthetic.student'), false);
  const nodes = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node class="android.widget.EditText" text="" bounds="[1,2][20,30]" focused="false" />'
    + '<node class="android.widget.EditText" text="" bounds="[2,3][30,40]" focused="true" />'
    + '</hierarchy>');
  assert.equal(passwordFieldFocused(nodes), true);
  assert.equal(passwordFieldFocused(nodes.slice(0,1)), false);
  const signInNodes = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Iniciar sesión" class="android.widget.Button" clickable="true" bounds="[10,20][90,60]" />'
    + '<node text="synthetic.student@example.invalid" bounds="[1,1][2,2]" />'
    + '</hierarchy>');
  assert.deepEqual(signInButton(signInNodes)?.bounds, [10,20,90,60]);
  assert.equal(JSON.stringify(signInNodes).includes('synthetic.student'), false);
  assert.equal(signInButton(parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Sign in" bounds="[4,5][40,20]" /></hierarchy>'))?.label, 'Sign in');
  assert.equal(signInButton(parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Acceder" bounds="[4,5][40,20]" /></hierarchy>'))?.label, 'Acceder');
  const composeButton = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node class="android.widget.Button" clickable="true" enabled="true" bounds="[0,0][200,60]">'
    + '<node text="Sign in" bounds="[60,20][140,40]" /></node></hierarchy>');
  assert.equal(signInButtonState(composeButton), 'ready');
  assert.deepEqual(signInButton(composeButton)?.bounds, [0,0,200,60]);
  assert.equal(signInButtonState(parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Sign in" class="android.widget.Button" clickable="true" enabled="false" bounds="[0,0][100,40]" /></hierarchy>')), 'disabled');
  assert.equal(signInButtonState(parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Sign in" enabled="true" bounds="[0,0][100,40]" /></hierarchy>')), 'not_clickable');
  const credentialNodes = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node class="android.widget.EditText" text="synthetic@example.invalid" bounds="[0,0][10,10]" />'
    + '<node class="android.widget.EditText" text="synthetic-secret" bounds="[0,10][10,20]" /></hierarchy>');
  assert.deepEqual(loginCredentialPresence(credentialNodes), { emailHasValue: true, passwordHasValue: true });
  assert.equal(JSON.stringify(loginCredentialPresence(credentialNodes)).includes('synthetic'), false);
});

test('host callback terminal never represents JUnit and fails closed on missing phases', () => {
  const phases = ['online_schedule_loaded','network_loss_requested','network_lost','network_restore_requested',
    'system_network_validated','schedule_recovered_in_ui'].map((phase,index)=>({phase,monotonicNs:String(index+1)}));
  assert.equal(validateHostCallbackPhases(phases), true);
  assert.deepEqual(hostCallbackTerminal({phases,junitResult:'NOT_APPLICABLE',uiReached:true,auditVerified:true,screenshotVerified:true,cleanupVerified:true}),
    {mode:'host_orchestrated_os_callback',result:'HOST_OS_CALLBACK_PASS',junit:'NOT_APPLICABLE'});
  assert.equal(hostCallbackTerminal({phases,junitResult:'NOT_APPLICABLE',uiReached:false,auditVerified:true,screenshotVerified:true,cleanupVerified:true}).result,'FAIL');
  assert.equal(hostCallbackTerminal({phases:phases.slice(0,-1),junitResult:'NOT_APPLICABLE',uiReached:true,auditVerified:true,screenshotVerified:true,cleanupVerified:true}).result,'FAIL');
  assert.equal(hostCallbackTerminal({phases,junitResult:'PASS',uiReached:true,auditVerified:true,screenshotVerified:true,cleanupVerified:true}).result,'FAIL');
});

test('synthetic fixture validity exposes booleans only', () => {
  const valid = syntheticCredentialValidity('synthetic.student@example.test', 'synthetic-password-012345');
  assert.deepEqual(valid, { syntheticEmailMatchesClientPattern: true, syntheticPasswordMeetsMinLength: true });
  const invalid = syntheticCredentialValidity('not-an-email', 'short');
  assert.deepEqual(invalid, { syntheticEmailMatchesClientPattern: false, syntheticPasswordMeetsMinLength: false });
  assert.equal(JSON.stringify(valid).includes('synthetic.student'), false);
});

test('post-submit login classification returns safe categories without UI error text', () => {
  const invalidEmail = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Ingresa un correo electrónico válido." bounds="[0,0][1,1]" /></hierarchy>');
  assert.equal(classifyLoginUi(invalidEmail), 'invalid_email');
  assert.equal(JSON.stringify(invalidEmail).includes('Ingresa un correo'), false);
  const shortPassword = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Your password must be at least 12 characters." bounds="[0,0][1,1]" /></hierarchy>');
  assert.equal(classifyLoginUi(shortPassword), 'password_too_short');
  const requestFailure = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Could not sign in. Please try again." bounds="[0,0][1,1]" /></hierarchy>');
  assert.equal(classifyLoginUi(requestFailure), 'request_failure');
  const otherResource = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="untrusted arbitrary UI text" resource-id="com.wokant.luminostudy.dev:id/error_message" bounds="[0,0][1,1]" /></hierarchy>');
  assert.equal(classifyLoginUi(otherResource), 'other_safe_string_resource');
  assert.equal(JSON.stringify(otherResource).includes('untrusted arbitrary'), false);
  const form = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Email" class="android.widget.EditText" bounds="[0,0][1,1]" />'
    + '<node text="Sign in" class="android.widget.Button" enabled="true" clickable="true" bounds="[0,1][1,2]" /></hierarchy>');
  assert.equal(classifyLoginUi(form), 'form_unchanged');
  const institution = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Select your institution" bounds="[0,0][1,1]" /></hierarchy>');
  assert.equal(classifyLoginUi(institution), 'institution');
});

test('post-submit signals distinguish loading from idle without retaining text', () => {
  const loading = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node class="android.widget.ProgressBar" bounds="[0,0][20,20]" />'
    + '<node text="Sign in" class="android.widget.Button" enabled="false" clickable="true" bounds="[0,20][100,60]" />'
    + '<node text="synthetic-private-display" bounds="[0,60][100,80]" /></hierarchy>');
  assert.deepEqual(loginSubmitUiSignals(loading), { loadingVisible: true, signInButtonReadyAfterSubmit: false });
  assert.equal(JSON.stringify(loading).includes('synthetic-private-display'), false);
  const idle = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node class="androidx.compose.material3.CircularProgressIndicator" bounds="[0,0][20,20]" />'
    + '<node text="Sign in" class="android.widget.Button" enabled="true" clickable="true" bounds="[0,20][100,60]" /></hierarchy>');
  assert.deepEqual(loginSubmitUiSignals(idle), { loadingVisible: true, signInButtonReadyAfterSubmit: true });
  const notLoading = parseAllowlistedUiNodes('<?xml version="1.0"?><hierarchy>'
    + '<node text="Sign in" class="android.widget.Button" enabled="true" clickable="true" bounds="[0,0][100,40]" /></hierarchy>');
  assert.deepEqual(loginSubmitUiSignals(notLoading), { loadingVisible: false, signInButtonReadyAfterSubmit: true });
});

test('primary run failure remains distinct from cleanup failure', () => {
  assert.deepEqual(separateFailureCategories('host_login_ui_not_reached', 'owned_resource_cleanup_failed'), {
    primaryFailureCategory: 'host_login_ui_not_reached',
    cleanupFailureCategory: 'owned_resource_cleanup_failed',
    terminalFailureCategory: 'host_login_ui_not_reached',
  });
  assert.throws(() => separateFailureCategories('password-secret', null), /failure_category_invalid/);
});
