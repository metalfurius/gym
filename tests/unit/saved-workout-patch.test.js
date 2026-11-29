import { describe, it, expect } from '@jest/globals';
import assert from 'node:assert/strict';
import { applyWorkoutPatch, prepareWorkoutPatch, WorkoutPatchError } from '../../js/utils/saved-workout-patch.js';

const str = value => ({ stringValue: value });
const map = fields => ({ mapValue: { fields } });
const list = values => ({ arrayValue: { values } });
const operationId = 'op_12345678901234567890';
function fixture() {
    return {
        name: 'projects/p/databases/(default)/documents/users/u/sesiones_entrenamiento/raw%2FID',
        createTime: '2020-01-01T00:00:00.123456Z',
        updateTime: '2026-11-27T00:00:00.123456Z',
        fields: {
            sessionId: str('different-legacy-alias'),
            fecha: { timestampValue: '2001-02-03T04:05:06.123456789Z' },
            routineId: str('r'),
            nombreEntrenamiento: str('Old'),
            pesoUsuario: { doubleValue: 75.3 },
            unknown: map(
                JSON.parse('{"__proto__":{"stringValue":"safe"},"constructor":{"integerValue":"9223372036854775807"}}')
            ),
            exotic: list([
                { doubleValue: '-Infinity' },
                { doubleValue: 'NaN' },
                { doubleValue: -0 },
                { bytesValue: 'AA==' },
            ]),
            ejercicios: list([
                map({
                    nombreEjercicio: str('Pull ups'),
                    tipoCarga: str('bodyweight'),
                    modoEjecucion: str('pulley'),
                    objetivoDuracion: str('20 min'),
                    duration: str('legacy ambiguous'),
                    notasEjercicio: str('Before'),
                    unknown: { referenceValue: 'projects/p/databases/(default)/documents/old/ref' },
                    sets: list([
                        map({
                            peso: { doubleValue: 10 },
                            weight: str('10'),
                            reps: { integerValue: '8' },
                            repeticiones: str('8'),
                            pesoTotal: { doubleValue: 85.3 },
                            tiempoDescanso: str('01:30'),
                            unknown: str('keep'),
                        }),
                    ]),
                }),
            ]),
        },
    };
}
const options = changes => ({ ownerId: 'u', sessionId: 'raw%2FID', operationId, changes });
const change = (field, value, extra = {}) => ({ field, value, ...extra });
const setChange = (field, value) => change(field, value, { exerciseIndex: 0, setIndex: 0 });
const exerciseChange = (field, value) => change(field, value, { exerciseIndex: 0 });
const ex = document => document.fields.ejercicios.arrayValue.values[0].mapValue.fields;
const set = document => ex(document).sets.arrayValue.values[0].mapValue.fields;

