#!/usr/bin/env python3
"""Which bytes are delivered, and which were tested. Prints digests only."""
import hashlib,re,sys,zipfile
def sha(path):return hashlib.sha256(open(path,'rb').read()).hexdigest()
def entries(path):
    with zipfile.ZipFile(path) as z:
        names=[i.filename for i in z.infolist()];assert len(names)==len(set(names)),'duplicate entry'
        return {n:hashlib.sha256(z.read(n)).hexdigest() for n in names}
delivered=sys.argv[1];want=entries(delivered)
print('== FACT delivered unsigned APK sha256',sha(delivered),'bytes',len(open(delivered,'rb').read()),'entries',len(want),
      'payload',hashlib.sha256(''.join(f'{k} {v}\n' for k,v in sorted(want.items())).encode()).hexdigest())
for label,path in (x.split('=',1) for x in sys.argv[2:]):
    got={k:v for k,v in entries(path).items() if not re.fullmatch(r'META-INF/(MANIFEST\.MF|[A-Z0-9_-]+\.(SF|RSA))',k)} # a signature's own files
    only=sorted(set(got)^set(want));different=sorted(k for k in set(got)&set(want) if got[k]!=want[k])
    print('== FACT',label,'file sha256',sha(path),'same file',sha(path)==sha(delivered),'same payload',not only and not different,
          'extra or missing',only[:6],'different',different[:6])
    if only or different:sys.exit(f'{label}: payload differs')
