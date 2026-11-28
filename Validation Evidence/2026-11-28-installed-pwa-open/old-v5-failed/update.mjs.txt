import fs from 'node:fs/promises';
import crypto from 'node:crypto';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { withOwnedPwa, baseline, log } from './owned-pwa.mjs';

const deploymentSha = process.argv[2];
assert(/^[a-f0-9]{40}$/.test(deploymentSha || ''), 'Exact deployed merge SHA required');
const sourceSha = 'e55e111066cc9614201a880833390ac370d518a0';
const git = args => execFileSync('git', args, { cwd: 'C:/tmp/gym-roadmap-02', encoding: 'utf8' }).trim();
assert.equal(git(['rev-parse', deploymentSha + '^{tree}']), '2d9d47f3322c0eb70c3ae522ae28d064599c3560');
const expectedRelease = JSON.parse(git(['show', sourceSha + ':release.json']));
// The real production verifier used a browser to handle Cloudflare's challenge.
// Require that complete canonical result before touching the retained profile.
const publicationPath = 'C:/tmp/gym-sync-production-affa033-2026-11-28/evidence/production-release-smoke.json';
const publicationBytes = await fs.readFile(publicationPath);
const publication = JSON.parse(publicationBytes);
assert.equal(publication.status, 'passed');
assert.equal(publication.targetSha, deploymentSha);
assert.equal(publication.controlSha, deploymentSha);
assert.equal(publication.canonical.requiredConsecutiveSweeps, 2);
assert.equal(publication.canonical.sweeps.at(-1).consecutiveSuccesses, 2);
assert(publication.canonical.sweeps.slice(-2).every(sweep => sweep.status === 'passed'));
assert.deepEqual(publication.canonical.releaseMetadata, expectedRelease,
    'Verified canonical publication must precede opening the retained client');
const oldProofPath = 'C:/tmp/gym-pwa-installed-v5-readback-2026-11-28-attempt5.json';
const oldProofBytes = await fs.readFile(oldProofPath);
const oldProof = JSON.parse(oldProofBytes);
assert.equal(oldProof.status, 'passed');
const valuesExpression = `(${JSON.stringify(baseline.values)}).map(({name})=>({name,value:document.querySelector('[name="'+name+'"]')?.value??null}))`;
const openPreservedCapture = async ctx => {
    const state = await ctx.snapshot();
    if (!state.sessionVisible) await ctx.click('#resume-session-btn');
    await ctx.wait(`(()=>{if(document.getElementById('session-view').classList.contains('hidden'))return null;return ${valuesExpression}})()`,
        values => JSON.stringify(values) === JSON.stringify(baseline.values), 'exact-preserved-workout-controls');
    return ctx.formValues();
};
await withOwnedPwa('C:/tmp/gym-pwa-v5-to-v6/update-result.json', async ctx => {
    const { record } = ctx;
    Object.assign(record, { sourceSha, deploymentSha, expectedRevision: 'v2.8.6',
        publicationProof: { path: publicationPath, sha256: crypto.createHash('sha256').update(publicationBytes).digest('hex') },
        oldReadback: { path: oldProofPath, sha256: crypto.createHash('sha256').update(oldProofBytes).digest('hex'),
            observedAt: oldProof.completedAt, revision: oldProof.readback.revisionMeta } });
    record.before = await ctx.snapshot();
    assert.equal(record.before.standalone, true);
    assert(['v2.8.5', 'v2.8.6'].includes(record.before.revision));
    const beforeDraft = record.before.ownedDraft || record.before.legacyDraft;
    assert.equal(beforeDraft.routineId, baseline.routineId);
    assert.deepEqual(beforeDraft.data, baseline.draft.data);
    record.valuesBefore = await openPreservedCapture(ctx);
    log('retained-installed-workout-verified');
    await ctx.network(false);
    const afterReconnect = await ctx.snapshot();
    if (afterReconnect.revision === 'v2.8.5') {
        record.activation = 'normal public in-app update button';
        await ctx.click('#force-update-btn');
    } else {
        record.activation = 'normal application startup/reconnect; updated before first update-button action';
    }
    log('waiting-for-v6-active-controller');
    record.after = await ctx.wait(ctx.snapshotExpression, state => state.revision === 'v2.8.6'
        && state.footer === 'v2.8.6' && state.ready === 'complete' && state.controllerIsActive
        && state.activeState === 'activated' && !state.installing && !state.waiting
        && state.cacheNames.includes('gym-tracker-v2.8.6') && !state.cacheNames.includes('gym-tracker-v2.8.5'),
    'updated-installed-client');
    assert.equal(record.after.standalone, true);
    record.valuesAfter = await openPreservedCapture(ctx);
    assert.deepEqual(record.valuesAfter, baseline.values);
    record.final = await ctx.snapshot();
    const draft = record.final.ownedDraft || record.final.legacyDraft;
    assert.equal(draft.routineId, baseline.routineId);
    assert.deepEqual(draft.data, baseline.draft.data);
    record.workoutContentsExact = true;
    record.captureId = draft.captureId || null;
    const clip = await ctx.evaluate(`(()=>{const r=document.getElementById('session-view').getBoundingClientRect();return {x:r.x+scrollX,y:r.y+scrollY,width:r.width,height:r.height,scale:1}})()`);
    const png = await ctx.call('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true, clip });
    await fs.writeFile('C:/tmp/gym-pwa-v5-to-v6/updated-workout.png', Buffer.from(png.data, 'base64'), { flag: 'wx' });
    log('installed-v6-workout-preserved');
});
