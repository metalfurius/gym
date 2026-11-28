#!/usr/bin/env node
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import path from 'node:path';
import process from 'node:process';

const args = process.argv.slice(2);
const argument = name => args[args.indexOf(name) + 1];
if (!['--baseline', '--candidate', '--output'].every(name => args.includes(name) && argument(name))) {
    throw new Error('Use --baseline BASELINE_JSON --candidate CANDIDATE_JSON --output COMPARISON_JSON');
}
const baselineBytes = await fs.readFile(argument('--baseline'));
const candidateBytes = await fs.readFile(argument('--candidate'));
const baseline = JSON.parse(baselineBytes); const candidate = JSON.parse(candidateBytes);
assert.equal(baseline.status, 'measured-mock'); assert.equal(candidate.status, 'measured-mock');
assert.equal(baseline.source.kind, 'immutable-git-archive');
assert.match(baseline.source.commit, /^[a-f\d]{40}$/);
assert.equal(baseline.clockIso, candidate.clockIso); assert.equal(baseline.transport, candidate.transport);
for (const key of ['measurementHarnessSha256Lf', 'mockFirestoreSha256Lf', 'mockStateSha256Lf']) assert.equal(baseline.source[key], candidate.source[key]);
assert.equal(baseline.scenarios.length, candidate.scenarios.length);
const metric = (labels, label) => {
    const value = labels[label] || {};
    return { requests: value.requests || 0, returnedDocuments: value.returnedDocuments || 0,
        minimumDocumentReads: value.minimumDocumentReads || 0, telemetryReadUnits: value.telemetryReadUnits || 0 };
};
const metrics = ['requests', 'returnedDocuments', 'minimumDocumentReads', 'telemetryReadUnits'];
const compareLabels = (before, after) => Object.fromEntries([...new Set([...Object.keys(before), ...Object.keys(after)])].sort().map(label => {
    const b = metric(before, label); const c = metric(after, label);
    return [label, { baseline: b, candidate: c, delta: Object.fromEntries(metrics.map(key => [key, c[key] - b[key]])) }];
}));
const comparison = { status: 'compared-mock', billingClaim: false,
    baselineSource: baseline.source, candidateSource: candidate.source, clockIso: candidate.clockIso,
    artifactSha256: { baseline: crypto.createHash('sha256').update(baselineBytes).digest('hex'), candidate: crypto.createHash('sha256').update(candidateBytes).digest('hex') },
    notes: ['Minimum read units count a zero-document request as one; they are a synthetic lower-bound counter, not a Firebase bill.',
        'Raw session queries, returned documents, metadata probes and telemetry are reported separately.',
        `Baseline modules come from immutable Git archive ${baseline.source.commit}; current-checkout source is never relabeled as that baseline.`,
        'Raw API counters are the comparison authority; per-label telemetry reconciliation is retained for both sources.'], scenarios: [] };
for (let index = 0; index < baseline.scenarios.length; index++) {
    const b = baseline.scenarios[index]; const c = candidate.scenarios[index];
    assert.deepEqual(b.fixture, c.fixture); assert.deepEqual(b.phases.map(phase => phase.name), c.phases.map(phase => phase.name));
    const freshPhases = ['dashboard-from-history', 'dashboard-from-routines', 'language-and-routine-selection', 'three-overlapping-dashboard-refreshes'];
    for (const phase of c.phases.filter(item => freshPhases.includes(item.name))) {
        assert.equal(metric(phase.labels, 'dashboard.dailyHub').requests, 0);
        assert.equal(metric(phase.labels, 'dashboard.dailyHubLatestWorkout').requests, 0);
    }
    comparison.scenarios.push({ fixture: c.fixture, labels: compareLabels(b.labels, c.labels),
        phases: c.phases.map((phase, phaseIndex) => ({ name: phase.name, labels: compareLabels(b.phases[phaseIndex].labels, phase.labels) })),
        telemetryReconciliation: { baseline: b.telemetryReconciliation, candidate: c.telemetryReconciliation } });
}
const output = path.resolve(argument('--output')); await fs.mkdir(path.dirname(output), { recursive: true });
await fs.writeFile(output, `${JSON.stringify(comparison, null, 2)}\n`);
for (const scenario of comparison.scenarios) {
    const weekly = scenario.labels['dashboard.dailyHub']; const latest = scenario.labels['dashboard.dailyHubLatestWorkout'];
    console.log(`${scenario.fixture.name}: weekly queries ${weekly.baseline.requests} -> ${weekly.candidate.requests}; documents ${weekly.baseline.returnedDocuments} -> ${weekly.candidate.returnedDocuments}; minimum units ${weekly.baseline.minimumDocumentReads} -> ${weekly.candidate.minimumDocumentReads}; latest queries ${latest?.baseline.requests || 0} -> ${latest?.candidate.requests || 0}`);
}
