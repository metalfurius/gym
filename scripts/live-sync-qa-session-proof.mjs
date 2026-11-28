import assert from 'node:assert/strict';
import crypto from 'node:crypto';

// Self-contained so the same QA-only reader can be serialized into the real
// page. It neither imports the SDK/product encoder nor performs I/O/mutations.
export function sessionProofCodec() {
    const fail = code => { throw new Error(`QA_SESSION_PROOF_${code}`); };
    const require = (condition, code) => { if (!condition) fail(code); };
    const plain = value => value && typeof value === 'object' && !Array.isArray(value)
        && (Object.getPrototypeOf(value) === Object.prototype || Object.getPrototypeOf(value) === null);
    const double = value => {
        if (Number.isNaN(value)) return ['double', 'nan'];
        const view = new DataView(new ArrayBuffer(8)); view.setFloat64(0, value, false);
        return ['double', Array.from({ length: 8 }, (_, index) => view.getUint8(index).toString(16).padStart(2, '0')).join('')];
    };
    const integer = value => {
        require(typeof value === 'string' && /^-?\d+$/.test(value), 'INTEGER');
        const number = BigInt(value);
        require(number >= -9223372036854775808n && number <= 9223372036854775807n, 'INTEGER_RANGE');
        return ['integer', number.toString()];
    };
    function timestamp(value) {
        require(typeof value === 'string', 'TIMESTAMP');
        const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:\d{2})$/.exec(value);
        require(match, 'TIMESTAMP');
        const [, y, m, d, h, minute, second, fraction = '', zone] = match;
        const parts = [y, m, d, h, minute, second].map(Number);
        require(parts[0] >= 1 && parts[0] <= 9999 && parts[1] >= 1 && parts[1] <= 12
            && parts[2] >= 1 && parts[2] <= 31 && parts[3] <= 23 && parts[4] <= 59 && parts[5] <= 59, 'TIMESTAMP_RANGE');
        // Date is used only for whole-second Gregorian calendar arithmetic.
        // Fractional digits never pass through Date/Date.parse or milliseconds.
        const whole = new Date(0); whole.setUTCFullYear(parts[0], parts[1] - 1, parts[2]);
        whole.setUTCHours(parts[3], parts[4], parts[5], 0);
        require(whole.getUTCFullYear() === parts[0] && whole.getUTCMonth() === parts[1] - 1
            && whole.getUTCDate() === parts[2], 'TIMESTAMP_DATE');
        let offset = 0;
        if (zone !== 'Z') {
            const hours = Number(zone.slice(1, 3)), minutes = Number(zone.slice(4, 6));
            require(hours <= 23 && minutes <= 59, 'TIMESTAMP_OFFSET');
            offset = (hours * 60 + minutes) * 60 * (zone[0] === '+' ? 1 : -1);
        }
        const seconds = whole.getTime() / 1000 - offset;
        require(seconds >= -62135596800 && seconds <= 253402300799, 'TIMESTAMP_EPOCH_RANGE');
        return ['timestamp', String(seconds), fraction.padEnd(9, '0')];
    }
    function js(value, seen = new Set()) {
        if (value === null) return ['null'];
        if (typeof value === 'string') return ['string', value];
        if (typeof value === 'boolean') return ['boolean', value];
        if (typeof value === 'number') {
            return Number.isSafeInteger(value) && !Object.is(value, -0) ? integer(String(value)) : double(value);
        }
        require(value && typeof value === 'object' && !seen.has(value), 'UNSUPPORTED_OR_CYCLIC_QUEUE_VALUE');
        seen.add(value);
        try {
            require(Object.getOwnPropertySymbols(value).length === 0, 'SYMBOL_QUEUE_KEY');
            const descriptors = Object.getOwnPropertyDescriptors(value);
            if (Array.isArray(value)) {
                require(Object.keys(value).length === value.length && Object.keys(descriptors).length === value.length + 1, 'SPARSE_OR_EXTRA_ARRAY_VALUE');
                const entries = [];
                for (let index = 0; index < value.length; index++) {
                    require(descriptors[index] && Object.hasOwn(descriptors[index], 'value'), 'ARRAY_ACCESSOR');
                    entries.push(js(descriptors[index].value, seen));
                }
                return ['array', entries];
            }
            require(plain(value), 'NON_JSON_QUEUE_OBJECT');
            return ['map', Object.keys(descriptors).sort().map(key => {
                const descriptor = descriptors[key];
                require(descriptor.enumerable && Object.hasOwn(descriptor, 'value'), 'QUEUE_ACCESSOR_OR_HIDDEN_FIELD');
                return [key, js(descriptor.value, seen)];
            })];
        } finally { seen.delete(value); }
    }
    const member = (map, name) => {
        require(Array.isArray(map) && map[0] === 'map' && Array.isArray(map[1]), 'TYPED_MAP');
        return map[1].find(([key]) => key === name)?.[1];
    };
    function expected(payload, ownerId, sessionId) {
        require(member(payload, 'userId')?.[0] === 'string' && member(payload, 'userId')[1] === ownerId, 'OWNER');
        require(member(payload, 'sessionId')?.[0] === 'string' && member(payload, 'sessionId')[1] === sessionId, 'SESSION_ID');
        const data = member(payload, 'sessionData');
        require(data?.[0] === 'map', 'SESSION_DATA');
        require(member(data, 'userId')?.[0] === 'string' && member(data, 'userId')[1] === ownerId, 'DATA_OWNER');
        require(member(data, 'sessionId')?.[0] === 'string' && member(data, 'sessionId')[1] === sessionId, 'DATA_SESSION_ID');
        const date = member(data, 'fechaIso');
        require(date?.[0] === 'string' && !member(data, 'fecha'), 'SERIALIZED_DATE_CONTRACT');
        // The public capture serializer emits Date.toISOString() milliseconds.
        // Do not silently reproduce Date's truncation for unsupported old input.
        require(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/.test(date[1]), 'SERIALIZED_DATE_MILLISECONDS');
        const entries = data[1].filter(([key]) => key !== 'fechaIso').map(([key, value]) => [key, value]);
        entries.push(['fecha', timestamp(date[1])]); entries.sort(([a], [b]) => a < b ? -1 : a > b ? 1 : 0);
        return ['map', entries];
    }
    function capture(entry, requiredOwner) {
        require(entry && ['session.save', 'quicklog.save'].includes(entry.descriptor?.type), 'DESCRIPTOR_TYPE');
        const payload = entry.descriptor.payload, ownerId = entry.ownerId || payload?.userId, sessionId = payload?.sessionId;
        require(ownerId === requiredOwner && typeof sessionId === 'string' && /^[\w-]+$/.test(sessionId), 'IDENTITY');
        require(typeof entry.id === 'string' && entry.id && Number.isFinite(entry.timestamp), 'QUEUE_ID_OR_TIME');
        const tree = js(payload);
        return { schemaVersion: 1, queueId: entry.id, type: entry.descriptor.type, ownerId, sessionId,
            enqueueTime: js(entry.timestamp), payload: tree, expectedServer: expected(tree, ownerId, sessionId) };
    }
    function raw(value) {
        require(plain(value) && Object.keys(value).length === 1, 'REST_VALUE_UNION');
        const key = Object.keys(value)[0], data = value[key];
        switch (key) {
            case 'nullValue': require(data === null || data === 'NULL_VALUE', 'REST_NULL'); return ['null'];
            case 'booleanValue': require(typeof data === 'boolean', 'REST_BOOLEAN'); return ['boolean', data];
            case 'stringValue': require(typeof data === 'string', 'REST_STRING'); return ['string', data];
            case 'integerValue': return integer(data);
            case 'doubleValue': {
                require(typeof data === 'number' || ['-0', 'NaN', 'Infinity', '-Infinity'].includes(data), 'REST_DOUBLE');
                return double(typeof data === 'number' ? data : Number(data));
            }
            case 'timestampValue': return timestamp(data);
            case 'referenceValue': require(typeof data === 'string', 'REST_REFERENCE'); return ['reference', data];
            case 'bytesValue': {
                require(typeof data === 'string' && /^[A-Za-z\d+/_-]*={0,2}$/.test(data), 'REST_BYTES');
                let decoded; try { decoded = atob(data.replace(/-/g, '+').replace(/_/g, '/')); } catch { fail('REST_BYTES'); }
                return ['bytes', Array.from(decoded, char => char.charCodeAt(0).toString(16).padStart(2, '0')).join('')];
            }
            case 'geoPointValue':
                require(plain(data) && Object.keys(data).sort().join(',') === 'latitude,longitude'
                    && Number.isFinite(data.latitude) && Number.isFinite(data.longitude)
                    && Math.abs(data.latitude) <= 90 && Math.abs(data.longitude) <= 180, 'REST_GEOPOINT');
                return ['geopoint', double(data.latitude), double(data.longitude)];
            case 'arrayValue':
                require(plain(data) && Object.keys(data).every(name => name === 'values')
                    && (data.values === undefined || Array.isArray(data.values)), 'REST_ARRAY');
                return ['array', (data.values || []).map(raw)];
            case 'mapValue':
                require(plain(data) && Object.keys(data).every(name => name === 'fields'), 'REST_MAP');
                return fields(data.fields === undefined ? {} : data.fields);
            default: fail('REST_UNSUPPORTED_VALUE');
        }
    }
    function fields(value) {
        require(plain(value), 'REST_FIELDS');
        return ['map', Object.keys(value).sort().map(key => [key, raw(value[key])])];
    }
    return { capture, expected, fields, raw, timestamp, js };
}

