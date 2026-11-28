/** @jest-environment node */
// Independent wire-oracle fixtures and actual helper AST; no SDK/service run.
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import vm from 'node:vm';
import * as espree from 'espree';
import { describe, expect, it } from '@jest/globals';
import { sessionProofCodec, sealSessionIntent, verifySessionDocument, verifySessionIntentReference,
    inspectSessionDocument, hashSessionProof } from '../../scripts/live-sync-qa-session-proof.mjs';
import { sessionPayloadFixture } from '../fixtures/live-session-payload-proof.mjs';
import { captureFixtures, calendarFixture, canonical, digest, ownsSession, PRIMARY_UID, redactor } from '../../scripts/live-sync-qa-protocol.mjs';
import { QaBrowser } from '../../scripts/live-sync-qa-browser.mjs';
import { createQaArtifacts } from '../../scripts/live-sync-qa-artifacts.mjs';

const options = { ...calendarFixture('2026-12-04T12:00:00.000Z'), runId: 'cf48819b-2ba4-4bf3-aad3-9ab04ece07cc' };
const identity = { project: 'gymm-178fb', ownerId: PRIMARY_UID };
const codec = sessionProofCodec();
const source = fs.readFileSync(new URL('../../scripts/live-sync-qa.mjs', import.meta.url), 'utf8');
const ast = espree.parse(source, { ecmaVersion: 'latest', sourceType: 'module', range: true });
function findNode(predicate) {
    let found;
    const walk = node => {
        if (!node || typeof node !== 'object') return;
        if (predicate(node)) found = node;
        for (const value of Object.values(node)) { if (Array.isArray(value)) value.forEach(walk); else if (value && typeof value === 'object') walk(value); }
    };
    walk(ast); assert(found); return found;
}
function actualFunction(name, context) {
    const found = findNode(node => node.type === 'FunctionDeclaration' && node.id?.name === name);
    const vmAssert = new Proxy(assert, { get(object, key) {
        if (key === 'deepEqual') return (a, b, message) => assert.deepStrictEqual(structuredClone(a), structuredClone(b), message);
        return Reflect.get(object, key);
    } });
    return vm.runInNewContext(`(${source.slice(...found.range)})`, { assert: vmAssert, options, PRIMARY_UID,
        PROJECT: identity.project, canonical, digest, ownsSession, captureFixtures,
        verifySessionDocument, verifySessionIntentReference, inspectSessionDocument, ...context });
}
const actualReplay = context => actualFunction('replayOfflineSessionPair', context);
function contextForReplay(change = null, afterReload = false) {
    const fixtures = [0, 1].map(index => sessionPayloadFixture(index, options));
    const local = { offlineSessionRevision: 7, offlineSessionPair: { queued: fixtures.map(item => item.metadata),
        intentProofs: Object.freeze(fixtures.map(item => item.proof)) } };
    const receiptRows = fixtures.map((item, index) => ({ data: { sessionId: item.row.id, kind: 'create', changed: true, revision: 8 + index } }));
    let reloaded = false, writes = 0;
    const context = { local, signal: AbortSignal.timeout(2000),
        until: async check => { const result = await check(); assert(result); return result; },
        browser: { network: async offline => assert.equal(offline, false), stableEmpty: async () => {}, reload: async () => { reloaded = true; } },
        verifyOwnedSet: async () => ({ all: fixtures.map(item => item.row), own: fixtures.map(item => item.row) }),
        api: { request: async (method, resource) => {
            if (method !== 'GET') writes++;
            assert.equal(method, 'GET');
            const item = fixtures.find(value => resource.endsWith('/' + value.row.id));
            assert(item); if (change && (!afterReload || reloaded)) change(item.raw, item.row, receiptRows);
            return item.raw;
        }, read: async suffix => suffix === 'app_data/session_revision' ? { data: { revision: 9 } }
            : receiptRows[Number(suffix.split('/')[1].at(-1))] } };
    return { context, fixtures, local, writes: () => writes };
}

