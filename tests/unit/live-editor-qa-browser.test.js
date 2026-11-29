/** @jest-environment node */
import { describe, expect, it } from '@jest/globals';
import fs from 'node:fs';
import vm from 'node:vm';
import { JSDOM } from 'jsdom';
import { EditorBrowser, fieldSelector } from '../../scripts/live-editor-qa-browser.mjs';

const html = fs.readFileSync(new URL('../../index.html', import.meta.url), 'utf8');
function fixture() {
    // Real document IDs and MutationObserver, with an explicit fixture render
    // boundary. No Firebase, browser, native keyboard or live read claim here.
    const dom = new JSDOM(html, { runScripts: 'outside-only', url: 'http://127.0.0.1/gym/' });
    const context = dom.getInternalVMContext();
    const browser = new EditorBrowser({ role: 'A', trace: [], signal: AbortSignal.timeout(3000) });
    browser.client = { evaluate: async source => vm.runInContext(source, context) };
    browser.press = async selector => dom.window.document.querySelector(selector).click();
    const status = dom.window.document.querySelector('#daily-hub-snapshot-status');
    status.dataset.cacheState = 'fresh';
    status.dataset.fetchedAt = new Date().toISOString();
    dom.window.document.querySelector('#history-loading').classList.add('hidden');
    dom.window.document.querySelector('#routines-loading').classList.add('hidden');
    return { dom, browser, document: dom.window.document };
}
const tick = () => new Promise(resolve => setTimeout(resolve, 10));

describe('read-only public-render barriers (DOM fixture, not native/live)', () => {
    it('does not accept an already visible fresh snapshot until the requested render mutates it', async () => {
        const f = fixture();
        let release,
            done = false;
        const gate = new Promise(resolve => {
            release = resolve;
        });
        f.document.querySelector('#nav-dashboard').addEventListener('click', async () => {
            await gate;
            f.document.querySelector('#daily-hub-snapshot-status').textContent = 'Rendered from fresh snapshot';
        });
        try {
            const pending = f.browser.settledNavigation('dashboard').then(() => {
                done = true;
            });
            await tick();
            expect(done).toBe(false);
            expect(f.dom.window.__editorQaRender).toBeDefined();
            release();
            await pending;
            expect(done).toBe(true);
            expect(f.dom.window.__editorQaRender).toBeUndefined();
        } finally {
            f.dom.window.close();
        }
    });

    it('waits for a completed history render and cleans up its observer after a failed navigation', async () => {
        const f = fixture();
        try {
            f.document.querySelector('#nav-history').addEventListener('click', () => {
                f.document.querySelector('#history-list').replaceChildren(f.document.createElement('li'));
                f.document.querySelector('#history-loading').classList.add('hidden');
            });
            await f.browser.settledNavigation('history');
            expect(f.dom.window.__editorQaRender).toBeUndefined();
            f.browser.press = async () => {
                throw Error('synthetic-navigation-failure');
            };
            await expect(f.browser.settledNavigation('dashboard')).rejects.toThrow('synthetic-navigation-failure');
            expect(f.dom.window.__editorQaRender).toBeUndefined();
            await expect(f.browser.settledNavigation('untrusted-remote-view')).rejects.toThrow('FIXED_VIEW_REQUIRED');
        } finally {
            f.dom.window.close();
        }
    });

    it('detects a session read delivered by a delayed render instead of falsely declaring a zero-read warm pass', async () => {
        const f = fixture();
        const rows = [];
        for (const [view, target] of [
            ['dashboard', '#daily-hub-snapshot-status'],
            ['history', '#history-list'],
            ['manage-routines', '#routine-list'],
        ]) {
            f.document.querySelector('#nav-' + view).addEventListener('click', async () => {
                await tick();
                if (view === 'history') {
                    rows.unshift({
                        type: 'read',
                        operation: 'history.pageFetch',
                        count: 1,
                        timestamp: new Date().toISOString(),
                    });
                }
                f.document.querySelector(target).textContent = 'New render ' + rows.length;
            });
        }
        f.browser.telemetry = async () => ({
            sessionStartedAt: 'fixture-epoch',
            reads: rows.length,
            writes: 0,
            operations: structuredClone(rows),
        });
        // Use a short polling interval for this local DOM test, keeping the
        // actual observe/press/await/cleanup implementation under test.
        f.browser.waitPage = async expression => {
            const deadline = Date.now() + 1000;
            while (!(await f.browser.client.evaluate(expression))) {
                if (Date.now() > deadline) throw Error('fixture-render-timeout');
                await tick();
            }
        };
        try {
            await expect(f.browser.warmBudget()).rejects.toThrow('WARM_SESSION_QUERY_BUDGET');
            expect(rows.length).toBe(2);
            expect(f.dom.window.__editorQaRender).toBeUndefined();
        } finally {
            f.dom.window.close();
        }
    });

    it('scopes repeated set controls to the intended exercise and set instead of the first matching field', () => {
        expect(fieldSelector({ field: 'weight', exerciseIndex: 2, setIndex: 4 })).toBe(
            '#saved-workout-editor [data-edit-field="weight"][data-exercise-index="2"][data-set-index="4"]'
        );
        expect(fieldSelector({ field: 'notes' })).toBe('#saved-workout-editor [data-edit-field="notes"]');
    });
});
