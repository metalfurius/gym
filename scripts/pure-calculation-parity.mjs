#!/usr/bin/env node
// The optional Git comparison evaluates immutable baseline source. The normal
// check needs only the committed oracle, so shallow CI checkouts also work.
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import { execFileSync } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { PURE_CALCULATION_CLOCK, pureCalculationCases } from '../tests/fixtures/pure-calculation-cases.js';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const BASELINE = '51302b951f9c16fee0e2faaaf4bee936d5891cd0';
const ORACLE_PATH = path.join(ROOT, 'docs/evidence/pure-calculations-baseline-51302b9.json');
const writeBaseline = process.argv.includes('--write-baseline');
const comparisonIndex = process.argv.indexOf('--baseline');
const comparisonBaseline = comparisonIndex < 0 ? BASELINE : process.argv[comparisonIndex + 1];
assert.match(comparisonBaseline || '', /^[a-f\d]{40}$/, 'A comparison baseline requires its full immutable SHA');
assert.ok(!writeBaseline || comparisonBaseline === BASELINE, 'The original oracle cannot be rewritten from another baseline');
const compareGit = writeBaseline || process.argv.includes('--compare-git-baseline') || comparisonIndex >= 0;
const canonical = value => value.replace(/\r\n/g, '\n');
const hash = value => crypto.createHash('sha256').update(value).digest('hex');
const sourceAtBaseline = file => execFileSync('git', ['show', `${BASELINE}:${file}`], { cwd: ROOT, encoding: 'utf8' });
const sourceAtComparison = file => execFileSync('git', ['show', `${comparisonBaseline}:${file}`], { cwd: ROOT, encoding: 'utf8' });
const guardedSources = ['js/utils/quick-log.js', 'js/i18n.js', 'js/app.js', 'js/modules/session-manager.js',
    'js/utils/offline-manager.js', 'js/utils/durable-outbox.js', 'js/utils/weekly-preferences.js',
    'js/utils/daily-hub-snapshot.js', 'js/utils/session-store.js', 'js/utils/session-mutations.js'];
const constantExports = api => Object.fromEntries(Object.entries(api).filter(([, value]) => typeof value !== 'function'));

function typed(value) {
    if (value instanceof RealDate) return { $date: value.toISOString() };
    if (value && typeof value.toDate === 'function') {
        return { $timestamp: value.toDate().toISOString(), ...Object.fromEntries(Object.entries(value)
            .filter(([, item]) => typeof item !== 'function').map(([key, item]) => [key, typed(item)])) };
    }
    if (Array.isArray(value)) return value.map(typed);
    if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).map(([key, item]) => [key, typed(item)]));
    if (value === undefined) return { $undefined: true };
    return value;
}

const RealDate = Date;
globalThis.Date = class extends RealDate {
    constructor(...args) { super(...(args.length ? args : [PURE_CALCULATION_CLOCK])); }
    static now() { return RealDate.parse(PURE_CALCULATION_CLOCK); }
};

const { setLanguage } = await import(pathToFileURL(path.join(ROOT, 'js/i18n.js')).href);
const candidate = await import(pathToFileURL(path.join(ROOT, 'js/utils/quick-log.js')).href);
let baseline;
if (compareGit) {
    const original = sourceAtComparison('js/utils/quick-log.js');
    const baselineModule = original.replace("'../i18n.js'", JSON.stringify(pathToFileURL(path.join(ROOT, 'js/i18n.js')).href));
    baseline = await import(`data:text/javascript;base64,${Buffer.from(baselineModule).toString('base64')}`);
}
const fixtureHash = hash(canonical(await fs.readFile(path.join(ROOT, 'tests/fixtures/pure-calculation-cases.js'), 'utf8')));
let oracle;
if (writeBaseline) {
    assert.equal(execFileSync('git', ['rev-parse', 'HEAD'], { cwd: ROOT, encoding: 'utf8' }).trim(), BASELINE);
    for (const file of guardedSources) assert.equal(canonical(await fs.readFile(path.join(ROOT, file), 'utf8')), canonical(sourceAtBaseline(file)), `Write oracle before editing ${file}`);
    oracle = { baseline: BASELINE, status: 'unpublished-integration-baseline-not-main', clockIso: PURE_CALCULATION_CLOCK,
        fixtureSha256: fixtureHash, sources: Object.fromEntries(guardedSources.map(file => [file, hash(sourceAtBaseline(file))])),
        exports: Object.keys(baseline).sort(), constants: constantExports(baseline), cases: [] };
} else {
    oracle = JSON.parse(await fs.readFile(ORACLE_PATH, 'utf8'));
    assert.equal(oracle.baseline, BASELINE);
    assert.equal(oracle.fixtureSha256, fixtureHash, 'Fixture inputs changed after the baseline was frozen');
    if (compareGit) for (const file of guardedSources) assert.equal(hash(sourceAtBaseline(file)), oracle.sources[file], file);
}
assert.deepEqual(Object.keys(candidate).sort(), oracle.exports, 'Legacy export names');
assert.deepEqual(constantExports(candidate), oracle.constants, 'Legacy exported constant values');
let checked = 0;
for (const zone of ['UTC', 'Europe/Paris', 'America/Los_Angeles']) {
    process.env.TZ = zone;
    for (const language of ['es', 'en']) {
        setLanguage(language, { persist: false, apply: false });
        const baselineCases = baseline ? new Map(pureCalculationCases(baseline)) : null;
        for (const [name, calculate] of pureCalculationCases(candidate)) {
            const actual = typed(calculate());
            const expected = baselineCases ? typed(baselineCases.get(name)()) : null;
            if (baselineCases) assert.deepEqual(actual, expected, `${zone}/${language}/${name}: immutable Git parity`);
            const digest = hash(JSON.stringify(actual));
            if (writeBaseline) oracle.cases.push({ zone, language, name, outputSha256: digest });
            else {
                assert.equal(digest, oracle.cases.find(record => record.zone === zone && record.language === language && record.name === name)?.outputSha256,
                    `${zone}/${language}/${name}: frozen typed output`);
            }
            checked++;
        }
    }
}
if (writeBaseline) await fs.writeFile(ORACLE_PATH, `${JSON.stringify(oracle, null, 2)}\n`);
const result = { status: 'passed', baseline: BASELINE, comparison: compareGit ? 'immutable Git plus frozen fixture hashes' : 'frozen fixture hashes',
    gitComparisonBaseline: compareGit ? comparisonBaseline : null,
    ...(compareGit ? { gitComparisonSources: Object.fromEntries(guardedSources.map(file => [file, hash(sourceAtComparison(file))])) } : {}),
    exports: oracle.exports.length, typedComparisons: checked, zones: 3, languages: 2, clockIso: PURE_CALCULATION_CLOCK };
if (process.env.PURE_CALCULATION_PARITY_EVIDENCE_PATH) await fs.writeFile(process.env.PURE_CALCULATION_PARITY_EVIDENCE_PATH, `${JSON.stringify(result, null, 2)}\n`);
console.log(JSON.stringify(result));
