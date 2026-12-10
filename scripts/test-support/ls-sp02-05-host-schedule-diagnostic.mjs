const timePattern = /^(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d)?$/;
const isoTimePattern = /^1970-01-01T(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d\.000Z$/;
const allowedTypes = new Set(['string', 'number', 'boolean', 'object', 'null']);
const allowedScheduleFields = new Set(['id', 'dayOfWeek', 'startsAt', 'endsAt', 'room', 'classroom', 'teachingAssignment']);

function fieldType(value) {
  return value === null ? 'null' : Array.isArray(value) ? 'array' : typeof value;
}

export function summarizeScheduleResponse({ runId, correlationId, status, body }) {
  if (!/^[a-f0-9]{32}$/.test(runId) || !/^[0-9a-f-]{36}$/i.test(correlationId)
    || !Number.isInteger(status) || status < 100 || status > 599) {
    throw new TypeError('Schedule diagnostic identity or status is invalid.');
  }
  const isArray = Array.isArray(body);
  const first = isArray && body.length > 0 && body[0] && typeof body[0] === 'object' && !Array.isArray(body[0])
    ? body[0] : null;
  const allFields = first ? Object.keys(first).sort() : [];
  const fields = allFields.filter((key) => allowedScheduleFields.has(key));
  const fieldTypes = first ? Object.fromEntries(fields.map((key) => [key, fieldType(first[key])])) : {};
  const startsAt = typeof first?.startsAt === 'string' ? first.startsAt : null;
  const endsAt = typeof first?.endsAt === 'string' ? first.endsAt : null;
  const validTime = (value) => value === null || timePattern.test(value) || isoTimePattern.test(value);
  if (!validTime(startsAt) || !validTime(endsAt)) {
    return {
      runId, correlationId, status, bodyShape: isArray ? 'array' : 'other', rowCount: isArray ? body.length : null,
      firstRowFields: fields, unexpectedFields: allFields.some((key) => !allowedScheduleFields.has(key)), firstRowFieldTypes: Object.fromEntries(
        Object.entries(fieldTypes).filter(([key]) => ['dayOfWeek', 'startsAt', 'endsAt', 'room', 'classroom', 'teachingAssignment'].includes(key)),
      ), timeValuesValid: false, startsAt: null, endsAt: null,
    };
  }
  return {
    runId,
    correlationId,
    status,
    bodyShape: isArray ? 'array' : 'other',
    rowCount: isArray ? body.length : null,
    firstRowFields: fields,
    unexpectedFields: allFields.some((key) => !allowedScheduleFields.has(key)),
    firstRowFieldTypes: Object.fromEntries(
      Object.entries(fieldTypes).filter(([key]) => ['dayOfWeek', 'startsAt', 'endsAt', 'room', 'classroom', 'teachingAssignment'].includes(key)),
    ),
    dayOfWeek: Number.isInteger(first?.dayOfWeek) ? first.dayOfWeek : null,
    startsAt,
    endsAt,
    timeValuesValid: true,
  };
}

export function validateScheduleDiagnostic(summary) {
  return Boolean(summary && /^[a-f0-9]{32}$/.test(summary.runId)
    && /^[0-9a-f-]{36}$/i.test(summary.correlationId)
    && summary.status === 200 && summary.bodyShape === 'array' && summary.rowCount === 1
    && summary.dayOfWeek === 1 && summary.startsAt && summary.endsAt
    && summary.timeValuesValid === true
    && summary.unexpectedFields === false
    && Array.isArray(summary.firstRowFields)
    && summary.firstRowFields.every((field) => allowedScheduleFields.has(field))
    && Object.values(summary.firstRowFieldTypes).every((type) => allowedTypes.has(type) || type === 'array'));
}
