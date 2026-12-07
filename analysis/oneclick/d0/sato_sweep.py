"""D0: Sato-style measure against ours with a threshold relative to the trace's reference (the median of the measure at the 10 trace
points before the entry, as salRef): CONNECT_FRAC 0 ... 0.4. Per measure and threshold: crossings where the entry reaches its own
arm (d0/sato a-f, of 6) and dark joins whose void stays a wall (dj b-f, target not connected, of 5; dj a's target is on a noise
ridge connected already, dj g, h are joins onto a touching filament)."""
import os, json
import numpy as np, pandas as pd
from satolib import load_tube, ours, sato, components, arm_cat

D = os.path.dirname(os.path.abspath(__file__)) + '/sato/'
CROSS = list('abcdef'); WALL = [('djb', 0), ('djc', 0), ('djd', 1), ('dje', 0), ('djf', 0)]
MEAS = [('ours', ours), ('sato 0.25', lambda L: sato(L, 0.25)), ('sato 0.5', lambda L: sato(L, 0.5)),
        ('sato 0.25 g.5', lambda L: sato(L, 0.25, 0.5, 0.5))]
FR = [0, 0.05, 0.1, 0.2, 0.3, 0.4]

def prep(n, k):
    J = json.load(open(D + n + '.json')); d = J['res']['dec'][k]
    V, L, dmin, mn = load_tube(J, d)
    vox = np.array(J['vox'])
    R = np.array(J['res']['p']); i0 = int(np.argmin(((R - np.array(d['p0'])) ** 2).sum(1)))
    ref = [np.round(q / vox).astype(int) - mn for q in R[max(0, i0 - 10):i0 + 1]]
    ref = [(g[2], g[1], g[0]) for g in ref if all(0 <= g[a] < V.shape[2 - a] for a in range(3))]
    return J, d, L, dmin <= J['rtube'] + 0.5, mn, vox, ref

rows = []
for n, k in [(c, 0) for c in CROSS] + WALL:
    J, d, L, inside, mn, vox, ref = prep(n, k)
    cats = [arm_cat(J, a) for a in d['arms']]
    for name, f in MEAS:
        M = f(L)
        r = np.median([M[i] for i in ref])
        for fr in FR:
            ok = inside & (M > fr * r)
            if n in CROSS:
                c, _ = components(ok, [d['p0']] + [a for a, x in zip(d['arms'], cats) if x == 'own'], vox, mn)
                good = c[0] >= 0 and any(x == c[0] for x in c[1:])
            else:
                c, _ = components(ok, [d['p0'], d['target']], vox, mn)
                good = not (c[0] >= 0 and c[0] == c[1])
            rows.append({'measure': name, 'frac': fr, 'set': 'crossing reached' if n in CROSS else 'wall kept', 'ok': good, 'ex': n,
                         'ref': r, 'salRef': d['salRef']})
t = pd.DataFrame(rows)
p = t.pivot_table(index=['measure', 'frac'], columns='set', values='ok', aggfunc='sum')
p.columns = [f'{c} (of {6 if c.startswith("cross") else 5})' for c in p.columns]
print(p.astype(int).to_string())
print('\nwhich fail (measure, frac: examples):')
for (m, fr), q in t.groupby(['measure', 'frac']):
    bad = q[~q.ok].ex.tolist()
    print(f'  {m:>14} {fr:>4}: {" ".join(bad)}')
q = t[(t.measure == 'ours') & (t.frac == 0)]
print('\nreference of ours (median at 10 trace points before the entry) against the resolver salRef:', (q.ref / q.salRef).round(2).tolist())
