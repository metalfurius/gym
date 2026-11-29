import { describe, expect, it } from '@jest/globals';
import { encodeBackupFields, decodeBackupFields, encodeBackupDocument } from '../../js/utils/backup-codec.js';

describe('portable backup typed value fidelity', () => {
    it('preserves REST special doubles and accepted base64 spellings through a JSON file', () => {
        const raw = { nan: { doubleValue: 'NaN' }, positive: { doubleValue: 'Infinity' }, negative: { doubleValue: '-Infinity' },
            bytes: { bytesValue: 'AP8=' }, unpadded: { bytesValue: 'AP8' }, urlSafe: { bytesValue: '_-8=' } };
        const saved = JSON.parse(JSON.stringify(encodeBackupFields(raw)));
        expect(saved).toEqual(raw);
        expect(decodeBackupFields(saved)).toEqual(raw);
        expect(() => encodeBackupFields({ point: { geoPointValue: { latitude: 'NaN' } } })).toThrow('finite');
    });

    it('keeps raw percent and Unicode document IDs without URL decoding', () => {
        const parent = 'projects/test/databases/(default)/documents/users/alice/routines';
        for (const id of ['literal%2Fid', '100%25', '%ZZ', 'rutina-ñ-🏋️']) {
            expect(encodeBackupDocument({ name: `${parent}/${id}`, fields: {} }, parent).id).toBe(id);
        }
    });
    it('retains int64s, timestamp fractions, decimals, aliases, empty values and unknown maps through an ordinary JSON file', () => {
        const raw = JSON.parse(`{
            "fecha": {"timestampValue":"2026-11-20T10:11:12.123456789Z"},
            "peso": {"doubleValue":62.512345678901},
            "legacyWeight": {"stringValue":"62,512345678901"},
            "large": {"integerValue":"9223372036854775807"},
            "empty": {"stringValue":""},
            "nullable": {"nullValue":null},
            "unknown": {"mapValue":{"fields":{"__proto__":{"stringValue":"retained"},"type":{"stringValue":"timestamp"},"enabled":{"booleanValue":false}}}},
            "sets": {"arrayValue":{"values":[{"mapValue":{"fields":{"repeticiones":{"integerValue":"8"},"modoEjecucion":{"stringValue":"pulley"},"tipoCarga":{"stringValue":"bodyweight"}}}}]}},
            "bytes": {"bytesValue":"AP8="},
            "reference": {"referenceValue":"projects/test/databases/(default)/documents/users/alice/routines/r1"},
            "point": {"geoPointValue":{"latitude":48.8566,"longitude":2.3522}},
            "emptyArray": {"arrayValue":{}},
            "emptyMap": {"mapValue":{"fields":{}}}
        }`);
        const saved = JSON.parse(JSON.stringify(encodeBackupFields(raw)));
        // Expected representations are explicit, not produced by the decoder.
        expect(saved.large).toEqual({ integerValue: '9223372036854775807' });
        expect(saved.peso).toEqual({ doubleValue: '62.512345678901' });
        expect(saved.fecha).toEqual({ timestampValue: '2026-11-20T10:11:12.123456789Z' });
        expect(saved.unknown.mapValue.fields.__proto__).toEqual({ stringValue: 'retained' });
        expect(Object.hasOwn(saved, 'missing')).toBe(false);
        expect(saved.nullable).toEqual({ nullValue: null });
        expect(decodeBackupFields(saved)).toEqual(raw);
        expect(Object.prototype.polluted).toBeUndefined();
    });

    it('keeps IEEE negative zero through JSON, including coordinates', () => {
        const stored = JSON.parse(JSON.stringify(encodeBackupFields({
            load: { doubleValue: -0 }, point: { geoPointValue: { latitude: -0, longitude: 0 } },
        })));
        expect(stored.load).toEqual({ doubleValue: '-0' });
        const decoded = decodeBackupFields(stored);
        expect(Object.is(decoded.load.doubleValue, -0)).toBe(true);
        expect(Object.is(decoded.point.geoPointValue.latitude, -0)).toBe(true);
    });

    it('retains supplied finite decimal spellings and rejects underflow instead of silently turning a nonzero load into zero', () => {
        const fields = { load: { doubleValue: '6.2512345678901e+1' }, zero: { doubleValue: '-0.000' } };
        expect(JSON.parse(JSON.stringify(encodeBackupFields(fields)))).toEqual(fields);
        expect(Object.is(decodeBackupFields(fields).zero.doubleValue, -0)).toBe(true);
        expect(() => encodeBackupFields({ load: { doubleValue: '1e-400' } })).toThrow('underflow');
        expect(() => decodeBackupFields({ load: { doubleValue: '1e-400' } })).toThrow('underflow');
    });

    it.each([null, false, 0, ''])('rejects malformed document fields %j rather than exporting an empty record', fields => {
        const collection = 'projects/test/databases/(default)/documents/users/alice/routines';
        expect(() => encodeBackupDocument({ name: `${collection}/r1`, fields }, collection)).toThrow('plain object');
    });

    it.each([
        { doubleValue: NaN }, { doubleValue: Infinity }, { integerValue: '9223372036854775808' },
        { integerValue: 8 }, { booleanValue: 'false' }, { nullValue: 0 },
        { timestampValue: 'invalid' }, { timestampValue: '2026-02-30T12:00:00Z' },
        { timestampValue: '0000-01-01T00:00:00Z' }, { bytesValue: '?' }, { referenceValue: 'routines/r1' },
        { geoPointValue: { latitude: null } }, { geoPointValue: { latitude: 91 } },
        { arrayValue: { values: {} } }, { mapValue: { fields: null } },
        { stringValue: 'x', integerValue: '3' }, { futureValue: {} }, { stringValue: undefined },
    ])('rejects unsupported values with a field path instead of dropping or rounding: %j', value => {
        expect(() => encodeBackupFields({ exercise: { mapValue: { fields: { load: value } } } }))
            .toThrow(/\$\.fields\["exercise"\].*\["load"\]/);
    });

    it('preserves record identity and server metadata and rejects foreign/nested records', () => {
        const collection = 'projects/test/databases/(default)/documents/users/alice/sesiones_entrenamiento';
        const document = {
            name: `${collection}/same-date-2`, fields: { reps: { integerValue: '8' } },
            createTime: '2026-11-20T00:00:00Z', updateTime: '2026-11-20T01:00:00.123456Z',
        };
        expect(encodeBackupDocument(document, collection)).toEqual({
            id: 'same-date-2', fields: { reps: { integerValue: '8' } },
            createTime: '2026-11-20T00:00:00Z', updateTime: '2026-11-20T01:00:00.123456Z',
        });
        expect(() => encodeBackupDocument({ ...document, name: document.name.replace('/alice/', '/bob/') }, collection))
            .toThrow(/outside the captured owner/);
        expect(() => encodeBackupDocument({ ...document, name: `${document.name}/nested/document` }, collection))
            .toThrow(/outside the captured owner/);
    });
});