describe('saved workout raw patch preparation (not yet a backend writer)', () => {
    it('changes only intended raw fields, preserving identities, dates, unknown values and aliases not edited', () => {
        const baseline = fixture();
        const original = fixture();
        const intent = prepareWorkoutPatch(
            baseline,
            options([change('label', 'Corrected'), exerciseChange('exerciseNotes', '  note\n  ')])
        );
        const result = applyWorkoutPatch(baseline, intent, 'u');
        expect(result.status).toBe('ready');
        expect(result.fieldPaths).toEqual(['nombreEntrenamiento', 'ejercicios']);
        expect(result.document.fields.nombreEntrenamiento).toEqual(str('Corrected'));
        expect(ex(result.document).notasEjercicio).toEqual(str('  note\n  '));
        expect(result.document.fields.fecha).toEqual(original.fields.fecha);
        expect(result.document.fields.sessionId).toEqual(original.fields.sessionId);
        assert.deepStrictEqual(result.document.fields.unknown, original.fields.unknown);
        expect(result.document.fields.exotic).toStrictEqual(original.fields.exotic);
        expect(Object.is(result.document.fields.exotic.arrayValue.values[2].doubleValue, -0)).toBe(true);
        expect(set(result.document)).toStrictEqual(set(original));
        expect(result.document.name).toBe(original.name);
        expect(result.document.createTime).toBe(original.createTime);
        assert.deepStrictEqual(baseline, original);
        result.document.fields.unknown.mapValue.fields.constructor.integerValue = '1';
        expect(baseline.fields.unknown.mapValue.fields.constructor.integerValue).toBe('9223372036854775807');
        expect({}.safe).toBeUndefined();
    });

    it('uses signed bodyweight loads and matching capture rounding; synchronizes existing numeric aliases', () => {
        const document = fixture();
        const intent = prepareWorkoutPatch(document, options([setChange('weight', '-12,25'), setChange('reps', '12')]));
        const result = applyWorkoutPatch(document, intent, 'u');
        expect(set(result.document)).toMatchObject({
            peso: { doubleValue: -12.2 },
            weight: { doubleValue: -12.2 },
            reps: { integerValue: '12' },
            repeticiones: { integerValue: '12' },
            pesoTotal: { doubleValue: 63.1 },
        });
        expect(ex(result.document).modoEjecucion).toEqual(str('pulley'));
    });

    it('does not create absent aliases and removes an unverifiable old derived bodyweight total', () => {
        const document = fixture();
        delete set(document).weight;
        document.fields.pesoUsuario = str('malformed legacy bodyweight');
        const result = applyWorkoutPatch(
            document,
            prepareWorkoutPatch(document, options([setChange('weight', '2')])),
            'u'
        );
        expect(set(result.document)).not.toHaveProperty('weight');
        expect(set(result.document)).not.toHaveProperty('pesoTotal');
        expect(result.document.fields.pesoUsuario).toEqual(document.fields.pesoUsuario);
    });

    it.each([true, false])(
        'synchronizes or removes all existing derived total aliases (bodyweight valid=%s)',
        valid => {
            const document = fixture();
            set(document).totalWeight = { doubleValue: 85.3 };
            set(document).total_load = str('85.3');
            set(document).customTotal = { integerValue: '9223372036854775807' };
            if (!valid) document.fields.pesoUsuario = str('malformed legacy bodyweight');
            const intent = prepareWorkoutPatch(document, options([setChange('weight', '-2,5')]));
            const original = intent.baseline;
            const result = applyWorkoutPatch(document, intent, 'u');
            for (const key of ['pesoTotal', 'totalWeight', 'total_load']) {
                if (valid) expect(set(result.document)[key]).toEqual({ doubleValue: 72.8 });
                else expect(set(result.document)).not.toHaveProperty(key);
            }
            expect(set(result.document).customTotal).toEqual(set(original).customTotal);
            expect(set(result.document).unknown).toEqual(set(original).unknown);
            expect(set(document).peso).toEqual({ doubleValue: 10 });
            expect(set(document).totalWeight).toEqual({ doubleValue: 85.3 });
            assert.deepStrictEqual(document, original);
        }
    );

    it('does not invent an absent derived alias, and reads the compatible saved bodyweight alias', () => {
        const document = fixture();
        document.fields.pesoUsuario = { nullValue: null };
        document.fields.userWeight = str('72,5');
        const result = applyWorkoutPatch(
            document,
            prepareWorkoutPatch(document, options([setChange('weight', '-2,5')])),
            'u'
        );
        expect(set(result.document).pesoTotal).toEqual({ doubleValue: 70 });
        expect(set(result.document)).not.toHaveProperty('totalWeight');
        expect(set(result.document)).not.toHaveProperty('total_load');
        expect(result.document.fields.userWeight).toEqual(document.fields.userWeight);
    });

    it.each([
        { tipoCarga: str(' BODYWEIGHT ') },
        { loadType: str(' BodyWeight ') },
        { load_type: str('bodyweight') },
        { tipo_carga: str(' bodyweight ') },
        { tipoCarga: { nullValue: null }, loadType: str('bodyweight') },
    ])('matches the shared bodyweight resolver for legacy representation %#', aliases => {
        const document = fixture();
        delete ex(document).tipoCarga;
        Object.assign(ex(document), aliases);
        set(document).totalWeight = { doubleValue: 85.3 };
        for (const value of ['-2,5', '2']) {
            const result = applyWorkoutPatch(
                document,
                prepareWorkoutPatch(document, options([setChange('weight', value)])),
                'u'
            );
            const total = value === '2' ? 77.3 : 72.8;
            expect(set(result.document).pesoTotal).toEqual({ doubleValue: total });
            expect(set(result.document).totalWeight).toEqual({ doubleValue: total });
            for (const [key, field] of Object.entries(aliases)) expect(ex(result.document)[key]).toEqual(field);
        }
    });

    it.each([str('external'), str(''), { booleanValue: false }, { mapValue: { fields: {} } }])(
        'preserves non-null canonical load precedence %#',
        value => {
            const document = fixture();
            ex(document).tipoCarga = value;
            ex(document).loadType = str('bodyweight');
            expect(() => prepareWorkoutPatch(document, options([setChange('weight', '-2')]))).toThrow(
                WorkoutPatchError
            );
        }
    );

    it('keeps malformed untouched legacy values, and treats duration as explicit measurement seconds', () => {
        const document = fixture();
        set(document).reps = str('old unknown reps');
        ex(document).duracion = str('5km');
        const result = applyWorkoutPatch(
            document,
            prepareWorkoutPatch(document, options([exerciseChange('recordedDurationSeconds', '90')])),
            'u'
        );
        expect(ex(result.document).duracionRegistradaSegundos).toEqual({ integerValue: '90' });
        expect(ex(result.document).objetivoDuracion).toEqual(str('20 min'));
        expect(ex(result.document).duration).toEqual(str('legacy ambiguous'));
        expect(ex(result.document).duracion).toEqual(str('5km'));
        expect(set(result.document).reps).toEqual(str('old unknown reps'));
    });

    it.each([
        setChange('reps', '1.5'),
        setChange('reps', '1,5'),
        setChange('reps', '-1'),
        setChange('reps', '1001'),
        setChange('weight', '1e2'),
        setChange('weight', '3.'),
        setChange('weight', '2.123'),
        setChange('weight', '501'),
        exerciseChange('recordedDurationSeconds', '1.5'),
        exerciseChange('recordedDurationSeconds', '604801'),
        exerciseChange('recordedDurationSeconds', ''),
        change('label', '  '),
        change('label', 'a'.repeat(201)),
    ])('rejects invalid edited values %#', invalid => {
        expect(() => prepareWorkoutPatch(fixture(), options([invalid]))).toThrow(WorkoutPatchError);
    });

    it('rejects negative external loads but recognizes the explicit legacy bodyweight alias', () => {
        const document = fixture();
        ex(document).tipoCarga = str('external');
        expect(() => prepareWorkoutPatch(document, options([setChange('weight', '-1')]))).toThrow(WorkoutPatchError);
        delete ex(document).tipoCarga;
        ex(document).loadType = str('bodyweight');
        expect(prepareWorkoutPatch(document, options([setChange('weight', '-1')]))).toBeTruthy();
    });

    it.each(['fecha', 'sessionId', 'routineId', 'objetivoDuracion', '__proto__'])(
        'rejects protected/unknown path %s',
        field => {
            expect(() => prepareWorkoutPatch(fixture(), options([change(field, 'injected')]))).toThrow('path');
        }
    );

    it.each([
        change('label', 'label', { exerciseIndex: 0 }),
        change('notes', 'n', { setIndex: 0 }),
        change('label', 'l', { arbitrary: true }),
        setChange('weight', '4.0'),
    ])('rejects structural manipulation or a duplicate path %#', invalid => {
        const changes = invalid.field === 'weight' ? [invalid, invalid] : [invalid];
        expect(() => prepareWorkoutPatch(fixture(), options(changes))).toThrow(WorkoutPatchError);
    });

    it('reports the failing field index without mutating its baseline', () => {
        const document = fixture();
        try {
            prepareWorkoutPatch(document, options([change('label', 'valid'), setChange('reps', 'bad')]));
        } catch (error) {
            expect(error).toMatchObject({ index: 1, code: 'number.format' });
        }
        assert.deepStrictEqual(document, fixture());
    });

    it('rejects out-of-range, fractional and missing array indexes', () => {
        for (const index of [-1, 0.5, 1, undefined, '0']) {
            expect(() =>
                prepareWorkoutPatch(fixture(), options([change('weight', '1', { exerciseIndex: index, setIndex: 0 })]))
            ).toThrow('path');
            expect(() =>
                prepareWorkoutPatch(fixture(), options([change('weight', '1', { exerciseIndex: 0, setIndex: index })]))
            ).toThrow('path');
        }
    });

    it('fences a concurrent update, an altered raw baseline and deletion, returning independent conflict data', () => {
        const document = fixture();
        const intent = prepareWorkoutPatch(document, options([change('notes', 'mine')]));
        const remote = fixture();
        remote.updateTime = '2026-11-27T01:00:00Z';
        const conflict = applyWorkoutPatch(remote, intent, 'u');
        expect(conflict.status).toBe('conflict');
        conflict.current.fields.nombreEntrenamiento = str('mutated');
        expect(remote.fields.nombreEntrenamiento).toEqual(str('Old'));
        const inconsistent = fixture();
        inconsistent.fields.extra = str('changed');
        expect(applyWorkoutPatch(inconsistent, intent, 'u').status).toBe('conflict');
        expect(applyWorkoutPatch(null, intent, 'u')).toEqual({ status: 'deleted' });
        expect(() => applyWorkoutPatch(document, intent, 'other')).toThrow('owner');
    });

    it('revalidates a tampered persisted intent before providing any write', () => {
        const document = fixture();
        const intent = prepareWorkoutPatch(document, options([change('notes', 'mine')]));
        intent.changes = [change('fecha', 'tampered')];
        expect(() => applyWorkoutPatch(document, intent, 'u')).toThrow('path');
        intent.changes = [change('notes', 'mine')];
        intent.operationId = 'short';
        expect(() => applyWorkoutPatch(document, intent, 'u')).toThrow('operation');
    });

    it('requires a literal matching raw resource identity and versioned baseline', () => {
        for (const invalid of [
            { ...fixture(), updateTime: '' },
            { ...fixture(), name: fixture().name.replace('raw%2FID', 'raw/ID') },
            { ...fixture(), name: fixture().name.replace('/documents/users', '/documents/else/documents/users') },
        ]) {
            expect(() => prepareWorkoutPatch(invalid, options([change('notes', 'x')]))).toThrow('document');
        }
        expect(() => prepareWorkoutPatch(fixture(), { ...options([change('notes', 'x')]), ownerId: '../u' })).toThrow(
            'identity'
        );
        expect(() => prepareWorkoutPatch(fixture(), options([]))).toThrow('changes');
        expect(() => prepareWorkoutPatch(fixture(), options([change('label', 'Old')]))).toThrow('unchanged');
    });
});
