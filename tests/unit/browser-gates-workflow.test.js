/** @jest-environment node */
import crypto from 'node:crypto';
import fs from 'node:fs';
import vm from 'node:vm';
import { describe, expect, it } from '@jest/globals';

const workflow = fs.readFileSync(new URL('../../.github/workflows/browser-gates.yml', import.meta.url), 'utf8').replace(/\r\n/g, '\n');
const browserStart = workflow.indexOf('    browser:\n');
const liveStart = workflow.indexOf('\n    real-sync-qa:');
const browser = workflow.slice(browserStart, liveStart).trimEnd();
const gateLines = browser.match(/^ {8}if: .+$/gm) || [];
const nativeOnlyExpression = "!(github.event_name == 'workflow_dispatch' && inputs.android_native_qa == true && github.ref == 'refs/heads/codex/android-native-previous-session' && inputs.real_firebase_qa == false && inputs.real_editor_qa == false)";
const guardLine = '        if: ${{ ' + nativeOnlyExpression + ' }}';
const expectedNativeExpression = "github.event_name == 'workflow_dispatch' && inputs.android_native_qa == true && github.ref == 'refs/heads/codex/android-native-previous-session'";
const nativeExpression = workflow.match(/^ {4}android-native-live:\n {8}if: (.+)$/m)?.[1];
const sha256 = source => crypto.createHash('sha256').update(source).digest('hex');
const context = (eventName, ref, native, sync, editor) => ({
    github: { event_name: eventName, ref },
    inputs: { android_native_qa: native, real_firebase_qa: sync, real_editor_qa: editor },
});
const evaluate = (expression, ctx) => {
    if (expression !== nativeOnlyExpression && expression !== expectedNativeExpression) {
        throw new Error('Unexpected workflow expression');
    }
    return vm.runInNewContext(expression, ctx, { timeout: 1000 });
};

// workflow_dispatch boolean inputs are typed booleans with explicit false defaults.
// Evaluate the actual checked-in job expression over canonical event/ref casing,
// not a general GitHub expression interpreter. GitHub string equality ignores case;
// the native-only guard deliberately retains the existing native predicate.
const actualExpression = gateLines[0]?.match(/^ {8}if: \$\{\{ (.+) \}\}$/)?.[1];

describe('Browser Gates native-only dispatch boundary', () => {
    it('adds exactly one explicit native-only gate without changing any browser step, matrix or sandbox', () => {
        expect(browserStart).toBeGreaterThan(0);
        expect(liveStart).toBeGreaterThan(browserStart);
        expect(gateLines).toEqual([guardLine]);
        expect(actualExpression).toBe(nativeOnlyExpression);
        expect(browser.split(guardLine + '\n')).toHaveLength(2);
        expect(sha256(browser.replace(guardLine + '\n', ''))).toBe('a62d866ea25cf5506169892c265b14141c2b4ea1d19b1c84a77df02255316d96');
        expect(browser).not.toContain('continue-on-error');
        expect(browser).not.toContain('secrets.');
    });

    it('preserves triggers, input defaults, exact native authorization, other manual jobs and permissions byte-for-byte', () => {
        expect(sha256(workflow.slice(0, browserStart))).toBe('0aefab0a4513d2cee7c92cfa1b1657863c8f80a25ac995b9071b64f45a54dda1');
        expect(sha256(workflow.slice(liveStart))).toBe('763f9037aaeadee70a346c8b29fd64788c658e0ce3766c3f58e312c524d01220');
        expect(nativeExpression).toBe(expectedNativeExpression);
        const called = fs.readFileSync(new URL('../../.github/workflows/android-live-qa.yml', import.meta.url), 'utf8').replace(/\r\n/g, '\n');
        expect(sha256(called)).toBe('3fec5e2821337176548c00cbc49756101f37cccf1423b56cc301acbd6cfc4ac7');
        expect([...workflow.slice(workflow.indexOf('jobs:\n')).matchAll(/^ {4}([a-z][a-z-]+):$/gm)].map(match => match[1])).toEqual([
            'android-native-live', 'browser', 'real-sync-qa', 'real-editor-qa',
        ]);
    });

    it('rejects any unexpected expression before VM evaluation even if another structural test fails', () => {
        for (const expression of [undefined, 'true', 'github.event_name']) {
            expect(() => evaluate(expression, {})).toThrow('Unexpected workflow expression');
        }
    });

    it('keeps ordinary jobs enabled when dispatch inputs are absent, including the inputs context', () => {
        for (const eventName of ['pull_request', 'push']) {
            for (const inputs of [undefined, {}]) {
                const ctx = { github: { event_name: eventName, ref: 'refs/heads/main' } };
                if (inputs !== undefined) ctx.inputs = inputs;
                expect(evaluate(actualExpression, ctx)).toBe(true);
                expect(evaluate(nativeExpression, ctx)).toBe(false);
            }
        }
        // A normal manual run receives the false defaults pinned in the header.
        const manual = context('workflow_dispatch', 'refs/heads/codex/android-native-previous-session', false, false, false);
        expect(evaluate(actualExpression, manual)).toBe(true);
        expect(evaluate(nativeExpression, manual)).toBe(false);
    });

    it('runs all original browsers except one exact native-only boolean/event/ref combination', () => {
        const events = ['pull_request', 'push', 'workflow_dispatch', 'schedule', 'repository_dispatch'];
        const refs = ['refs/heads/codex/android-native-previous-session', 'refs/heads/main', 'refs/heads/codex/android-native-previous-session-extra', 'refs/tags/codex/android-native-previous-session'];
        let skipped = 0;
        for (const eventName of events) {
            for (const ref of refs) {
                for (const native of [false, true]) {
                    for (const sync of [false, true]) {
                        for (const editor of [false, true]) {
                            const ctx = context(eventName, ref, native, sync, editor);
                            const browserRuns = evaluate(actualExpression, ctx);
                            const nativeRuns = evaluate(nativeExpression, ctx);
                            const nativeOnly = eventName === 'workflow_dispatch' && ref === refs[0] && native && !sync && !editor;
                            expect({ ctx, browserRuns }).toEqual({ ctx, browserRuns: !nativeOnly });
                            expect({ ctx, nativeRuns }).toEqual({ ctx, nativeRuns: eventName === 'workflow_dispatch' && ref === refs[0] && native });
                            if (!browserRuns) {
                                skipped++;
                                expect(nativeRuns).toBe(true);
                            }
                        }
                    }
                }
            }
        }
        expect(skipped).toBe(1);
    });
});
