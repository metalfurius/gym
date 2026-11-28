import { withOwnedPwa, uid, log } from './owned-pwa.mjs';

await withOwnedPwa('C:/tmp/gym-pwa-v5-to-v6/diagnostic-result.json', async ctx => {
    ctx.record.snapshot = await ctx.snapshot();
    ctx.record.application = await ctx.evaluate(`(async()=>{
        const {getCurrentUser}=await import('./js/auth.js');
        const {offlineManager:q}=await import('./js/utils/offline-manager.js');
        const journal=await q.outbox.read();
        const keys=Object.keys(localStorage).filter(key=>key.startsWith('gymTracker_inProgressSession')||key==='gym-tracker-backup-session');
        const resume=document.getElementById('resume-session-btn');
        return {
            ownerId:getCurrentUser()?.uid||null,
            visibleViews:['auth-view','dashboard-view','session-view','progress-view'].filter(id=>document.getElementById(id)?.getClientRects().length),
            resume:{exists:!!resume,hidden:resume?.classList.contains('hidden'),disabled:resume?.disabled,rects:resume?.getClientRects().length},
            routineIds:[...document.querySelectorAll('#day-select option')].map(option=>option.value),
            draftSlots:keys.map(key=>({key,snapshot:JSON.parse(localStorage.getItem(key)||'null')})),
            journalEntries:journal.entries.filter(entry=>entry.descriptor?.payload?.userId===${JSON.stringify(uid)}).map(entry=>({id:entry.id,type:entry.descriptor?.type,status:entry.status,payload:entry.descriptor?.type==='session.save'?entry.descriptor.payload:null})),
            pendingCount:q.getPendingCount(),
            verified:q.queueVerified,
        };
    })()`);
    ctx.record.readOnly = true;
    log('installed-profile-read-only-diagnostic-complete');
});
