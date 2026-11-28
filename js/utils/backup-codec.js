// A lossless, JSON-safe encoding of Firestore REST Values. Do not route backups
// through the application's projected/rounded session or routine models.
const VALUE_TYPES = new Set([
    'nullValue', 'booleanValue', 'integerValue', 'doubleValue', 'timestampValue',
    'stringValue', 'bytesValue', 'referenceValue', 'geoPointValue', 'arrayValue', 'mapValue',
]);
const INTEGER = /^-?(?:0|[1-9]\d*)$/;
const DECIMAL = /^-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?$/;
const TIMESTAMP = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?Z$/;

function invalid(path, message) {
    throw new Error(`Invalid backup value at ${path}: ${message}`);
}

function object(value, path) {
    const prototype = value && typeof value === 'object' ? Object.getPrototypeOf(value) : undefined;
    if (!value || typeof value !== 'object' || Array.isArray(value)
        || (prototype !== null && Object.getPrototypeOf(prototype) !== null)) {
        invalid(path, 'expected a plain object');
    }
    return value;
}

function onlyKeys(value, allowed, path) {
    object(value, path);
    if (Object.keys(value).some(key => !allowed.includes(key))) invalid(path, 'unsupported property');
}

function finiteDouble(value, path, decoding, specialValues = false) {
    if (specialValues && ['NaN', 'Infinity', '-Infinity'].includes(value)) return value;
    if (decoding && (typeof value !== 'string' || !DECIMAL.test(value))) {
        invalid(path, 'expected a finite decimal string');
    }
    if (!decoding && typeof value !== 'number' && (typeof value !== 'string' || !DECIMAL.test(value))) {
        invalid(path, 'expected a finite double');
    }
    const number = Number(value);
    if (!Number.isFinite(number)) invalid(path, 'nonfinite numbers are unsupported');
    if (typeof value === 'string' && number === 0 && /[1-9]/.test(value.split(/[eE]/)[0])) {
        invalid(path, 'double underflow would discard a nonzero value');
    }
    return decoding ? number : typeof value === 'string' ? value : Object.is(number, -0) ? '-0' : String(number);
}

function timestamp(value, path) {
    if (typeof value !== 'string' || !TIMESTAMP.test(value) || !Number.isFinite(Date.parse(value))) {
        invalid(path, 'expected a UTC timestamp with at most nine fractional digits');
    }
    const [year, month, day, hour, minute, second] = value.slice(0, 19).split(/[-T:]/).map(Number);
    const leap = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
    const days = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
    if (year < 1 || month < 1 || month > 12 || day < 1 || day > days[month - 1]
        || hour > 23 || minute > 59 || second > 59) invalid(path, 'invalid calendar timestamp');
    return value;
}

function transformFields(fields, path, decoding, depth) {
    object(fields, path);
    return Object.fromEntries(Object.keys(fields).sort().map(key => [
        key, transformValue(fields[key], `${path}[${JSON.stringify(key)}]`, decoding, depth + 1),
    ]));
}

