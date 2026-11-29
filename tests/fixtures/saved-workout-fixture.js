export function savedWorkoutDocument(userId = 'alice', sessionId = 's1') {
    return {
        name: `projects/gymm-178fb/databases/(default)/documents/users/${userId}/sesiones_entrenamiento/${sessionId}`,
        updateTime: '2026-11-20T10:00:00.123456Z',
        createTime: '2026-11-19T10:00:00.123456Z',
        fields: {
            nombreEntrenamiento: { stringValue: 'Original workout' },
            routineId: { stringValue: 'routine-original' },
            fecha: { timestampValue: '2026-11-20T10:00:00.123456789Z' },
            pesoUsuario: { doubleValue: 72.5 },
            notas: { stringValue: 'Saved notes' },
            unknown: {
                mapValue: {
                    fields: {
                        integer: { integerValue: '9223372036854775807' },
                        negativeZero: { doubleValue: -0 },
                        nan: { doubleValue: 'NaN' },
                        positiveInfinity: { doubleValue: 'Infinity' },
                        negativeInfinity: { doubleValue: '-Infinity' },
                        bytes: { bytesValue: 'AAE=' },
                        reference: { referenceValue: 'projects/p/databases/(default)/documents/a/b' },
                        timestamp: { timestampValue: '2026-11-20T10:00:00.123456789Z' },
                    },
                },
            },
            ejercicios: {
                arrayValue: {
                    values: [
                        {
                            mapValue: {
                                fields: {
                                    nombreEjercicio: { stringValue: 'Pull up' },
                                    tipoEjercicio: { stringValue: 'strength' },
                                    tipoCarga: { stringValue: 'bodyweight' },
                                    modoEjecucion: { stringValue: 'two_hand' },
                                    objetivoDuracion: { stringValue: '3 min goal' },
                                    duracion: { stringValue: 'legacy 5 km' },
                                    notasEjercicio: { stringValue: 'Original exercise notes' },
                                    unknown: { integerValue: '9007199254740993' },
                                    sets: {
                                        arrayValue: {
                                            values: [
                                                {
                                                    mapValue: {
                                                        fields: {
                                                            peso: { doubleValue: 5 },
                                                            weight: { doubleValue: 5 },
                                                            reps: { integerValue: '8' },
                                                            repeticiones: { integerValue: '8' },
                                                            pesoTotal: { doubleValue: 77.5 },
                                                            tiempoDescanso: { stringValue: '01:30' },
                                                            unknown: { stringValue: 'set unknown' },
                                                        },
                                                    },
                                                },
                                            ],
                                        },
                                    },
                                },
                            },
                        },
                        {
                            mapValue: {
                                fields: {
                                    nombreEjercicio: { stringValue: 'Run' },
                                    tipoEjercicio: { stringValue: 'cardio' },
                                    objetivoDuracion: { stringValue: '20 min goal' },
                                    duration: { stringValue: 'legacy distance' },
                                },
                            },
                        },
                    ],
                },
            },
        },
    };
}
