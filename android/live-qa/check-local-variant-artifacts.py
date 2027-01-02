#!/usr/bin/env python3
"""Reject local application/transport payload in ordinary APKs; no signing."""
import json, pathlib, re, subprocess, sys, zipfile

def require_instrumentation(tree):
    """Read the actual aapt1 XML tree; badging need not print instrumentation."""
    stack, roots, instrumentation = [], [], []
    for line in tree.splitlines():
        element=re.fullmatch(r'( *)E: ([^ (]+)(?: .*)?',line)
        if element:
            indent=len(element.group(1));name=element.group(2)
            while stack and stack[-1]['indent']>=indent:
                stack.pop()
            node={'name':name,'indent':indent,'parent':stack[-1] if stack else None,'attrs':{}}
            if not stack: roots.append(node)
            if name=='instrumentation': instrumentation.append(node)
            stack.append(node)
            continue
        attribute=re.fullmatch(r'( *)A: ([^ (=]+)(?:\(0x[0-9a-fA-F]+\))?=(.*)',line)
        if attribute and stack and stack[-1]['name']=='instrumentation':
            assert len(attribute.group(1))>stack[-1]['indent']
            name=attribute.group(2)
            if name not in ('android:name','android:targetPackage'): continue
            value=re.fullmatch(r'"([^"\r\n]+)"(?: \(Raw: "([^"\r\n]+)"\))?',attribute.group(3))
            assert value is not None and (value.group(2) is None or value.group(2)==value.group(1))
            assert name not in stack[-1]['attrs']
            stack[-1]['attrs'][name]=value.group(1)
    assert len(roots)==1 and roots[0]['name']=='manifest'
    assert len(instrumentation)==1 and instrumentation[0]['parent'] is roots[0]
    assert instrumentation[0]['attrs']=={'android:name':'androidx.test.runner.AndroidJUnitRunner',
        'android:targetPackage':'es.codeoverdose.gym.timerqa'}


def self_test():
    sample='N: android=http://schemas.android.com/apk/res/android\n  E: manifest (line=2)\n    A: package="es.codeoverdose.gym.timerqa.test" (Raw: "es.codeoverdose.gym.timerqa.test")\n    E: instrumentation (line=7)\n      A: android:targetPackage(0x01010021)="es.codeoverdose.gym.timerqa" (Raw: "es.codeoverdose.gym.timerqa")\n      A: android:name(0x01010003)="androidx.test.runner.AndroidJUnitRunner" (Raw: "androidx.test.runner.AndroidJUnitRunner")\n    E: application (line=10)\n'
    require_instrumentation(sample)
    lines=sample.splitlines()
    target_index=next(i for i,line in enumerate(lines) if 'A: android:targetPackage' in line)
    name_index=next(i for i,line in enumerate(lines) if 'A: android:name' in line)
    reversed_order=lines.copy();reversed_order[target_index],reversed_order[name_index]=reversed_order[name_index],reversed_order[target_index]
    require_instrumentation('\n'.join(reversed_order))
    for malformed in (
        '\n'.join(line for i,line in enumerate(lines) if i!=target_index),
        '\n'.join(line for i,line in enumerate(lines) if i!=name_index),
        sample.replace('"es.codeoverdose.gym.timerqa"','"es.codeoverdose.gym"'),
        sample.replace('androidx.test.runner.AndroidJUnitRunner','other.Runner'),
        sample.replace('    E: application','    E: instrumentation (line=9)\n    E: application'),
        sample.replace('    E: instrumentation','    E: application (line=6)\n      E: instrumentation').replace('      A: android:', '        A: android:'),
        sample.replace('    E: application','      A: android:name(0x01010003)="androidx.test.runner.AndroidJUnitRunner"\n    E: application'),
    ):
        try: require_instrumentation(malformed)
        except AssertionError: continue
        raise AssertionError('Ambiguous or foreign instrumentation was accepted')
    print('Exact instrumentation XML tree parser self-test passed')


if sys.argv[1:]==['--self-test']:
    self_test()
    raise SystemExit(0)
aapt, apksigner, debug, release, local, test, evidence=sys.argv[1:]
markers=(b'LocalTimerApplication',b'LocalTimerRoute',b'LocalTimerWire',b'LocalFixtureSignupTrace',b'gym-local-timer-qa',b'timer_local_network')
for pathname,is_local in ((debug,False),(release,False),(local,True)):
    with zipfile.ZipFile(pathname) as z:
        assert z.testzip() is None
        payload=b'\0'.join(z.read(n) for n in z.namelist() if re.fullmatch(r'classes\d*\.dex',n))
        assert payload
        found=[marker in payload or any(marker.decode() in n for n in z.namelist()) for marker in markers]
        if is_local:
            # Network security resource may live only in resources table.
            assert all(found[:5])
        else:
            assert not any(found), 'Local QA source leaked into an ordinary APK'
    badging=subprocess.check_output([aapt,'dump','badging',pathname],text=True)
    assert re.search(r"^package: name='([^']+)'",badging,re.M).group(1)==('es.codeoverdose.gym.timerqa' if is_local else 'es.codeoverdose.gym')
    manifest=subprocess.check_output([aapt,'dump','xmltree',pathname,'AndroidManifest.xml'],text=True)
    assert ('LocalTimerApplication' in manifest)==is_local
    assert ('networkSecurityConfig' in manifest)==is_local
    if is_local: assert 'application-debuggable' in badging
    if pathname==release: assert 'application-debuggable' not in badging
with zipfile.ZipFile(test) as z:
    assert z.testzip() is None
badging=subprocess.check_output([aapt,'dump','badging',test],text=True)
package=re.search(r"^package: name='([^']+)'",badging,re.M)
assert package is not None and package.group(1)=='es.codeoverdose.gym.timerqa.test'
test_manifest=subprocess.check_output([aapt,'dump','xmltree',test,'AndroidManifest.xml'],text=True)
require_instrumentation(test_manifest)
certificates=[]
for pathname in (local,test):
    verification=subprocess.check_output([apksigner,'verify','--print-certs',pathname],text=True)
    found=re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$',verification,re.M)
    assert len(found)==1
    certificates+=found
assert certificates[0]==certificates[1]
pathlib.Path(evidence).write_text(json.dumps({'localPackageSeparate':True,'localTransportPresentOnlyInLocalVariant':True,
    'ordinaryManifestsFreeOfLocalQa':True,'releaseNotDebuggable':True,'exactLocalTestPackageRunnerAndTarget':True,'sameDisposableCertificate':True}))
