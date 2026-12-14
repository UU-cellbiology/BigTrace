"""Shapes of the cheapest tube paths between the entry and the arms (and between arms) of one decision, from a OneClickReplay -paths
JSON (2026-12-14). Measures as analysis/oneclick/d0/path_shape.py (lengths in PSF SDs per axis, angles in degrees), for the path
from i to j: leave = angle between i's inward direction (-d_i; the entry's heading) and the path's first 1.5 SDs, arrive = angle
between its last 1.5 SDs and j's outward direction, path_cost = (leave + arrive) / 2, max_turn / tot_turn = turns between
successive 1 SD chords inside the path (smoothed over 1 SD), ratio = length / chord.
Usage: pair_paths.py trace.json dir dec [psf_x psf_y psf_z (physical)]"""
import json, sys
import numpy as np
J, DIR, DEC = sys.argv[1], int(sys.argv[2]) - 1, int(sys.argv[3]) - 1
j = json.load(open(J)); psf = np.array([float(v) for v in sys.argv[4:7]]) if len(sys.argv) > 6 else np.array(j['sigma']) * np.array(j['vox'])
dc = j['dirs'][DIR]['dec'][DEC]
def ang(a, b):
    na, nb = np.linalg.norm(a), np.linalg.norm(b)
    return np.nan if na == 0 or nb == 0 else np.degrees(np.arccos(np.clip(np.dot(a, b) / (na * nb), -1, 1)))
def resample(P, step):
    d = np.sqrt((((P[1:] - P[:-1]) / psf) ** 2).sum(1)); s = np.concatenate([[0], np.cumsum(d)])
    t = np.arange(0, s[-1] + 1e-9, step)
    if t[-1] < s[-1] - 1e-6: t = np.append(t, s[-1])
    return np.stack([np.interp(t, s, P[:, k]) for k in range(3)], 1), s[-1]
nodes = [(np.array(dc['p0']), -np.array(dc['t0']))] + [(np.array(a[:3]), np.array(a[3:6])) for a in dc['arms']]
name = lambda i: 'E' if i == 0 else f'a{i - 1}'
print(f"decision {dc['kind']} {dc['why']}, entry {np.round(np.array(dc['p0']) / j['vox'][0], 1)}, arm taken a{dc['arm']}")
print(f"{'pair':7s} {'cost':>6s} {'p_cost':>6s} {'leave':>6s} {'arrive':>6s} {'maxturn':>7s} {'totturn':>7s} {'ratio':>5s} {'len':>5s}")
rows = []
for q in dc['pairs']:
    i, k = q['i'], q['j']; (pi, di), (pk, dk) = nodes[i], nodes[k]
    P = np.vstack([pi, np.array(q['path']), pk]); Q, L = resample(P, 0.25)
    if len(Q) >= 5:
        S = Q.copy()
        for c in range(3): S[2:-2, c] = np.convolve(Q[:, c], np.ones(5) / 5, mode='valid')
        Q = S
    i15 = min(len(Q) - 1, 6)
    leave = ang(-di, Q[i15] - Q[0]); arrive = ang(Q[-1] - Q[max(0, len(Q) - 7)], dk)
    turns = [t for t in (ang(Q[m] - Q[m - 4], Q[m + 4] - Q[m]) for m in range(4, len(Q) - 4, 4)) if not np.isnan(t)]
    chord = np.sqrt((((pk - pi) / psf) ** 2).sum())
    r = dict(pair=f'{name(i)}-{name(k)}', cost=q['cost'], path_cost=(leave + arrive) / 2, leave=leave, arrive=arrive,
             max_turn=max(turns) if turns else 0, tot_turn=sum(turns), ratio=L / chord, len=L)
    rows.append(r)
    print(f"{r['pair']:7s} {r['cost']:6.1f} {r['path_cost']:6.1f} {leave:6.1f} {arrive:6.1f} {r['max_turn']:7.1f} {r['tot_turn']:7.1f} {r['ratio']:5.2f} {L:5.1f}")
json.dump(rows, open(J.replace('.json', f'_d{DIR + 1}j{DEC + 1}_pairs.json'), 'w'))
