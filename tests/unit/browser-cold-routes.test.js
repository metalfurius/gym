/** @jest-environment node */
import fs from 'node:fs';
import { describe, expect, it } from '@jest/globals';
import { projectPreColdBrowserWorkflow, projectPreColdLocalTimerWorkflow } from '../utils/cold-gates-contract.js';
import { projectPreShadowBrowserWorkflow, projectPreShadowLocalTimerWorkflow } from '../utils/shadow-gates-contract.js';
import { projectDozeLegacyWorkflow } from '../utils/doze-gates-contract.js';

const read=path => fs.readFileSync(new URL('../../'+path,import.meta.url),'utf8').replace(/\r\n/g,'\n');
const workflow=read('.github/workflows/browser-gates.yml');
const local=read('.github/workflows/android-local-timer-qa.yml');

describe('Explicit ordinary cold alarm route',() => {
    it('reconstructs the exact prior shadow, fixture, Doze and legacy bytes',() => {
        const old=projectPreColdBrowserWorkflow(workflow);
        const oldLocal=projectPreColdLocalTimerWorkflow(local);
        expect(projectPreShadowBrowserWorkflow(workflow)).toBe(projectPreShadowBrowserWorkflow(old));
        expect(projectPreShadowLocalTimerWorkflow(local)).toBe(projectPreShadowLocalTimerWorkflow(oldLocal));
        expect(projectDozeLegacyWorkflow(workflow)).toBe(projectDozeLegacyWorkflow(old));
        for(const mutated of [
            workflow.replace('            local_cold_alarm_qa: true','            local_cold_alarm_qa: false'),
            workflow.replace("github.event.inputs.local_cold_alarm_qa == 'false'","github.event.inputs.local_cold_alarm_qa == 'true'"),
            workflow.replace('Local ordinary cold alarm QA requires','Local alarm QA requires'),
            workflow.replace('        uses: ./.github/workflows/android-local-cold-alarm.yml',
                '        secrets: inherit\n        uses: ./.github/workflows/android-local-cold-alarm.yml'),
        ]) {
            expect(mutated).not.toBe(workflow);
            expect(() => projectPreColdBrowserWorkflow(mutated)).toThrow();
        }
        expect(() => projectPreColdLocalTimerWorkflow(local.replace("github.event.inputs.local_cold_alarm_qa == 'false'",
            "github.event.inputs.local_cold_alarm_qa == 'true'"))).toThrow();
    });
    it('has a distinct actual local-only short mode, no Doze or live acceptance',() => {
        const cold=read('.github/workflows/android-local-cold-alarm.yml');
        expect(cold).toContain('            local_cold_alarm_qa:\n');
        expect(cold).not.toContain('workflow_dispatch:\n');
        expect(cold).toContain('persist-credentials: false');
        expect(cold).toContain('GYM_LOCAL_TIMER_SCENARIO: ordinary-cold-alarm');
        expect(cold).toContain('GYM_LOCAL_COLD_ALARM: disposable-api36-cold-180-only');
        expect(cold).toContain('--project demo-gym-sync');
        expect(cold).not.toMatch(/secrets[.:]/);
        expect(cold).toContain('gym-local-cold-alarm-evidence');
        expect(cold).toContain('gym-local-timer-evidence/local-build-diagnostic.json');
        for(const flag of ['android_native_qa','real_firebase_qa','real_editor_qa','local_physical_timer_qa',
            'local_doze_venue','local_doze_alarm','local_doze_start_probe','local_fixture_qa','local_shadow_normal']) {
            expect(cold).toContain('github.event.inputs.'+flag+" == 'false'");
        }
    });
});
