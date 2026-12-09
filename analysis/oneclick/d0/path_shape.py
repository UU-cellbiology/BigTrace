"""D0: the shape of the path through the tube from the entry to each arm (first decision), against the pair cost. Run:
  ResolverBench -snr 0,3,6 -perclick -preset -paths -out d0/paths/res   (the decisions identical to d0/default/res)
paths.csv: one row per arm of the first decision, with its label (own, other, back, noise), the entry's pair cost with it, and the
cheapest path from the entry through the tube (TubeConnectivity.path; saliency/tubeness only, no directions), empty if not connected.

Path measures (lengths in PSF SDs per axis; angles in degrees, physical space as the pair cost):
  len_sd      length of the path (from the entry point p0)
  ratio       length / chord (p0 to the arm)
  leave       angle between the entry heading t0 and the path's first 1.5 SDs: a /\\ turn at the entry is near 180
  arrive      angle between the path's last 1.5 SDs and the arm's outward direction
  path_cost   (leave + arrive) / 2: the pair cost with the path's ends in place of the chord
  max_turn    largest turn between successive 1 SD chords inside the path (smoothed over 1 SD)
  tot_turn    sum of those turns
Writes d0/paths/arms.csv (one row per arm with the measures)."""
import os, sys
import numpy as np
import pandas as pd
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from d0lib import grp, KEY

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/'
D = ROOT + 'd0/paths/'
PSF = {'A': np.array([2., 2., 2.]), 'D2': np.array([2., 2., 6.])}
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 40)


def ang(a, b):
    na, nb = np.linalg.norm(a), np.linalg.norm(b)
    if na == 0 or nb == 0:
        return np.nan
    return np.degrees(np.arccos(np.clip(np.dot(a, b) / (na * nb), -1, 1)))


def resample(P, psf, step):
    """P (n x 3, physical) at arc steps of `step` SDs (arc measured in SDs per axis); returns physical points"""
    d = np.sqrt((((P[1:] - P[:-1]) / psf) ** 2).sum(1))
    s = np.concatenate([[0], np.cumsum(d)])
    if s[-1] < 1e-9:
        return P[:1], 0.0
    t = np.arange(0, s[-1] + 1e-9, step)
    if t[-1] < s[-1] - 1e-6:
        t = np.append(t, s[-1])
    return np.stack([np.interp(t, s, P[:, k]) for k in range(3)], 1), s[-1]


def measures(r):
    psf = PSF[r.dataset]
    p0 = np.array([r.p0x, r.p0y, r.p0z]); t0 = np.array([r.t0x, r.t0y, r.t0z])
    a = np.array([r.ax, r.ay, r.az]); da = np.array([r.adx, r.ady, r.adz])
    out = dict(chord_sd=float(np.sqrt((((a - p0) / psf) ** 2).sum())))
    if not r.connected or not isinstance(r.path, str) or not r.path:
        return out
    P = np.array([[float(v) for v in q.split()] for q in r.path.split(';')])
    P = np.vstack([p0, P])
    Q, L = resample(P, psf, 0.25)
    # smooth over 1 SD (5 points at 0.25 SD), ends kept
    if len(Q) >= 5:
        k = np.ones(5) / 5
        S = Q.copy()
        for c in range(3):
            S[2:-2, c] = np.convolve(Q[:, c], k, mode='valid')
        Q = S
    i15 = min(len(Q) - 1, 6)
    leave = ang(t0, Q[i15] - Q[0])
    arrive = ang(Q[-1] - Q[max(0, len(Q) - 1 - 6)], da)
    turns = []
    for i in range(4, len(Q) - 4, 4):
        turns.append(ang(Q[i] - Q[i - 4], Q[i + 4] - Q[i]))
    turns = [x for x in turns if not np.isnan(x)]
    out.update(len_sd=L, ratio=L / out['chord_sd'] if out['chord_sd'] > 0 else np.nan, leave=leave, arrive=arrive,
               path_cost=(leave + arrive) / 2, max_turn=max(turns) if turns else 0.0, tot_turn=sum(turns))
    return out


def load():
    f = D + 'res/paths.csv'
    df = pd.read_csv(f, keep_default_na=False, na_values=['NaN'], low_memory=False)
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe', 'connected', 'arm', 'choice', 'arm_final', 'stepper_arm']:
        df[c] = df[c].astype(int)
    M = pd.DataFrame([measures(r) for r in df.itertuples()])
    df = pd.concat([df.drop(columns=['path']), M], axis=1)
    df['grp'] = df.apply(grp, axis=1)
    df['taken'] = (df.arm == df.arm_final) & df.kind.isin(['ARM', 'KEEP'])
    return df


def main():
    df = load()
    df.to_csv(D + 'arms.csv', index=False)
    con = df[df.connected == 1]
    print('first decisions', df.groupby(KEY).ngroups, ' arms', len(df), ' connected to the entry', len(con))
    MS = ['pair_cost', 'path_cost', 'leave', 'arrive', 'max_turn', 'tot_turn', 'ratio', 'len_sd']

    print('\nmedian measures of the connected arms by label:')
    print(con.groupby('cat')[MS].median().round(1).to_string())

    # PASS decisions with a connected own arm and a connected other arm: does the own arm score better than the best other?
    rows = []
    for k, g in con[con.role == 'PASS'].groupby(KEY):
        own, oth = g[g.cat == 'own'], g[g.cat == 'other']
        if own.empty or oth.empty:
            continue
        r = dict(grp=g.grp.iloc[0], margin=g.margin.iloc[0], wrong=bool(g[g.taken].cat.eq('other').any()))
        for m in MS:
            r[m] = own[m].min() < oth[m].min()
        rows.append(r)
    W = pd.DataFrame(rows)
    print('\nPASS decisions with own and other arm connected (n=%d): %% where the own arm scores lower than every other arm'
          % len(W))
    for lab, s in [('all', W), ('near tie (margin < 10)', W[W.margin < 10]), ('joined an other arm', W[W.wrong])]:
        print(f'{lab:24s} n={len(s):4d}  ' + '  '.join(f'{m} {100 * s[m].mean():5.1f}' for m in MS))
    print('\nby situation (all):')
    print(W.groupby('grp')[MS].mean().mul(100).round(0).assign(n=W.groupby('grp').size()).to_string())

    # the arm taken: right (own for PASS) or wrong (other), its shape
    tk = con[con.taken]
    tk = tk.assign(ok=np.where(tk.role == 'PASS', tk.cat == 'own', False))
    print('\narm taken (connected), median measures, by right/wrong:')
    print(tk.groupby(['role', 'ok'])[MS].median().round(1).assign(n=tk.groupby(['role', 'ok']).size()).to_string())
    print('\narm taken, share with leave > 90 deg (a turn back at the entry), by role and label:')
    print(tk.assign(back=tk.leave > 90).groupby(['role', 'cat']).back.agg(['mean', 'sum', 'size']).round(3).to_string())


if __name__ == '__main__':
    main()