describe('lossless QA source and raw REST codecs', () => {
    it('compares every leaf against the pre-replay immutable copy, preserving fake tags as user maps', () => {
        const fixture = sessionPayloadFixture(0, options);
        const observed = verifySessionDocument(fixture.proof, fixture.raw, identity);
        expect(observed.dataHash).toBe(fixture.proof.expectedServerHash);
        expect(Object.isFrozen(fixture.proof.payload[1])).toBe(true);
        fixture.entry.descriptor.payload.sessionData.pesoUsuario = 86;
        expect(verifySessionDocument(fixture.proof, fixture.raw, identity).dataHash).toBe(observed.dataHash);
        expect(() => { fixture.proof.expectedServer[1].length = 0; }).toThrow();
        expect(() => sealSessionIntent(fixture.captured, { ...fixture.metadata, sessionPayloadHash: 'f'.repeat(64) }, PRIMARY_UID)).toThrow('PAYLOAD_HASH');
        expect(JSON.stringify(fixture.proof.payload)).toContain('$integer');
    });
    it('retains integer/double distinctions, signed zero, specials, int64 digits and fractional nanoseconds', () => {
        expect(codec.js(-0)).toEqual(codec.raw({ doubleValue: '-0' }));
        expect(codec.js(-0)).not.toEqual(codec.js(0));
        expect(codec.raw({ doubleValue: 0 })).not.toEqual(codec.raw({ integerValue: '0' }));
        for (const [value, wire] of [[NaN, 'NaN'], [Infinity, 'Infinity'], [-Infinity, '-Infinity']]) {
            expect(codec.js(value)).toEqual(codec.raw({ doubleValue: wire }));
        }
        expect(codec.raw({ integerValue: '9007199254740993' })).toEqual(['integer', '9007199254740993']);
        expect(codec.raw({ integerValue: '9007199254740993' })).not.toEqual(codec.raw({ integerValue: '9007199254740992' }));
        expect(codec.js(9007199254740992)[0]).toBe('double');
        expect(codec.timestamp('1969-12-31T23:59:59.999999999Z')).toEqual(['timestamp', '-1', '999999999']);
        expect(codec.timestamp('2026-11-28T01:00:00.123456789+01:00')).toEqual(codec.timestamp('2026-11-28T00:00:00.123456789Z'));
        expect(codec.timestamp('2026-11-28T00:00:00.123456789Z')).not.toEqual(codec.timestamp('2026-11-28T00:00:00.123456788Z'));
        expect(codec.raw({ bytesValue: 'AAH/' })).toEqual(['bytes', '0001ff']);
        expect(codec.raw({ referenceValue: 'projects/p/databases/(default)/documents/a/b' })[0]).toBe('reference');
        expect(codec.raw({ geoPointValue: { latitude: -0, longitude: 1.25 } })[1]).toEqual(codec.js(-0));
    });
    it.each([undefined, 1n, new Date(), { hidden: undefined }])('fails closed on unsupported serialized queue values %p', value => {
        expect(() => codec.js(value)).toThrow('QA_SESSION_PROOF_');
    });
    it.each(['2026-02-29T00:00:00Z', '2026-01-01T00:00:00.1234567890Z', '0000-01-01T00:00:00Z'])('rejects invalid rather than truncating timestamp %s', value => {
        expect(() => codec.timestamp(value)).toThrow('QA_SESSION_PROOF_');
    });
    it('does not discard an id leaf or allow an ambiguous original fecha field', () => {
        const fixture = sessionPayloadFixture(0, options);
        fixture.entry.descriptor.payload.sessionData.id = 'legacy-extra-id';
        const captured = codec.capture(fixture.entry, PRIMARY_UID);
        const metadata = { ...fixture.metadata, sessionPayloadHash: hashSessionProof(captured.payload), sessionExpectedHash: hashSessionProof(captured.expectedServer) };
        const proof = sealSessionIntent(captured, metadata, PRIMARY_UID);
        fixture.raw.fields.id = { stringValue: 'legacy-extra-id' };
        expect(verifySessionDocument(proof, fixture.raw, identity).dataHash).toBe(proof.expectedServerHash);
        delete fixture.raw.fields.id;
        expect(() => verifySessionDocument(proof, fixture.raw, identity)).toThrow('SERVER_DOCUMENT_CHANGED');
        fixture.entry.descriptor.payload.sessionData.fecha = { seconds: 1, nanoseconds: 1 };
        expect(() => codec.capture(fixture.entry, PRIMARY_UID)).toThrow('SERIALIZED_DATE_CONTRACT');
    });
    it('fails closed on source dates exceeding the actual UI millisecond serialization contract', () => {
        const fixture = sessionPayloadFixture(0, options);
        fixture.entry.descriptor.payload.sessionData.fechaIso = '2026-12-11T12:00:01.000000001Z';
        expect(() => codec.capture(fixture.entry, PRIMARY_UID)).toThrow('SERIALIZED_DATE_MILLISECONDS');
        expect(codec.timestamp(fixture.entry.descriptor.payload.sessionData.fechaIso)).toEqual(['timestamp', '1796990401', '000000001']);
    });
    it('serializes the self-contained page reader without depending on the Node realm or a product encoder', () => {
        const fixture = sessionPayloadFixture(0, options);
        const serialized = vm.runInNewContext(`(() => { const entry=JSON.parse(input);
            entry.descriptor.payload.sessionData.ejercicios[0].sets[0].rawVariant.zero=-0;
            entry.descriptor.payload.sessionData.future.leaves[2]=-0;
            return JSON.stringify((${sessionProofCodec.toString()})().capture(entry,owner)); })()`,
        { input: JSON.stringify(fixture.entry), owner: PRIMARY_UID });
        const transported = JSON.parse(serialized);
        expect(sealSessionIntent(transported, fixture.metadata, PRIMARY_UID)).toEqual(fixture.proof);
    });
    it('seals only the actually read durable offline pair and rejects a changed cold descriptor hash', async () => {
        const fixtures = [0, 1].map(index => sessionPayloadFixture(index, options));
        const page = { client: { evaluate: async expression => {
            expect(expression).toContain('state.intents.get(id)');
            return fixtures.map(item => item.captured);
        } }, snapshot: async () => ({ verified: true, staged: 0, unknown: 0, pendingAcks: 0, online: false,
            queue: fixtures.map(item => item.metadata) }) };
        const copies = await QaBrowser.prototype.captureSessionIntents.call(page, ['queue-0', 'queue-1']);
        expect(Object.isFrozen(copies)).toBe(true);
        expect(copies.map(item => item.payloadHash)).toEqual(fixtures.map(item => item.proof.payloadHash));
        fixtures[0].metadata.sessionExpectedHash = 'f'.repeat(64);
        await expect(QaBrowser.prototype.captureSessionIntents.call(page, ['queue-0', 'queue-1'])).rejects.toThrow('EXPECTED_HASH');
    });
});

