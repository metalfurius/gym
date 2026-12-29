#!/usr/bin/env python3
"""Exact old input/confirm source invariants and integrated-only reuse controls."""
from hashlib import sha256
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt').read_text()
v=(ROOT/'android/live-qa/validate-local-timer-evidence.py').read_text()
actual_t=s[s.index('        fun typeLocalFocusedDefault('):s.index('        fun dismissLocalPostReturnIme(')]
actual_h=s[s.index('        fun hideDefaultModalIme('):s.index('        fun waitDefaultPostConfirm(')]
c=s[s.index('        fun focusedConfirm('):s.index('        fun restDialog(')]
actual_r=s[s.index('        fun restDialog('):s.index('        fun typed(')]
checks=0


def check(ok):
    global checks
    assert ok
    checks+=1


# The exact new OVERRIDE substitutions are reversible, closed string
# projections only. Reconstruct the entire previously reviewed d5de
# shared helper/hide/restDialog blocks before checking the earlier bb1
# goldens; no arbitrary whitespace/logic stripping or new body re-pin.
PROJECTION = {
    "t": {
        "old_sha": "6c593afda08c25a3b1f5ddf39810d31fca9b2aff9a5880976126d84094ccb562",
        "pairs": [
            [
                "        fun typeLocalFocusedDefault(windowId:Int,expected:RestState,integratedDefault:Boolean=false):DefaultModalImeRoot?{\n            check(accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && expected.set==1 && expected.duration==12L &&\n                (focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe))\n            val stagePrefix=if(integratedDefault)\"integrated-default\"else \"focused-default\"\n            val receiptPrefix=if(integratedDefault)\"integratedDefault\"else \"focusedDefault\"",
                "        fun typeLocalFocusedDefault(windowId:Int,expected:RestState,integratedDefault:Boolean=false,integratedOverride:Boolean=false):DefaultModalImeRoot?{\n            if(integratedOverride)check(!integratedDefault && !focusedDefault && !normalProbe && accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA &&\n                expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running)\n            else check(accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && expected.set==1 && expected.duration==12L &&\n                (focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe))\n            val stagePrefix=if(integratedOverride)\"integrated-override\"else if(integratedDefault)\"integrated-default\"else \"focused-default\"\n            val receiptPrefix=if(integratedOverride)\"integratedOverride\"else if(integratedDefault)\"integratedDefault\"else \"focusedDefault\"",
                1
            ],
            [
                "val frozenIntegratedDraft=if(integratedDefault)draft()else null",
                "val frozenIntegratedDraft=if(integratedDefault || integratedOverride)draft()else null",
                1
            ],
            [
                "val mode=LocalModalAdmission.Mode.DEFAULT_SAVE\n            val selector=button(mode.confirm)",
                "val mode=if(integratedOverride)LocalModalAdmission.Mode.OVERRIDE else LocalModalAdmission.Mode.DEFAULT_SAVE\n            val beforeValue=if(integratedOverride)\"10\"else \"12\";val requestedValue=if(integratedOverride)\"45\"else \"10\"\n            val selector=button(mode.confirm)",
                1
            ],
            [
                "val rawDefault=app.database.setting(uid,\"rest.default.duration\")==\"12\"",
                "val rawDefault=app.database.setting(uid,\"rest.default.duration\")==mode.defaultBefore.toString()",
                1
            ],
            [
                "v.state.ownerGeneration==scope.generation,v.state.restDefaultDuration==12L",
                "v.state.ownerGeneration==scope.generation,v.state.restDefaultDuration==mode.defaultBefore",
                1
            ],
            [
                "if(integratedDefault)base+listOf",
                "if(integratedDefault || integratedOverride)base+listOf",
                1
            ],
            [
                "if(integratedDefault){\n                    val rows=",
                "if(integratedDefault || integratedOverride){\n                    val rows=",
                1
            ],
            [
                "val valid=LocalKeyboardAdmission.defaultContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)",
                "val valid=if(integratedOverride)LocalKeyboardAdmission.overrideContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)\n                else LocalKeyboardAdmission.defaultContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)",
                1
            ],
            [
                "if(integratedDefault)failure.with(\"integratedScope\"",
                "if(integratedDefault || integratedOverride)failure.with(\"integratedScope\"",
                1
            ],
            [
                "check(integratedDefault && actual.ready",
                "check((integratedDefault || integratedOverride) && actual.ready",
                1
            ],
            [
                "fun observeShown(value:String,kind:String):Pair<LocalFocusedInputKey,Node>?",
                "fun observeShown(value:String,kind:String,readback:Boolean=false):Pair<LocalFocusedInputKey,Node>?",
                1
            ],
            [
                "val exactValue=LocalKeyboardAdmission.shownDialogValue(field?.text,value)",
                "val exactValue=if(integratedOverride)LocalKeyboardAdmission.overrideShownDialogValue(field?.text,value,readback)\n                else LocalKeyboardAdmission.shownDialogValue(field?.text,value)",
                1
            ],
            [
                "val sameHandleAfter=value!=\"10\" || localHandleReadback(acceptedKey?.selectionHandle,higher?.handle)",
                "val sameHandleAfter=if(integratedOverride)LocalKeyboardAdmission.overrideHandlePhase(readback,localHandleReadback(acceptedKey?.selectionHandle,higher?.handle))\n                else value!=\"10\" || localHandleReadback(acceptedKey?.selectionHandle,higher?.handle)",
                1
            ],
            [
                "if(integratedDefault){integratedShownRoot=root;integratedShownIme=ime}",
                "if(integratedDefault || integratedOverride){integratedShownRoot=root;integratedShownIme=ime}",
                1
            ],
            [
                "val observed=observeShown(\"12\",\"FOCUS\")",
                "val observed=observeShown(beforeValue,\"FOCUS\")",
                1
            ],
            [
                "observeShown(\"12\",\"FINAL_CONTEXT\")",
                "observeShown(beforeValue,\"FINAL_CONTEXT\")",
                1
            ],
            [
                "val value=node.text?.toString()==\"12\"",
                "val value=node.text?.toString()==beforeValue",
                1
            ],
            [
                "if(integratedDefault){shownInputRoot(armed.first.imeWindow);integratedDualImeBeforeSetText=true}",
                "if(integratedDefault || integratedOverride){shownInputRoot(armed.first.imeWindow);integratedDualImeBeforeSetText=true}",
                1
            ],
            [
                "putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,\"10\")",
                "putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,requestedValue)",
                1
            ],
            [
                "observeShown(\"10\",\"READBACK\")",
                "observeShown(requestedValue,\"READBACK\",readback=true)",
                1
            ],
            [
                "observeShown(\"10\",\"FRESH_READBACK\")",
                "observeShown(requestedValue,\"FRESH_READBACK\",readback=true)",
                1
            ],
            [
                "if(exact && integratedDefault){",
                "if(exact && (integratedDefault || integratedOverride)){",
                1
            ],
            [
                "\"sameOwnedTimeline\" to JsonPrimitive(true),\"exactTenReadback\" to JsonPrimitive(true)",
                "\"sameOwnedTimeline\" to JsonPrimitive(true),(if(integratedOverride)\"exactFortyFiveReadback\"else \"exactTenReadback\") to JsonPrimitive(true)",
                1
            ],
            [
                "if(integratedDefault){\n                    check(acted",
                "if(integratedDefault || integratedOverride){\n                    check(acted",
                1
            ],
            [
                "to if(integratedDefault)failure.with(\n                        \"integratedScope\"",
                "to if(integratedDefault || integratedOverride)failure.with(\n                        \"integratedScope\"",
                1
            ]
        ]
    },
    "h": {
        "old_sha": "e43a0fc29018d5e04bc66330bd6d04157c3a24a804a7719c86f00a3b5e435983",
        "pairs": [
            [
                "            check(shownInputRoot==null || mode==LocalModalAdmission.Mode.DEFAULT_SAVE && !focusedDefault && !normalProbe &&\n                shownInputRoot.ready && shownInputRoot.ime==true)",
                "            check(shownInputRoot==null || !focusedDefault && !normalProbe &&\n                (mode==LocalModalAdmission.Mode.DEFAULT_SAVE || mode==LocalModalAdmission.Mode.OVERRIDE &&\n                    expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running) &&\n                shownInputRoot.ready && shownInputRoot.ime==true)",
                1
            ],
            [
                "                    record(\"default-modal-ime-verified\",imeReceipt,\"integratedDefaultImeHandoff\" to obj(",
                "                    record(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)\"default-modal-ime-verified\"else \"override-modal-ime-verified\",\n                        imeReceipt,(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)\"integratedDefaultImeHandoff\"else \"integratedOverrideImeHandoff\") to obj(",
                1
            ]
        ]
    },
    "r": {
        "old_sha": "42911f25491a25bc9323eed3425435fca92cd055e22d7abd4aecd0a2fa1e2313",
        "pairs": [
            [
                "            val integratedDefault=localDefault && !focusedDefault && !normalProbe\n            val modalInput",
                "            val integratedDefault=localDefault && !focusedDefault && !normalProbe\n            val integratedOverride=localOverride && !normalProbe\n            val modalInput",
                1
            ],
            [
                "                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedDefault=true))\n            }else{fieldValue",
                "                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedDefault=true))\n            }else if(integratedOverride){\n                // Same exact provider-bound one-input gate, only for the\n                // audited current third rest 10 -> 45 override.\n                check(seconds==45L)\n                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedOverride=true))\n            }else{fieldValue",
                1
            ],
            [
                "val keyboardRoot=hideDefaultModalIme(modalWindow,before,mode)",
                "val keyboardRoot=hideDefaultModalIme(modalWindow,before,mode,shownInputRoot=shownInputRoot)",
                1
            ]
        ]
    }
}


