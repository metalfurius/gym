import vm from 'node:vm';
import { describe, expect, it } from '@jest/globals';
import { javascriptLiteral } from '../../scripts/javascript-literal.mjs';

describe('generated browser expression values', () => {
    for (const value of [
        'plain selector',
        '";globalThis.unexpectedCodeExecuted=true;//',
        '</script><script>globalThis.unexpectedCodeExecuted=true</script>',
        'quotes ' + String.fromCharCode(34, 39, 92),
        'template ' + String.fromCharCode(96) + '${globalThis.unexpectedCodeExecuted=true}',
        'controls ' + String.fromCharCode(10, 13, 9, 0, 8),
        'line' + String.fromCharCode(0x2028, 0x2029) + '<>& España ' + String.fromCharCode(0xd800),
    ]) {
        it('retains exact data without creating executable statements: ' + JSON.stringify(value), () => {
            const literal = javascriptLiteral(value), context = {};
            const actual = vm.runInNewContext('globalThis.result = ' + literal + '; result', context);
            expect(actual).toBe(value);
            expect(context.unexpectedCodeExecuted).toBeUndefined();
            expect(literal).not.toMatch(/[<>&\u2028\u2029]/);
            expect(JSON.parse(literal)).toBe(value);
        });
    }
    it('retains nested JSON values independently of browser source construction', () => {
        const value = { text: '</script>' + String.fromCharCode(0x2028), rows: [1.25, true, null, { nested: 'a&b' }] };
        const literal = javascriptLiteral(value);
        const actual = vm.runInNewContext('(' + literal + ')', {});
        expect(JSON.stringify(actual)).toBe(JSON.stringify(value));
        expect(literal).not.toMatch(/[<>&\u2028\u2029]/);
    });
    it('rejects values without a JSON representation', () => {
        expect(() => javascriptLiteral(undefined)).toThrow(TypeError);
        expect(() => javascriptLiteral(1n)).toThrow(TypeError);
    });
});
