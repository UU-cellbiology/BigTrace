"""Whole-path turning cost of the tube paths of one decision (2026-12-14): the path from i to j (ends included) resampled every 0.25 SDs,
smoothed over `sm` SDs (ends kept), cut into chords of `seg` SDs; cost = (bend from i's inward direction onto the first chord + the turns
between successive chords + bend from the last chord onto j's outward direction) / 2, deg. Usage: whole_path.py trace.json dir dec"""
import json, sys
import numpy as np
J, DIR, DEC = sys.argv[1], int(sys.argv[2]) - 1, int(sys.argv[3]) - 1
j = json.load(open(J)); psf = np.array(j['sigma']) * np.array(j['vox']); dc = j['dirs'][DIR]['dec'][DEC]
def ang(a, b):
    na, nb = np.linalg.norm(a), np.linalg.norm(b)
    return np.nan if na == 0 or nb == 0 else np.degrees(np.arccos(np.clip(np.dot(a, b) / (na * nb), -1, 1)))
def resample(P, step):
    d = np.sqrt((((P[1:] - P[:-1]) / psf) ** 2).sum(1)); s = np.concatenate([[0], np.cumsum(d)])
    t = np.arange(0, s[-1] + 1e-9, step)
    if t[-1] < s[-1] - 1e-6: t = np.append(t, s[-1])
    return np.stack([np.interp(t, s, P[:, k]) for k in range(3)], 1), s[-1]
def whole(P, di, dk, sm, seg):
    Q, L = resample(P, 0.25); w = int(round(sm / 0.25)) | 1
    if len(Q) > w:
        S = Q.copy(); h = w // 2
        for c in range(3): S[h:-h, c] = np.convolve(Q[:, c], np.ones(w) / w, mode='valid')
        Q = S
    n = max(1, int(round(L / seg))); idx = np.linspace(0, len(Q) - 1, n + 1).round().astype(int)
    ch = [Q[idx[k + 1]] - Q[idx[k]] for k in range(n)]
    t = ang(-di, ch[0]) + sum(ang(ch[k], ch[k + 1]) for k in range(n - 1)) + ang(ch[-1], dk)
    return t / 2, L
nodes = [(np.array(dc['p0']), -np.array(dc['t0']))] + [(np.array(a[:3]), np.array(a[3:6])) for a in dc['arms']]
name = lambda i: 'E' if i == 0 else f'a{i - 1}'
print(f"{dc['kind']} {dc['why']} entry {np.round(np.array(dc['p0']) / j['vox'][0], 1)} heading {np.round(dc['t0'], 2)}, taken a{dc['arm']}")
print('pair    chord   whole(sm1,seg1) whole(sm2,seg1) whole(sm2,seg2)   len')
for q in dc['pairs']:
    i, k = q['i'], q['j']; (pi, di), (pk, dk) = nodes[i], nodes[k]
    P = np.vstack([pi, np.array(q['path']), pk])
    r = [whole(P, di, dk, sm, sg) for sm, sg in [(1, 1), (2, 1), (2, 2)]]
    print(f"{name(i)}-{name(k)}  {q['cost']:6.1f}   {r[0][0]:8.1f}        {r[1][0]:8.1f}        {r[2][0]:8.1f}     {r[0][1]:5.1f}")

# deviation from the Hermite curve: the cubic Hermite from i (tangent: i's inward direction) to j (tangent: j's outward direction), tangents
# scaled by the chord; mean and max over the curve of the distance to the nearest path point (SDs per axis)
def herm_dev(P, pi, di, pk, dk):
    c = np.linalg.norm(pk - pi); t = np.linspace(0, 1, 41)[:, None]
    m0, m1 = -di / np.linalg.norm(di) * c, dk / np.linalg.norm(dk) * c
    H = (2*t**3 - 3*t**2 + 1) * pi + (t**3 - 2*t**2 + t) * m0 + (-2*t**3 + 3*t**2) * pk + (t**3 - t**2) * m1
    Q, _ = resample(P, 0.25)
    d = np.sqrt(((((H[:, None, :] - Q[None]) / psf) ** 2).sum(2))).min(1)
    return d.mean(), d.max()
print('\npair    chord   Hermite deviation mean / max (SD)')
for q in dc['pairs']:
    i, k = q['i'], q['j']; (pi, di), (pk, dk) = nodes[i], nodes[k]
    P = np.vstack([pi, np.array(q['path']), pk]); a, b = herm_dev(P, pi, di, pk, dk)
    print(f"{name(i)}-{name(k)}  {q['cost']:6.1f}   {a:5.2f} / {b:5.2f}")