def project_default(source, name):
    contract=PROJECTION[name]
    for old,new,count in reversed(contract['pairs']):
        check(source.count(new)==count)
        source=source.replace(new,old)
    check(sha256(source.encode()).hexdigest()==contract['old_sha'])
    return source


t=project_default(actual_t,'t')
h=project_default(actual_h,'h')
r=project_default(actual_r,'r')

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
    (v,'def verify_integrated_default_input','def verify_integrated_override_input','309b6598f6d8d3c41f5cf0f7ed79b75ca72262fff4e25033a7c4d6b13ae04b08'),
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
# The actual new branch must be mode/phase sealed, not a generic pair or
# broadened DEFAULT_SAVE helper. Both paths use the same one actual input.
java=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/LocalKeyboardAdmission.java').read_text()
production=(ROOT/'android/app/src/main/java/es/codeoverdose/gym/ui/WorkoutScreens.kt').read_text()
old_value_predicates=java[java.index('    static boolean defaultContent('):java.index('    // Distinct exact OVERRIDE')]
check(sha256(old_value_predicates.encode()).hexdigest()=='6f4488b0aa4afbcc77ce78560c1049666eeb457043860950e62907f20d4d4f99')
for ok in (
    'integratedOverride:Boolean=false' in actual_t,
    'if(integratedOverride)check(!integratedDefault && !focusedDefault && !normalProbe && accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA' in actual_t,
    'expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running' in actual_t,
    'val mode=if(integratedOverride)LocalModalAdmission.Mode.OVERRIDE else LocalModalAdmission.Mode.DEFAULT_SAVE' in actual_t,
    'val beforeValue=if(integratedOverride)"10"else "12";val requestedValue=if(integratedOverride)"45"else "10"' in actual_t,
    'val rawDefault=app.database.setting(uid,"rest.default.duration")==mode.defaultBefore.toString()' in actual_t,
    'v.state.restDefaultDuration==mode.defaultBefore' in actual_t,
    'if(integratedDefault || integratedOverride)draft()else null' in actual_t,
    'LocalKeyboardAdmission.overrideContent(' in actual_t,
    'LocalKeyboardAdmission.overrideShownDialogValue(field?.text,value,readback)' in actual_t,
    'else LocalKeyboardAdmission.shownDialogValue(field?.text,value)' in actual_t,
    'LocalKeyboardAdmission.overrideHandlePhase(readback,localHandleReadback(acceptedKey?.selectionHandle,higher?.handle))' in actual_t,
    'else value!="10" || localHandleReadback(acceptedKey?.selectionHandle,higher?.handle)' in actual_t,
    'val observed=observeShown(beforeValue,"FOCUS")' in actual_t,
    'observeShown(beforeValue,"FINAL_CONTEXT")' in actual_t,
    'val value=node.text?.toString()==beforeValue' in actual_t,
    'putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,requestedValue)' in actual_t,
    'observeShown(requestedValue,"READBACK",readback=true)' in actual_t,
    'observeShown(requestedValue,"FRESH_READBACK",readback=true)' in actual_t,
    '(if(integratedOverride)"exactFortyFiveReadback"else "exactTenReadback")' in actual_t,
    'if(exact && (integratedDefault || integratedOverride))' in actual_t,
    'if(integratedOverride)"integratedOverride"else if(integratedDefault)"integratedDefault"else "focusedDefault"' in actual_t,
    actual_t.count('device.click(')==1 and actual_t.count('node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1,
    actual_t.count('waitReal{')==1,
    'mode==LocalModalAdmission.Mode.OVERRIDE &&\n                    expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running' in actual_h,
    'if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"integratedDefaultImeHandoff"else "integratedOverrideImeHandoff"' in actual_h,
    actual_h.count('device.pressKeyCode(KeyEvent.KEYCODE_BACK)')==1,
    'val integratedOverride=localOverride && !normalProbe' in actual_r,
    'checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedOverride=true))' in actual_r,
    'hideDefaultModalIme(modalWindow,before,mode,shownInputRoot=shownInputRoot)' in actual_r,
    'focusedConfirm(before,modalWindow,keyboardRoot,mode)' in actual_r,
    'val longThird=current(2,45,three.generation);check(app.database.setting(uid,"rest.default.duration")=="10")' in s,
    'onAdjust={prompt=RestPrompt(RestAction(activeTarget,active.fence(),RestOperation.RESTART),active.duration,false)}' in production,
    'String required=readback?"45":"10";' in java,
    'return required.equals(expected) && required.equals(actual);' in java,
    'return !readback || sameOrAbsent;' in java,
    'verify_integrated_override_modal(a)' in v,
    "core.get('exactFortyFiveReadback') is True" in v,
    "projected['exactTenReadback']=projected.pop('exactFortyFiveReadback')" in v,
    "verify_keyboard_input(projected)" in v,
):
    check(ok)
print(f'Integrated DEFAULT_SAVE/OVERRIDE input reuse: {checks} exact source controls passed')
