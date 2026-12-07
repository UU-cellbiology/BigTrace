"""D0: would a Sato-style line measure close the gaps in the tube's saliency? Offline, per example: the components (26-neighbourhood,
inside the 10 SD tube, CONNECT_FRAC 0 = non-zero support) of the entry, the arms and (dark joins) the join target, for our saliency
(SteerableLineFilter) and for Sato et al. 1998 (as recalled; alpha 0.25, 0.5, 1). Support of Sato: l2 < 0 and l1 < |l2| / alpha.
Examples: d0/sato/<a-h> = the disconnected crossings of d0_connect_ex (first decision, connectivity on), d0/sato/dj<a-h> = the dark
joins of d0_darkjoins (the decision shown there; connectivity off). ResolverExamples -eig."""
import os, json, sys
import numpy as np, pandas as pd
from satolib import load_tube, ours, sato, components, arm_cat

D = os.path.dirname(os.path.abspath(__file__)) + '/sato/'
CASES = [(n, 0, 'crossing') for n in 'abcdefgh'] + [('dj' + n, k, 'dark join') for n, k in zip('abcdefgh', [1, 0, 0, 1, 0, 0, 0, 0])]
MEAS = [('ours', lambda L: ours(L)), ('sato 0.25', lambda L: sato(L, 0.25)), ('sato 0.5', lambda L: sato(L, 0.5)), ('sato 1', lambda L: sato(L, 1.0))]
pd.set_option('display.width', 250)

def summary(J, d, meas):
    V, L, dmin, mn = load_tube(J, d)
    inside = dmin <= J['rtube'] + 0.5
    cats = [arm_cat(J, a) for a in d['arms']]
    nodes = [d['p0']] + d['arms']
    tgt = d.get('target')
    if tgt is not None:
        nodes = nodes + [tgt]
    rows = {}
    for name, f in meas:
        M = f(L)
        ok = inside & (M > 0)
        c, lab = components(ok, nodes, np.array(J['vox']), mn)
        e = c[0]
        conn = [cats[j] for j in range(len(cats)) if e >= 0 and c[j + 1] == e]
        rows[name] = {'support': ok[inside].mean(), 'comps': len({x for x in c if x >= 0}),
                      'own conn': sum(x == 'own' for x in conn), 'own arms': sum(x == 'own' for x in cats),
                      'other conn': sum(x != 'own' for x in conn), 'other arms': sum(x != 'own' for x in cats),
                      'target conn': (e >= 0 and c[-1] == e) if tgt is not None else None}
    return rows, cats

out = []
for n, k, kind in CASES:
    J = json.load(open(D + n + '.json')); d = J['res']['dec'][k]
    rows, cats = summary(J, d, MEAS)
    tc = arm_cat(J, d['target']) if d.get('target') is not None else ''
    for m, r in rows.items():
        out.append({'ex': n, 'case': J['case'] + ' ' + J['dataset'], 'role': J['role'], 'kind': d['kind'], 'target': tc, 'measure': m, **r})
t = pd.DataFrame(out)
t['own'] = t['own conn'].astype(str) + '/' + t['own arms'].astype(str)
t['other'] = t['other conn'].astype(str) + '/' + t['other arms'].astype(str)
t['support'] = t.support.round(2)
print('connected to the entry: own arms / own arms found, other arms / other arms found; target conn: the join target (dark joins)')
print(t[['ex', 'case', 'role', 'kind', 'target', 'measure', 'support', 'comps', 'own', 'other', 'target conn']].to_string(index=False))
