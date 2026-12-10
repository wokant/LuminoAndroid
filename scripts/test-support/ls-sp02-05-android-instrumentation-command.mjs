export function instrumentationComponent(testPackage, runnerClass) {
  if (!/^[a-zA-Z][\w]*(\.[a-zA-Z][\w]*)+$/.test(testPackage)
    || !/^[a-zA-Z][\w]*(\.[a-zA-Z][\w]*)+$/.test(runnerClass)) {
    throw new Error('instrumentation_component_invalid');
  }
  return `${testPackage}/${runnerClass}`;
}

export function buildInstrumentationArgs({ serial, testPackage, runnerClass, testMethod, extras = [] }) {
  if (typeof serial !== 'string' || !/^[A-Za-z0-9._:-]{1,80}$/.test(serial)) {
    throw new Error('instrumentation_serial_invalid');
  }
  if (typeof testMethod !== 'string' || !/^[\w.$#]+$/.test(testMethod)) {
    throw new Error('instrumentation_test_method_invalid');
  }
  if (!Array.isArray(extras) || extras.some((arg) => typeof arg !== 'string'
    || !/^[\w.$:/-]+$/.test(arg))) {
    throw new Error('instrumentation_extra_invalid');
  }
  return [
    '-s', serial, 'shell', 'am', 'instrument', '-w', '-r',
    '-e', 'class', testMethod,
    ...extras,
    instrumentationComponent(testPackage, runnerClass),
  ];
}

export function instrumentationListed(output, component) {
  return typeof output === 'string' && typeof component === 'string'
    && output.split(/\r?\n/).some((line) => line.includes(component));
}