const strength = raw => raw.fields.ejercicios.arrayValue.values[0].mapValue.fields;
const unknown = raw => raw.fields.future.mapValue.fields;
const mutations = {
    bodyweight: (raw, row) => { raw.fields.pesoUsuario = { integerValue: '86' }; row.data.pesoUsuario = 86; },
    variant: raw => { strength(raw).modoEjecucion.stringValue = 'other-mode'; },
    'unknown-set-leaf': raw => { strength(raw).sets.arrayValue.values[0].mapValue.fields.rawVariant.mapValue.fields.hand.stringValue = 'right'; },
    'cardio-goal': raw => { raw.fields.ejercicios.arrayValue.values[1].mapValue.fields.objetivoDuracion.stringValue = '06:00'; },
    'cardio-duration': raw => { raw.fields.ejercicios.arrayValue.values[1].mapValue.fields.duracionReal.doubleValue = 62.5; },
    timestamp: raw => { raw.fields.fecha.timestampValue = '2026-12-11T12:00:01.000000001Z'; },
    extra: raw => { raw.fields.extra = { stringValue: 'unexpected-private-leaf' }; },
    missing: raw => { delete raw.fields.pesoUsuario; },
    'null-vs-primitive': raw => { raw.fields.pesoUsuario = { stringValue: 'null' }; },
    'nested-array-order': raw => { unknown(raw).leaves.arrayValue.values.reverse(); },
    'nested-null': raw => { unknown(raw).leaves.arrayValue.values[3].mapValue.fields.nested.arrayValue.values[2] = { booleanValue: false }; },
    'signed-zero': raw => { unknown(raw).leaves.arrayValue.values[2] = { doubleValue: 0 }; },
    'integer-vs-double': raw => { unknown(raw).leaves.arrayValue.values[1] = { doubleValue: 0 }; },
    'false-type-tags': raw => { unknown(raw).tags.mapValue.fields.$integer = { integerValue: '9007199254740993' }; },
    'serialized-alias-left-behind': raw => { raw.fields.fechaIso = { stringValue: '2026-12-11T12:00:01.000Z' }; },
};
describe('actual replay helper full-payload oracle regression', () => {
    it('accepts a valid full payload and ordered receipts, then verifies the same expected hashes after reload', async () => {
        const fixture = contextForReplay();
        const result = await actualReplay(fixture.context)();
        expect(result.exactlyOnceAfterReconnectAndReload).toBe(true);
        expect(fixture.writes()).toBe(0);
        expect(result.receipts.map(row => row.expectedServerHash)).toEqual(fixture.fixtures.map(row => row.proof.expectedServerHash));
        expect(result.receipts.every(row => row.expectedServerHash === row.verifiedServerHash)).toBe(true);
    });
    it.each(Object.keys(mutations))('rejects %s drift with perfect IDs/counter/receipts before creating a learned dataHash', async fault => {
        // Only first strength body mutates; all receipts/counter remain valid.
        const fixture = contextForReplay((raw, row) => { if (row.id === 'session-0') mutations[fault](raw, row); });
        let error;
        try { await actualReplay(fixture.context)(); } catch (caught) { error = caught; }
        expect(error?.message).toBe('QA_SESSION_SERVER_DOCUMENT_CHANGED');
        expect(error.message).not.toContain('unexpected-private-leaf');
        expect(fixture.local.offlineSessionPair.records).toBeUndefined();
        expect(fixture.local.offlineSessionPair.replayed).not.toBe(true);
    });
    it.each(['bodyweight', 'variant', 'unknown-set-leaf'])('rechecks %s against the original copy after reload rather than membership/receipts', async fault => {
        const fixture = contextForReplay((raw, row) => { if (row.id === 'session-0') mutations[fault](raw, row); }, true);
        await expect(actualReplay(fixture.context)()).rejects.toThrow('QA_SESSION_SERVER_DOCUMENT_CHANGED');
        expect(fixture.local.offlineSessionPair.replayed).not.toBe(true);
    });
    it('checks server-allocated envelope metadata separately and detects an unexpected rewrite after reload', async () => {
        const fixture = contextForReplay(raw => { raw.updateTime = '2026-11-28T10:00:01.123456Z'; }, true);
        await expect(actualReplay(fixture.context)()).rejects.toThrow('QA_SESSION_SERVER_METADATA_CHANGED');
        const invalid = sessionPayloadFixture(0, options);
        invalid.raw.updateTime = '2026-11-28T09:59:59.123456Z';
        expect(() => verifySessionDocument(invalid.proof, invalid.raw, identity)).toThrow('METADATA_ORDER');
    });
    it('rejects missing original proof before enabling any replay', async () => {
        const fixture = contextForReplay(); let enabled = false;
        fixture.context.browser.network = async () => { enabled = true; };
        delete fixture.local.offlineSessionPair.intentProofs;
        await expect(actualReplay(fixture.context)()).rejects.toThrow('QA_SESSION_ORIGINAL_PROOFS_REQUIRED');
        expect(enabled).toBe(false);
    });
    it.each(['session-id', 'owner', 'metadata', 'receipt-id', 'receipt-date', 'receipt-revision'])('keeps the independent %s guards', async fault => {
        const fixture = contextForReplay((raw, _row, receipts) => {
            if (fault === 'session-id') raw.name += '-wrong';
            if (fault === 'owner') raw.fields.userId = { stringValue: 'other-owner' };
            if (fault === 'metadata') raw.createTime = 'invalid';
            if (fault === 'receipt-id') receipts[0].data.sessionId = 'other-id';
            if (fault === 'receipt-date') receipts[0].data.extraOriginalDate = 'invented-field';
            if (fault === 'receipt-revision') receipts[0].data.revision = 999;
        });
        await expect(actualReplay(fixture.context)()).rejects.toThrow();
    });
});

