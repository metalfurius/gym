import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from '@jest/globals';
import { buildBackupFixtureHtml } from '../../scripts/backup-fixture-html.mjs';

const doc = html => new DOMParser().parseFromString(html, 'text/html');

describe('backup fixture document transformation', () => {
    it('selects local resources structurally across attribute syntax and URL forms', () => {
        const result = doc(buildBackupFixtureHtml('<!doctype html><head>'
            + '<SCRIPT SRC="https://outside.invalid/a.js"></SCRIPT><script src=\'//outside.invalid/b.js\'></script>'
            + '<script src=https://outside.invalid/c.js></script><link HREF=\'https://outside.invalid/a.css\'>'
            + '<script src="/js/app.js"></script><link href="/css/app.css">'
            + '</head><body><p>&lt;script remains ordinary text</p></body>', '', ''));
        expect([...result.querySelectorAll('script[src]')].map(node => node.getAttribute('src'))).toEqual(['/js/app.js']);
        expect([...result.querySelectorAll('link[href]')].map(node => node.getAttribute('href'))).toEqual(['/css/app.css']);
        expect(result.querySelector('p').textContent).toBe('<script remains ordinary text');
    });

    it('preserves real backup controls and places import-map bootstrap before the application module', () => {
        const html = fs.readFileSync(fileURLToPath(new URL('../../index.html', import.meta.url)), 'utf8');
        const result = doc(buildBackupFixtureHtml(html,
            '<script type="importmap">{"imports":{"fixture":"./mock.js"}}</script>',
            '<script id="fixture-controls" type="module">window.fixtureReady=true;</script>'));
        expect(result.querySelector('#backup-prepare')).not.toBeNull();
        expect(result.querySelector('#backup-download')).not.toBeNull();
        expect(result.querySelector('script[type=importmap]').textContent).toContain('"fixture":"./mock.js"');
        const scripts = [...result.querySelectorAll('script')];
        const applicationIndex = scripts.findIndex(node =>
            new URL(node.getAttribute('src') || '', 'http://fixture.invalid/').pathname === '/js/app.js');
        expect(applicationIndex).toBeGreaterThan(-1);
        expect(scripts.indexOf(result.querySelector('script[type=importmap]')))
            .toBeLessThan(applicationIndex);
        expect(result.querySelector('#fixture-controls').parentElement).toBe(result.body);
    });

    it('also selects resources inside templates without removing local inline fixture code', () => {
        const result = doc(buildBackupFixtureHtml('<body><template id="sample">'
            + '<script src="//outside.invalid/hidden.js"></script><script src="./local.js"></script>'
            + '</template><script>window.localValue="https://outside.invalid/text";</script></body>', '', ''));
        expect(result.querySelector('template').content.querySelectorAll('script')).toHaveLength(1);
        expect(result.querySelector('template').content.querySelector('script').getAttribute('src')).toBe('./local.js');
        expect(result.body.querySelector('script').textContent).toContain('window.localValue=');
    });
});
