#!/usr/bin/env python3
"""Source scope and immutable earlier recovery controls, not installed acceptance."""
from hashlib import sha256
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt').read_text()
v=(ROOT/'android/live-qa/validate-local-timer-evidence.py').read_text()
controls=0

def check(ok):
    global controls
    assert ok
    controls+=1

# Exact prior rebound, viewport validator, normal readiness and actual
# SET_TEXT admission stay byte-identical to reviewed 10bc2808.
for text,a,b,expected in (
    (s,'                        if(parentIdentity && parentExact){','                            }finally{matched?.recycle()}','179c13aa1cd8c77e1155dbb2b2bb4957b5bb79ec6126d280236184d371ff0060'),
    (s,'            fun recoverFocusRefresh(','            fun sameNonGeometry(','70575cdcd57162e9b4293dee3fcdcff64bd4081fe7ac9d0b2c0b29c27410e8a0'),
    (s,'                    val ready=LocalKeyboardAdmission.invalidLoadInputReady(','                    note(if(ready)','32d2f579bc893a09180c6f0a64fe264efb208dedab028cb65883cba9047ee31b'),
    (s,'                        // Scope must still be exact AFTER the final native/focus/window proof.','                    }finally{lastDirect.values.forEach','f25c9f43ae8dca77ac95628d51e34945525b04f448faa1899538b4a7482aeef3'),
    (v,'def verify_focus_viewport_discards','def verify_focus_refresh_recoveries','b9829c62d3b86f724f9fee3f16483824042e6691278a560f071b74c523337b36'),
    (v,'def verify_focus_refresh_recoveries','def verify_focus_dismissal_discards','50c39c6800078bc424e3a1c361d9a2dd9c50d7b50a9e6b26bbc416833df6cd78'),
):
    block=text[text.index(a):text.index(b,text.index(a))]
    check(sha256(block.encode()).hexdigest()==expected)

parent=s[s.index('    private fun focusDismissalParentProof('):s.index('    private fun exactFocusDismissalInventory(')]
inventory=s[s.index('    private fun exactFocusDismissalInventory('):s.index('    private fun dragNode(')]
candidate=s[s.index('                        }else if(parentIdentity && !parentExact && saved.node.dismissable){'):s.index('                    // A missing, replaced, unrefreshed or changed source')]
complete=s[s.index('                        if(pendingFocusDismissalKey!=null){'):s.index('                        if(pendingFocusRefreshKey!=null){',s.index('                        if(pendingFocusDismissalKey!=null){'))]
rearm=s[s.index('                }catch(reobserve:ScopedFocusDismissalReobserve){'):s.index('                }catch(reobserve:ScopedPeripheralReobserve){')]
checks=(
    'role.className=="android.view.View",n.visible && n.enabled' in s,
    'AccessibilityNodeInfo.ACTION_DISMISS,AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)' in s,
    '!role.longClickable && !role.inputFocusable && !role.accessibilityFocused' in s,
    'peripheralPassiveLeaf(child.node)' in s,
    'inventory.entries.any{it.parentIndex==direct.index}' in s,
    'if(focusChains!=null && !refreshed && ownedBefore && same && ownedAfter && known)' in s,
    'else if(parentIdentity && !parentExact && saved.node.dismissable)' in candidate,
    'subtree.rootIndex in chain || subtree.childIndex in chain' in candidate,
    'now==parentWithOneChildRemoved(oldParent)' in candidate,
    'samePriorSnapshot=path==saved.node.path && dragNode(before,path)==saved.node' in candidate,
    'LocalFocusDismissalAdmission.candidate(' in candidate,
    'throw ScopedFocusDismissalMiss(index' in candidate,
    'val actualPath=dragCurrentPath(actualParent,root,list,window,deadline,false)' in parent,
    'LocalFocusDismissalAdmission.parentDelta(actualParent==savedParent.source,initial==expectedParent' in parent,
    'refreshedDragNode(child,window,deadline)' in parent,
    'back!=actualParent || back!=savedParent.source' in parent,
    'child!=prior.source || expectedPath!=actualPath+i' in parent,
    'dragNode(child,expectedPath)!=prior.node.copy(path=expectedPath)' in parent,
    'LocalFocusDismissalAdmission.orderedSurvivors(' in parent,
    'actualParent==savedParent.source && dragNode(actualParent,actualPath)==expectedParent' in parent,
    'LocalFocusDismissalAdmission.inventoryCount(old.entries.size,current.entries.size)' in inventory,
    'removed.any{current.index(old.entries[it].source)>=0}' in inventory,
    'current.index(prior.source);if(j<0 || !seen.add(j))return false' in inventory,
    'previousParent!=actualParent || item.source!=prior.source' in inventory,
    'LocalFocusDismissalAdmission.survivorPath(prior.node.path.toIntArray()' in inventory,
    'item.node!=expected.copy(path=path)' in inventory,
    'seen.size==current.entries.size' in inventory,
    'edit==LocalLoadEdit.INVALID && stage=="FOCUS" && !reading && !acted' in s,
    'pendingFocusDismissalKey==null && readOnlyRecoveryCount()<3' in s,
    'focusRefreshRecoveries.size+focusDismissalDiscards.size' in s,
    'val old=checkNotNull(priorInventory);val complete=checkNotNull(scan.next)' in complete,
    'exactFocusDismissalInventory(old,complete,subtree)' in complete,
    'actual.source==item.source && actual.node==item.node' in complete,
    'chain.map{old.entries[it].source}.toSet()==checkNotNull(currentChains[name]).map{complete.entries[it].source}.toSet()' in complete,
    'focusDismissalParentProof(old,subtree,actualParent,rootSource' in complete,
    'nativeInputHigherRegion(t,checkNotNull(own),checkNotNull(keyboard),checkNotNull(clip),nativeParent(nativeNow))' in complete,
    'currentHigher.clear && currentHigher.handle==oldKey.handle' in complete,
    'readyKey==oldKey,ready && siblingClear' in complete,
    'currentHigherExact,scope,SystemClock.elapsedRealtime()<deadline' in complete,
    'check(allowed)' in complete,
    'focusDismissalAbsentSources+=AccessibilityNodeInfo.obtain(old.entries[subtree.rootIndex].source)' in complete,
    'focusDismissalAbsentSources.none{complete.index(it)>=0}' in s,
    'stable.observe(SystemClock.elapsedRealtime(),null,false)' in rearm,
    'pendingFocusDismissalComplete=false;rearmedKey=reobserve.exactKey;accepted=null' in rearm,
    'SystemClock.elapsedRealtime()<stable.deadline' in rearm,
    'allSubsequentCompletePreActionScansExcludedSources' in s,
    'focusDismissalAbsentSources.forEach{it.recycle()}' in s,
    'verify_focus_dismissal_discards(m)' in v,
    'if(focusDismissalDiscards.isNotEmpty())legacyReceipt.with(' in s,
    'dismissal_used=not correction and bool(dismissal_fields & set(m))' in v,
    'val structuralExact=absent && exactInventory && parentExact && allEndpoints && chainsExact && readyKey==oldKey' in complete,
    'finalNative.ime==true && finalIme==imeNow' in complete,
)
for ok in checks:check(ok)
# No additional physical or accessibility action or sleep in any new proof.
for branch in (parent,inventory,candidate,complete,rearm):
    check(not any(x in branch for x in ('performAction(', 'device.swipe(', 'device.click(', 'pressBack(', 'sleep(', 'waitReal(')))
print(f'Local initial FOCUS dismissible absence source: {controls} checks passed')
