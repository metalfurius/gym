import { Timestamp } from '../mocks/firebase-firestore.js';

// Model SDK values without normalizing application field names or numbers.
// This fixture is separate from the app's display projection on purpose.
function sdkValue(value) {
    if ('timestampValue' in value) return Timestamp.fromDate(new Date(value.timestampValue));
    if ('mapValue' in value) return sdkFields(value.mapValue.fields || {});
    if ('arrayValue' in value) return (value.arrayValue.values || []).map(sdkValue);
    if ('integerValue' in value) return Number(value.integerValue);
    if ('doubleValue' in value) return Number(value.doubleValue);
    if ('bytesValue' in value) return { toBase64: () => value.bytesValue };
    if ('referenceValue' in value) return { path: value.referenceValue.split('/documents/')[1] };
    return value.stringValue ?? value.booleanValue ?? null;
}
function sdkFields(fields) {
    return Object.fromEntries(Object.entries(fields).map(([key, value]) => [key, sdkValue(value)]));
}
export function savedWorkoutSdkData(document) {
    return sdkFields(document.fields);
}
