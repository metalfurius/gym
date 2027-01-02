#!/usr/bin/env python3
"""Fixed-schema diagnostic only: never turns an offline gate red into green."""
import copy
import json
import sys
from pathlib import Path

STATUS = {0, 400, 401, 403, 404, 408, 409, 429, 500, 502, 503, 504}
RPC = {'UNAVAILABLE', 'DEADLINE_EXCEEDED', 'UNAUTHENTICATED', 'PERMISSION_DENIED', 'ABORTED',
       'FAILED_PRECONDITION', 'INVALID_ARGUMENT', 'NOT_FOUND', 'ALREADY_EXISTS',
       'RESOURCE_EXHAUSTED', 'INTERNAL', 'UNKNOWN'}
KINDS = {'NONE', 'API_FAILURE', 'TIMEOUT', 'CANCELLATION', 'OTHER'}
FLAGS = {'statusAllowed', 'rpcAllowed', 'networkAbsent', 'sameScope'}
KEYS = FLAGS | {'operation', 'kind', 'status', 'rpc', 'elapsedMs', 'openDelta'}

def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError('Duplicate diagnostic key')
        result[key] = value
    return result

def decode(raw):
    return json.loads(raw, object_pairs_hook=unique_object)

def natural(value):
    assert type(value) is int and 0 <= value <= 9223372036854775807

def validate(report):
    assert type(report) is dict and set(report) == {'schemaVersion', 'operations', 'networkAbsent', 'openDelta', 'sameScope'}
    assert type(report['schemaVersion']) is int and report['schemaVersion'] == 1
    assert type(report['networkAbsent']) is bool and type(report['sameScope']) is bool
    natural(report['openDelta'])
    operations = report['operations']
    assert type(operations) is list and len(operations) == 2
    for row, label in zip(operations, ['AUTH_FORCE_TOKEN', 'REPOSITORY_REFRESH']):
        assert type(row) is dict and set(row) == KEYS
        assert row['operation'] == label and row['kind'] in KINDS
        assert all(type(row[key]) is bool for key in FLAGS)
        natural(row['elapsedMs']); natural(row['openDelta'])
        if row['statusAllowed']:
            assert type(row['status']) is int and row['status'] in STATUS
        else:
            assert row['status'] is None
        if row['rpcAllowed']:
            assert type(row['rpc']) is str and row['rpc'] in RPC
        else:
            assert row['rpc'] is None
        if row['kind'] != 'API_FAILURE':
            assert not row['statusAllowed'] and not row['rpcAllowed']
    # This only validates safe observations. Original instrumentation assertions
    # and its independent oneTestPassed status still decide success/failure.

def self_test():
    row = dict(operation='AUTH_FORCE_TOKEN', kind='API_FAILURE', status=0, rpc='UNAVAILABLE',
               statusAllowed=True, rpcAllowed=True, elapsedMs=1, openDelta=0,
               networkAbsent=True, sameScope=True)
    fixture = dict(schemaVersion=1, operations=[row, dict(row, operation='REPOSITORY_REFRESH')],
                   networkAbsent=True, openDelta=0, sameScope=True)
    validate(fixture)
    negative = []
    for mutation in ('text', 'rpc', 'status', 'bool', 'label', 'extra', 'missing', 'float', 'order'):
        changed = copy.deepcopy(fixture)
        if mutation == 'text': changed['operations'][0]['message'] = 'forbidden raw text'
        elif mutation == 'rpc': changed['operations'][0]['rpc'] = 'unknown server response'
        elif mutation == 'status': changed['operations'][0]['status'] = 999
        elif mutation == 'bool': changed['operations'][0]['networkAbsent'] = 1
        elif mutation == 'label': changed['operations'][0]['operation'] = 'RAW_URL'
        elif mutation == 'extra': changed['unknown'] = 'not allowed'
        elif mutation == 'missing': del changed['operations'][0]['sameScope']
        elif mutation == 'float': changed['operations'][0]['elapsedMs'] = 1.5
        else: changed['operations'].reverse()
        negative.append(changed)
    for changed in negative:
        try: validate(changed)
        except (AssertionError, KeyError, TypeError): pass
        else: raise AssertionError('Invalid diagnostic schema accepted')
    for raw in ('{"schemaVersion":1,"schemaVersion":1}', '{"operations":[{"operation":"ignored","operation":"duplicate"}]}'):
        try: decode(raw)
        except ValueError: pass
        else: raise AssertionError('Duplicate diagnostic key accepted')
    print('Offline observation schema self-test passed (11 negative cases)')

if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']:
        self_test()
    else:
        try:
            assert len(sys.argv) == 2
            validate(decode(Path(sys.argv[1]).read_text()))
        except (AssertionError, KeyError, TypeError, ValueError, OSError):
            raise SystemExit('Local offline observation did not match its safe schema')
