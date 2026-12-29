#!/usr/bin/env python3
"""Exact old input/confirm source invariants and integrated-only reuse controls."""
from hashlib import sha256
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt').read_text()
v=(ROOT/'android/live-qa/validate-local-timer-evidence.py').read_text()
t=s[s.index('        fun typeLocalFocusedDefault('):s.index('        fun dismissLocalPostReturnIme(')]
h=s[s.index('        fun hideDefaultModalIme('):s.index('        fun waitDefaultPostConfirm(')]
c=s[s.index('        fun focusedConfirm('):s.index('        fun restDialog(')]
r=s[s.index('        fun restDialog('):s.index('        fun typed(')]
checks=0


def check(ok):
    global checks
    assert ok
    checks+=1


# Golden blocks from exact bb1bbda. The helper body remains the same actual
# pre-tap snapshots, provider/marker/dual IME/geometry and SET_TEXT predicates,
# readback conjunction, original Back and confirm/post-confirm clocks/actions,
# and original focused keyboard and modal validators.
for text,a,b,expected in (
    (t,'            fun content(','            }catch(e:Throwable){','b50f012d4c3dd2fbb689324ff6b2513844d69da6ac71aeefdc8421e39d967ad2'),
    (t,'            data class Marker(','                if(!ready)return null','a24fc4ab097c75601e981dc54036e53b5e9d305d4abab4288ac1ef3886a394a5'),
    (t,'                    stable.arm(SystemClock.elapsedRealtime(),final.first);acted=true','                }finally{chain.asReversed()','a967fcb692553e481c0453ca2704f27f26f3d45eab4545797692723fcadc6855'),
    (t,'fresh!=null && fresh.first.imeWindow==acceptedKey?.imeWindow','\n                        if(exact && integratedDefault)','6b595c6b6f4468004147c765527ac51e26e46efe037d3ef2b3d3b2b854d54b32'),
    (h,'            fun hardScope(){','                val imeReceipt=','8611e5ed6ee5d3e574a29c59b8efafb69929ce66b25a3566692d967b9d539573'),
    (s,'        fun waitDefaultPostConfirm(','        fun focusedConfirm(','d1e1568b640c5317bc36977d43e240ee1550bdd672fc559b2a428f657cd6a035'),
    (c,'                if(!dialog.ready || dialog.ime!=false ||','            }catch(e:Throwable){','409d35fb045d2fb71fb7cc217e7f71d6dc2a7c258538d862e49f4c9842c7b6bd'),
    (v,'def verify_keyboard_input','def verify_invalid_final_pre_action','f4185e44cb41686c1f897e83fdfd06f0856e974035b8ec1181410c6a4b98dc97'),
    (v,'def verify_local_modal','def verify_integrated_default_input','87a3a9e3b45b3fa8027d00a772c28501e548c1dd09e98667de427cafc2eefb97'),
):
    check(sha256(text[text.index(a):text.index(b,text.index(a))].encode()).hexdigest()==expected)

for ok in (
    'integratedDefault:Boolean=false):DefaultModalImeRoot?' in t,
    'accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && expected.set==1 && expected.duration==12L' in t,
    'focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe' in t,
    'val frozenIntegratedDraft=if(integratedDefault)draft()else null' in t,
    'third?.get("weight")==str("14") && third?.get("reps")==str("10")' in t,
    'rawCurrent==frozenIntegratedDraft && app.database.draft(uid)==frozenIntegratedDraft' in t,
    'v.state.draft==frozenIntegratedDraft,v.state.draft==rawCurrent' in t,
    'app.database.pending(uid).isEmpty()' in t,
    'accessibilityActionCount==integratedNavigationBefore && physicalRevealCount==integratedRevealBefore' in t,
    'check(rawFrozen && exactThird && queueEmpty && noNavigation)' in t,
    'actual.ready && actual.ime==true && ime.shown==true && ime.count==1 && ime.windowId==imeWindow' in t,
    'LocalModalAdmission.sameNative(bound.view,bound.token,actual.view,actual.token)' in t,
    'if(integratedDefault){integratedShownRoot=root;integratedShownIme=ime}' in t,
    'if(integratedDefault){shownInputRoot(armed.first.imeWindow);integratedDualImeBeforeSetText=true}' in t,
    'if(exact && integratedDefault)' in t,
    'hardScope();shownInputRoot(checkNotNull(fresh).first.imeWindow);integratedDualImeReadback=true' in t,
    'val inputRoot=shownInputRoot(checkNotNull(acceptedKey).imeWindow)' in t,
    'return inputRoot' in t,
    'receiptPrefix+"Input"' in t,
    'tapped' not in t, # no alternative shortcut through pre-tap
    t.count('device.click(')==1 and t.count('node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1,
    t.count('waitReal{')==1 and 'tapDeadline=tapStarted+5000L' in t and 'Stability(started)' in t,
    'shownInputRoot==null || mode==LocalModalAdmission.Mode.DEFAULT_SAVE && !focusedDefault && !normalProbe' in h,
    'shownInputRoot.ready && shownInputRoot.ime==true' in h,
    'var boundRoot:DefaultModalImeRoot?=shownInputRoot' in h,
    h.count('device.pressKeyCode(KeyEvent.KEYCODE_BACK)')==1,
    'LocalModalAdmission.sameNative(shownInputRoot.view,shownInputRoot.token,armed.view,armed.token)' in h,
    'LocalModalAdmission.sameNative(shownInputRoot.view,shownInputRoot.token,after.view,after.token)' in h,
    'sameAfter && postImeWindow==false && postImeInsets==false' in h,
    'integratedDefaultImeHandoff' in h,
    'val localDefault=accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && confirm=="Guardar predeterminado"' in r,
    'val integratedDefault=localDefault && !focusedDefault && !normalProbe' in r,
    'checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedDefault=true))' in r,
    '}else{fieldValue(modalInput,seconds.toString(),modal=true);null}' in r,
    'hideDefaultModalIme(modalWindow,before,shownInputRoot=shownInputRoot)' in r,
    'focusedConfirm(before,modalWindow,keyboardRoot,integratedDefault=true)' in r,
    'waitDefaultPostConfirm(modalWindow,before,requireDefaults=true,integratedDefault=true)' in r,
    'typeLocalFocusedDefault(defaultModalWindow,second)' in s,
    'val defaultKeyboardRoot=hideDefaultModalIme(defaultModalWindow,second)' in s,
    'if(integratedDefault)noteNative(dialog)' in c,
    'if(shape!=nativeLastShape && nativeStates.size<7)' in c,
    'if(lastOrNull()!=it)add(it)' in c,
    'if(integratedDefault)failure.with(' in c,
    c.count('device.click(')==1,
    'verify_keyboard_input(m[\'input\'])' in v,
    'verify_integrated_default_input(report)' in v,
    "hand['oneBackAttempted']==ime['keyAttempted']" in v,
):
    check(ok)

native=c[c.index('            fun noteNative('):c.index('            fun note(')]
check(not any(x in native for x in ('defaultModalImeRoot(', 'localImeWindow(', 'tree(', 'device.', 'record(', 'sleep(', 'waitReal(')))
print(f'Integrated DEFAULT_SAVE input reuse: {checks} exact source controls passed')
