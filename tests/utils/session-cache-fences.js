import { expect } from '@jest/globals';

// Contract assertions are explicit: a single unresolved session attempt must
// retain all five protected observations, including the raw backup.
export function expectSessionCacheFences(rows, userId = 'A', mutation) {
    const expected = [
        { prefix: 'history:' + userId + ':', exact: false },
        { prefix: 'calendar:' + userId + ':', exact: false },
        { prefix: 'progress:sessions:' + userId, exact: true },
        { prefix: 'daily-hub:' + userId + ':', exact: false },
        { prefix: 'portable-backup:raw:v1:' + userId, exact: true },
    ];
    const order = values => values.sort((a, b) => a.prefix.localeCompare(b.prefix));
    expect(order(rows.map(row => ({ prefix: row.value.prefix, exact: row.value.exact })))).toEqual(order(expected));
    expect(rows.every(row => row.value.pending === true && row.value.kind === 'mutation')).toBe(true);
    expect(new Set(rows.map(row => row.value.barrierId)).size).toBe(1);
    expect(rows[0].value.barrierId).toEqual(expect.any(String));
    if (mutation) for (const row of rows) expect(row.value.mutation).toEqual(mutation);
}
