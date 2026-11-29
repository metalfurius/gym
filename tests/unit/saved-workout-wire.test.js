import assert from 'node:assert/strict';
import { webcrypto } from 'node:crypto';
import { TextEncoder } from 'node:util';
import { beforeAll, describe, expect, it } from '@jest/globals';
import { savedWorkoutDocument } from '../fixtures/saved-workout-fixture.js';
import {
    createEditPayload,
    decodeEditPayload,
    projectEdit,
    editHash,
    encodeEditDocument,
    isEditReceiptData,
} from '../../js/utils/saved-workout-wire.js';

beforeAll(() => {
    globalThis.TextEncoder = TextEncoder;
    Object.defineProperty(globalThis.crypto, 'subtle', { configurable: true, value: webcrypto.subtle });
});
const options = {
    userId: 'alice',
    sessionId: 's1',
    operationId: 'edit-fixture-operation-0000001',
    changes: [{ field: 'label', value: 'Edited' }],
};
describe('durable saved edit wire', () => {
    it('also preserves a numeric negative-zero weight intent through actual JSON persistence', () => {
        const payload = createEditPayload(savedWorkoutDocument(), {
            ...options,
            changes: [{ field: 'weight', exerciseIndex: 0, setIndex: 0, value: -0 }],
        });
        expect(payload.changes[0].value).toBe('-0');
        const after = projectEdit(JSON.parse(JSON.stringify(payload)));
        expect(
            Object.is(
                after.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values[0].mapValue.fields
                    .peso.doubleValue,
                -0
            )
        ).toBe(true);
    });
    it('survives actual JSON persistence without losing -0, int64, special doubles or timestamps', async () => {
        const raw = savedWorkoutDocument();
        const payload = createEditPayload(raw, options);
        const text = JSON.stringify(payload);
        const restored = decodeEditPayload(JSON.parse(text));
        assert.deepStrictEqual(restored.baseline, raw);
        expect(Object.is(restored.baseline.fields.unknown.mapValue.fields.negativeZero.doubleValue, -0)).toBe(true);
        expect(text).toContain('"doubleValue":"-0"');
        expect(text).toContain('9223372036854775807');
        expect(text).not.toMatch(/getIdToken|Bearer|refreshToken/);
        expect(await editHash(payload)).toBe(await editHash(JSON.parse(text)));
        expect(encodeEditDocument(projectEdit(JSON.parse(text))).fields.unknown).toEqual(
            payload.baseline.fields.unknown
        );
    });
    it.each(['proof', 'version', 'operationId', 'userId', 'baseline'])(
        'revalidates corrupt %s rather than trusting a restored descriptor',
        key => {
            const payload = createEditPayload(savedWorkoutDocument(), options);
            payload[key] =
                key === 'version'
                    ? 2
                    : key === 'proof'
                        ? [{ index: 0, sets: [] }]
                        : key === 'baseline'
                            ? { fields: {} }
                            : 'foreign';
            expect(() => decodeEditPayload(payload)).toThrow();
        }
    );
    it('rejects self dependencies and protected goal/date/mode paths', () => {
        expect(() =>
            createEditPayload(savedWorkoutDocument(), { ...options, predecessorOperationId: options.operationId })
        ).toThrow('operation');
        for (const field of ['fecha', 'routineId', 'objetivoDuracion', 'duracion', 'modoEjecucion']) {
            expect(() =>
                createEditPayload(savedWorkoutDocument(), {
                    ...options,
                    changes: [{ field, exerciseIndex: 0, value: 'changed' }],
                })
            ).toThrow('path');
        }
    });
    it('canonicalizes only ordering for hashes and changes when an immutable intent changes', async () => {
        const payload = createEditPayload(savedWorkoutDocument(), options);
        const reversed = Object.fromEntries(Object.entries(payload).reverse());
        expect(await editHash(payload)).toBe(await editHash(reversed));
        expect(await editHash(payload)).not.toBe(
            await editHash({ ...payload, changes: [{ field: 'label', value: 'Other' }] })
        );
    });
    it('recovery proof requires the exact immutable operation identity and strict receipt shape', () => {
        const receipt = {
            sessionId: 's1',
            operationId: options.operationId,
            kind: 'edit',
            status: 'applied',
            intentHash: 'a'.repeat(64),
            afterHash: 'b'.repeat(64),
            revision: 1,
            baseUpdateTime: '2026-11-20T10:00:00Z',
            predecessorOperationId: null,
            proof: [],
        };
        expect(isEditReceiptData(receipt, 's1', options.operationId)).toBe(true);
        expect(isEditReceiptData(receipt, 's1', `${options.operationId}other`)).toBe(false);
        expect(isEditReceiptData({ ...receipt, sessionId: 's2' }, 's1', options.operationId)).toBe(false);
        expect(isEditReceiptData({ ...receipt, extra: 'forged' }, 's1', options.operationId)).toBe(false);
        expect(isEditReceiptData({ ...receipt, status: 'conflict', afterHash: null }, 's1', options.operationId)).toBe(
            true
        );
    });
});
