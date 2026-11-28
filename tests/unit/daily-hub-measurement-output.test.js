/** @jest-environment node */
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import process from 'node:process';
import { fileURLToPath } from 'node:url';
import { afterEach, expect, it } from '@jest/globals';

const root = fileURLToPath(new URL('../..', import.meta.url));
const directories = [];
afterEach(() => {
    for (const directory of directories.splice(0)) {
        const resolved = path.resolve(directory);
        if (!resolved.startsWith(path.resolve(os.tmpdir()) + path.sep) || !path.basename(resolved).startsWith('gym-hub-output-test-')) throw new Error('Unexpected test cleanup path');
        fs.rmSync(resolved, { recursive: true, force: true });
    }
});
const fixture = () => {
    const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'gym-hub-output-test-'));
    directories.push(directory);
    return path.join(directory, 'measurement.json');
};
const run = output => spawnSync(process.execPath, ['scripts/measure-daily-hub.mjs',
    '--baseline', 'invalid-baseline', '--output', output], { cwd: root, encoding: 'utf8', timeout: 10_000 });

it('refuses an existing destination and preserves its exact original bytes', () => {
    const output = fixture();
    const original = Buffer.from('owned existing evidence\n');
    fs.writeFileSync(output, original);
    const result = run(output);
    expect(result.error).toBeUndefined(); expect(result.status).toBe(1);
    expect(fs.readFileSync(output)).toEqual(original);
    expect(result.stderr).toContain('EEXIST');
});

it('publishes a truthful failure through its owned descriptor when setup fails', () => {
    const output = fixture(); const result = run(output);
    expect(result.error).toBeUndefined(); expect(result.status).toBe(1);
    const evidence = JSON.parse(fs.readFileSync(output, 'utf8'));
    expect(evidence.status).toBe('failed-runner');
    expect(evidence.runnerError).toContain('full immutable commit SHA');
});