const codec = sessionProofCodec();
export const hashSessionProof = value => crypto.createHash('sha256').update(JSON.stringify(value)).digest('hex');
function equal(actual, expected, code) {
    try { assert.deepStrictEqual(actual, expected); }
    catch { throw new Error(code); } // Never include document/private leaf diffs in artifacts/logs.
}
function freeze(value) {
    if (value && typeof value === 'object') { Object.values(value).forEach(freeze); Object.freeze(value); }
    return value;
}
export function sealSessionIntent(captured, metadata, requiredOwner) {
    // The capture is already a JSON-safe typed tree. Copy into this realm while
    // preserving every primitive; do not round-trip raw values through JSON.
    const clone = value => Array.isArray(value) ? Array.from(value, clone)
        : value && typeof value === 'object' ? Object.fromEntries(Object.entries(value).map(([key, item]) => [key, clone(item)])) : value;
    const copy = clone(captured);
    assert.equal(copy.schemaVersion, 1, 'QA_SESSION_PROOF_VERSION');
    assert.equal(copy.ownerId, requiredOwner, 'QA_SESSION_PROOF_OWNER');
    assert.equal(copy.queueId, metadata.id, 'QA_SESSION_PROOF_QUEUE_ID');
    assert.equal(copy.sessionId, metadata.sessionId, 'QA_SESSION_PROOF_SESSION_ID');
    assert.equal(copy.type, metadata.type, 'QA_SESSION_PROOF_DESCRIPTOR_TYPE');
    equal(copy.enqueueTime, codec.js(metadata.timestamp), 'QA_SESSION_PROOF_ENQUEUE_TIME');
    equal(copy.expectedServer, codec.expected(copy.payload, requiredOwner, copy.sessionId), 'QA_SESSION_PROOF_EXPECTED_DERIVATION');
    const payloadHash = hashSessionProof(copy.payload), expectedServerHash = hashSessionProof(copy.expectedServer);
    assert.equal(payloadHash, metadata.sessionPayloadHash, 'QA_SESSION_PROOF_PAYLOAD_HASH');
    assert.equal(expectedServerHash, metadata.sessionExpectedHash, 'QA_SESSION_PROOF_EXPECTED_HASH');
    return freeze({ ...copy, payloadHash, expectedServerHash });
}
export function verifySessionDocument(proof, document, { project, ownerId }) {
    assert(proof && Object.isFrozen(proof), 'QA_SESSION_ORIGINAL_PROOF_REQUIRED');
    assert.equal(proof.ownerId, ownerId, 'QA_SESSION_ORIGINAL_OWNER');
    assert.equal(hashSessionProof(proof.payload), proof.payloadHash, 'QA_SESSION_ORIGINAL_PAYLOAD_CHANGED');
    const expected = codec.expected(proof.payload, ownerId, proof.sessionId);
    equal(proof.expectedServer, expected, 'QA_SESSION_ORIGINAL_EXPECTED_CHANGED');
    assert.equal(hashSessionProof(expected), proof.expectedServerHash, 'QA_SESSION_ORIGINAL_EXPECTED_HASH');
    const observed = inspectSessionDocument(document, proof.sessionId, { project, ownerId });
    equal(observed.fields, expected, 'QA_SESSION_SERVER_DOCUMENT_CHANGED');
    assert.equal(observed.dataHash, proof.expectedServerHash, 'QA_SESSION_SERVER_DOCUMENT_HASH');
    return observed;
}
export function verifySessionIntentReference(proof, metadata, ownerId) {
    assert(proof && Object.isFrozen(proof), 'QA_SESSION_ORIGINAL_PROOF_REQUIRED');
    equal(proof, sealSessionIntent(proof, metadata, ownerId), 'QA_SESSION_ORIGINAL_REFERENCE_CHANGED');
    return proof;
}
export function inspectSessionDocument(document, sessionId, { project, ownerId }) {
    assert(document && Object.keys(document).every(key => ['name', 'fields', 'createTime', 'updateTime'].includes(key)), 'QA_SESSION_REST_ENVELOPE');
    assert.equal(document.name, `projects/${project}/databases/(default)/documents/users/${ownerId}/sesiones_entrenamiento/${sessionId}`, 'QA_SESSION_REST_DOCUMENT_ID');
    const fields = codec.fields(document.fields);
    const metadata = { createTime: codec.timestamp(document.createTime), updateTime: codec.timestamp(document.updateTime) };
    assert(BigInt(metadata.createTime[1]) < BigInt(metadata.updateTime[1])
        || metadata.createTime[1] === metadata.updateTime[1] && metadata.createTime[2] <= metadata.updateTime[2], 'QA_SESSION_REST_METADATA_ORDER');
    return { fields, dataHash: hashSessionProof(fields), metadataHash: hashSessionProof(metadata) };
}