describe('original expectation stays local and survives the real final writer', () => {
    it('publishes only IDs/hashes to coordination while retaining the frozen complete original locally', async () => {
        const fixtures = [0, 1].map(index => sessionPayloadFixture(index, options));
        const pair = { queued: fixtures.map(item => item.metadata), captureIso: fixtures[0].metadata.sessionFechaIso,
            quickLogIso: fixtures[1].metadata.sessionFechaIso, intentProofs: Object.freeze(fixtures.map(item => item.proof)) };
        const record = {}, local = {}, createdSessions = [];
        const action = await actualFunction('queueOfflineSessionPair', { record, local, createdSessions,
            browser: { queueOfflineSessions: async () => pair },
            api: { sessions: async () => [], read: async suffix => suffix === 'app_data/session_revision' ? { data: { revision: 7 } } : null } })();
        expect(record.originalOfflineIntentProofs).toBe(pair.intentProofs);
        expect(local.offlineSessionPair.intentProofs).toBe(pair.intentProofs);
        expect(action.originalIntentProofs).toEqual(fixtures.map(({ proof }) => ({ queueId: proof.queueId,
            sessionId: proof.sessionId, payloadHash: proof.payloadHash, expectedServerHash: proof.expectedServerHash })));
        const coordinated = JSON.stringify(action);
        for (const leaf of ['"expectedServer":', 'sessionData', 'measured versus goal', 'rawVariant', '9007199254740993']) expect(coordinated).not.toContain(leaf);
        expect(Buffer.byteLength(coordinated)).toBeLessThan(4096);
    });
    it('writes/parses full typed originals through unchanged clean/redactor and retained private descriptors', async () => {
        const fixtures = [0, 1].map(index => sessionPayloadFixture(index, options));
        const originals = Object.freeze(fixtures.map(item => item.proof));
        const directory = path.resolve(os.tmpdir(), `gym-qa-payload-proof-${randomUUID()}`);
        const fake = { email: 'synthetic-proof@example.invalid', password: 'FAKE_OWNED_QA_SECRET', apiKey: 'FAKE_OWNED_QA_API' };
        const clean = redactor(Object.values(fake));
        let artifacts;
        try {
            artifacts = createQaArtifacts({ output: directory, checkoutRoot: path.resolve('.') });
            const writer = findNode(node => node.type === 'Property' && node.key?.name === 'writeResult' && node.value.type === 'ArrowFunctionExpression');
            const write = vm.runInNewContext(`(${source.slice(...writer.value.range)})`, { assert, path, process: { platform: process.platform }, clean,
                record: { runId: options.runId, ownerId: PRIMARY_UID, originalOfflineIntentProofs: originals,
                    diagnostic: `${fake.email} ${fake.password} ${fake.apiKey} Bearer SYNTHETIC_BEARER_ONLY` },
                recordArtifactIntegrity: () => artifacts.verify(), artifacts, coord: null, browser: null,
                phaseResults: Array.from({ length: 60 }), plan: Array.from({ length: 60 }) });
            await write({ status: 'passed', primaryError: null, cleanupErrors: [] });
            artifacts.verify();
            const text = fs.readFileSync(path.join(directory, 'result.json'), 'utf8');
            for (const secret of [...Object.values(fake), 'SYNTHETIC_BEARER_ONLY']) expect(text).not.toContain(secret);
            const parsed = JSON.parse(text);
            expect(parsed.diagnostic).toContain('[redacted]');
            assert.deepStrictEqual(parsed.originalOfflineIntentProofs, originals);
            for (const [index, proof] of parsed.originalOfflineIntentProofs.entries()) {
                const resealed = sealSessionIntent(proof, fixtures[index].metadata, PRIMARY_UID);
                expect(resealed.payloadHash).toBe(originals[index].payloadHash);
                expect(resealed.expectedServerHash).toBe(originals[index].expectedServerHash);
                expect(verifySessionDocument(resealed, fixtures[index].raw, identity).dataHash).toBe(originals[index].expectedServerHash);
            }
        } finally {
            artifacts?.close();
            if (fs.existsSync(directory)) {
                assert.equal(fs.realpathSync.native(directory), directory);
                assert(!fs.lstatSync(directory).isSymbolicLink());
                for (const name of ['result.json', 'trace.json']) fs.unlinkSync(path.join(directory, name));
                fs.rmdirSync(directory);
            }
        }
    });
});
