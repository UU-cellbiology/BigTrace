"""D0: the stretch after a stepper stop (FilamentResolver.SEP_EXT_SD): when the stepper stops before a separation point is found,
the stretch goes on straight to L SDs from the entry along the entry heading. Examples: the 26 sampled first decisions after an A
trigger that ended in a stepper stop (sepA.py) and panel c of d0_caseC, with Sato connectivity (alpha 0.5, 0.2), 10 SD tube, per
click, ALONE 2 with mask 1.0 SD; L = 0 (off), 4, 6:
ResolverExamples -eig -perclick -rtube 10 -connect 0.2 -sato 0.5 -alone 2 -masksd 1 -sepext L -out d0/sepext/L<L> <specs>.
Per probe and L: the first decision (kind, entry-alone case), its arms (own / other / noise) and which are connected to the entry,
whether the own continuation was found as an arm, and the whole trace's outcome.
Usage: sepext_ex.py"""
import os, json, glob
import numpy as np, pandas as pd
from satolib import arm_cat

D = os.path.dirname(os.path.abspath(__file__)) + '/sepext/'
OK = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
LS = [0, 4, 6]
rows = []
for f in sorted(glob.glob(D + 'L0/*.json')):
    n = os.path.basename(f)[:-5]
    r = {'probe': n}
    for L in LS:
        J = json.load(open(f'{D}L{L}/{n}.json'))
        d = J['res']['dec'][0]
        cats = [arm_cat(J, a) for a in d['arms']]
        comp = d.get('comp') or []
        conn = [c for c, k in zip(cats, comp[1:]) if comp and comp[0] >= 0 and k == comp[0]]
        r['case'] = J['case'][:26]; r['role'] = J['role']
        r[f'ext{L}'] = round(d.get('sepExt', 0), 1)
        r[f'arms{L}'] = ' '.join(cats)
        r[f'conn{L}'] = ' '.join(conn)
        r[f'dec{L}'] = d['kind'] + (('/' + d['alone']) if d.get('alone') else '')
        r[f'out{L}'] = J['res']['outcome'] + ('' if J['res']['outcome'] != OK.get(J['role']) else ' ok')
        r['as it is'] = J['base']['outcome']
    rows.append(r)
t = pd.DataFrame(rows)
pd.set_option('display.width', 260); pd.set_option('display.max_colwidth', 40)
for L in LS:
    print(f'\nL = {L}')
    print(t[['probe', 'case', 'role', f'ext{L}', f'arms{L}', f'conn{L}', f'dec{L}', f'out{L}', 'as it is']].to_string(index=False))
print('\nsummary (probes):')
for L in LS:
    own = t[f'arms{L}'].str.split().apply(lambda x: 'own' in x)
    ownc = t[f'conn{L}'].str.split().apply(lambda x: 'own' in x)
    ok = t[f'out{L}'].str.endswith(' ok')
    print(f'  L {L}: own arm found {own.sum()}, own arm connected {ownc.sum()}, right {ok.sum()} of {len(t)};',
          t[f'dec{L}'].value_counts().to_dict())
print('  tracer as it is right:', sum(o == OK.get(r) for o, r in zip(t['as it is'], t.role)))