function transformValue(value, path, decoding, depth) {
    if (depth > 100) invalid(path, 'maximum nesting depth exceeded');
    object(value, path);
    const keys = Object.keys(value);
    if (keys.length !== 1 || !VALUE_TYPES.has(keys[0])) invalid(path, 'expected one supported Firestore value type');
    const type = keys[0];
    const raw = value[type];
    let result = raw;
    if (type === 'nullValue') {
        if (raw !== null) invalid(path, 'expected null');
    } else if (type === 'booleanValue') {
        if (typeof raw !== 'boolean') invalid(path, 'expected a boolean');
    } else if (type === 'integerValue') {
        if (typeof raw !== 'string' || !INTEGER.test(raw)
            || BigInt(raw) < -(2n ** 63n) || BigInt(raw) > 2n ** 63n - 1n) {
            invalid(path, 'expected an int64 decimal string');
        }
    } else if (type === 'doubleValue') {
        result = finiteDouble(raw, path, decoding, true);
    } else if (type === 'timestampValue') {
        result = timestamp(raw, path);
    } else if (type === 'stringValue') {
        if (typeof raw !== 'string') invalid(path, 'expected a string');
    } else if (type === 'bytesValue') {
        if (typeof raw !== 'string' || !/^(?:[A-Za-z0-9+/_-]{4})*(?:[A-Za-z0-9+/_-]{2}(?:==)?|[A-Za-z0-9+/_-]{3}=?)?$/.test(raw)) {
            invalid(path, 'expected base64 bytes');
        }
    } else if (type === 'referenceValue') {
        if (typeof raw !== 'string' || !/^projects\/[^/]+\/databases\/[^/]+\/documents\/.+/.test(raw)) {
            invalid(path, 'expected a document reference');
        }
    } else if (type === 'geoPointValue') {
        onlyKeys(raw, ['latitude', 'longitude'], path);
        const latitude = finiteDouble('latitude' in raw ? raw.latitude : (decoding ? '0' : 0), `${path}.latitude`, decoding);
        const longitude = finiteDouble('longitude' in raw ? raw.longitude : (decoding ? '0' : 0), `${path}.longitude`, decoding);
        if (Math.abs(Number(latitude)) > 90 || Math.abs(Number(longitude)) > 180) invalid(path, 'invalid coordinates');
        result = Object.fromEntries([
            ...('latitude' in raw ? [['latitude', latitude]] : []),
            ...('longitude' in raw ? [['longitude', longitude]] : []),
        ]);
    } else if (type === 'arrayValue') {
        onlyKeys(raw, ['values'], path);
        if ('values' in raw && !Array.isArray(raw.values)) invalid(path, 'expected an array');
        result = 'values' in raw ? {
            values: raw.values.map((item, index) => transformValue(item, `${path}[${index}]`, decoding, depth + 1)),
        } : {};
    } else if (type === 'mapValue') {
        onlyKeys(raw, ['fields'], path);
        result = 'fields' in raw ? { fields: transformFields(raw.fields, `${path}.fields`, decoding, depth + 1) } : {};
    }
    return { [type]: result };
}

export function encodeBackupFields(fields, path = '$.fields') {
    return transformFields(fields, path, false, 0);
}

export function decodeBackupFields(fields, path = '$.fields') {
    return transformFields(fields, path, true, 0);
}

export function validateBackupTimestamp(value, path = '$.timestamp') {
    return timestamp(value, path);
}

export function validateEncodedBackupRecord(record, path = '$.record') {
    onlyKeys(record, ['id', 'fields', 'createTime', 'updateTime'], path);
    if (typeof record.id !== 'string' || !record.id || record.id.includes('/') || ['.', '..'].includes(record.id)) {
        invalid(`${path}.id`, 'invalid document identity');
    }
    decodeBackupFields(record.fields, `${path}.fields`);
    if ('createTime' in record) timestamp(record.createTime, `${path}.createTime`);
    if ('updateTime' in record) timestamp(record.updateTime, `${path}.updateTime`);
    return record;
}

export function encodeBackupDocument(document, expectedCollectionPath) {
    object(document, '$.document');
    onlyKeys(document, ['name', 'fields', 'createTime', 'updateTime'], '$.document');
    const prefix = `${expectedCollectionPath}/`;
    if (typeof document.name !== 'string' || !document.name.startsWith(prefix)
        || !document.name.slice(prefix.length) || document.name.slice(prefix.length).includes('/')
        || ['.', '..'].includes(document.name.slice(prefix.length))) {
        invalid('$.document.name', 'document is outside the captured owner and collection');
    }
    const record = {
        id: document.name.slice(prefix.length),
        fields: encodeBackupFields(Object.hasOwn(document, 'fields') ? document.fields : {}),
    };
    if ('createTime' in document) record.createTime = timestamp(document.createTime, '$.document.createTime');
    if ('updateTime' in document) record.updateTime = timestamp(document.updateTime, '$.document.updateTime');
    return record;
}
