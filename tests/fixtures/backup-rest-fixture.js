// Synthetic REST documents. No Firebase project/account is contacted by this fixture.
export const typedBackupFields = JSON.parse(`{
    "fecha":{"timestampValue":"2026-11-01T10:11:12.123456789Z"},
    "peso":{"doubleValue":62.512345678901},"negativeZero":{"doubleValue":-0},
    "nan":{"doubleValue":"NaN"},"positiveInfinity":{"doubleValue":"Infinity"},"negativeInfinity":{"doubleValue":"-Infinity"},
    "maxInt":{"integerValue":"9223372036854775807"},"minInt":{"integerValue":"-9223372036854775808"},
    "weight":{"stringValue":"62,512345678901"},"tipoCarga":{"stringValue":"bodyweight"},
    "modoEjecucion":{"stringValue":"pulley"},"bytes":{"bytesValue":"AP8="},
    "reference":{"referenceValue":"projects/backup-fixture/databases/(default)/documents/users/alice/routines/r0"},
    "unknown":{"mapValue":{"fields":{"__proto__":{"stringValue":"retained"},"nil":{"nullValue":null},
        "enabled":{"booleanValue":false},"list":{"arrayValue":{"values":[{"stringValue":"alias"},{"integerValue":"8"}]}}}}}
}`);

export function backupFixtureDocuments(uid, collection, count) {
    return Array.from({ length: count }, (_, index) => ({
        name: `projects/backup-fixture/databases/(default)/documents/users/${uid}/${collection}/${index ? `id-${String(index).padStart(4, '0')}` : 'literal%2F-ñ'}`,
        fields: index ? { fecha: { timestampValue: '2026-11-01T10:11:12.123456789Z' }, index: { integerValue: String(index) } } : typedBackupFields,
        createTime: '2026-11-01T10:11:12.123456789Z', updateTime: '2026-11-01T10:11:12.987654321Z',
    })).sort((a, b) => a.name < b.name ? -1 : a.name > b.name ? 1 : 0);
}
