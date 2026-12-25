import fs from 'node:fs/promises';
import { githubRequest, validateSha } from './github-pages-deployment.mjs';
import { TASKIFY_REVISION } from './taskify-release.mjs';

const REQUEST_FILE = new URL('../config/taskify-delivery.json', import.meta.url);
const REQUEST_KEYS = ['expectedRevision', 'repository', 'schemaVersion', 'targetSha'];

export function validateTaskifyDeliveryRequest(value) {
    if (!value || typeof value !== 'object' || Array.isArray(value) ||
        JSON.stringify(Object.keys(value).sort()) !== JSON.stringify(REQUEST_KEYS) ||
        value.schemaVersion !== 1 || value.repository !== 'metalfurius/Tasks') {
        throw new Error('Invalid fixed Taskify delivery request');
    }
    if (typeof value.targetSha !== 'string' || value.targetSha.length !== 40) {
        throw new Error('Invalid requested Taskify SHA');
    }
    validateSha(value.targetSha, 'requested Taskify SHA');
    if (typeof value.expectedRevision !== 'string' || value.expectedRevision.length !== 72 || !TASKIFY_REVISION.test(value.expectedRevision)) {
        throw new Error('Invalid expected Taskify revision');
    }
    return { sha: value.targetSha, revision: value.expectedRevision };
}

export async function resolveTaskifyDeliveryRequest({
    eventName,
    requestedSha = '',
    expectedRevision = '',
    readFile = fs.readFile,
    request = githubRequest,
} = {}) {
    let requested;
    if (eventName === 'push') {
        requested = validateTaskifyDeliveryRequest(JSON.parse(await readFile(REQUEST_FILE, 'utf8')));
    } else if (eventName === 'workflow_dispatch') {
        requested = validateTaskifyDeliveryRequest({
            schemaVersion: 1, repository: 'metalfurius/Tasks',
            targetSha: requestedSha, expectedRevision,
        });
    } else if (eventName !== 'schedule') {
        throw new Error('Unsupported Taskify delivery event');
    }
    const main = await request('/repos/metalfurius/Tasks/git/ref/heads/main');
    if (typeof main?.object?.sha !== 'string' || main.object.sha.length !== 40) {
        throw new Error('Invalid current Taskify main SHA');
    }
    validateSha(main.object.sha, 'current Taskify main SHA');
    if (requested && requested.sha !== main.object.sha) {
        throw new Error('Requested Taskify deployment is no longer main');
    }
    return requested || { sha: main.object.sha, revision: '' };
}
