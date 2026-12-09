"""D0: the paths through the tube from the entry to every arm of the first decision (FilamentResolver.bArmPaths), over the image.
Runs: ResolverBench -snr 0,3,6 -perclick -preset -tube -paths -out d0/paths/res (paths.csv; measures: path_shape.py -> arms.csv);
ResolverExamples -eig -perclick -preset -out d0/paths/ex (specs in d0/paths/specs.txt; image, filaments, trace).
Maximum projection (xz for crossings in z) around the first decision's tube; known filaments dotted (own blue, other orange); the trace
with the resolver (black, thin); the stretch (blue band), the entry (x) and its heading (arrow); the path to each arm connected to the
entry (own blue, other orange, other labels grey; the arm taken thick) and the arms (triangles, filled = taken). Per arm the pair cost
(chord) and the path's cost (leave + arrive) / 2, largest turn and total turning (degrees)."""
import os, json, sys
import numpy as np, pandas as pd, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from d0lib import KEY

D = os.path.dirname(os.path.abspath(__file__)) + '/paths/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
OWN, OTHER, GREY = '#257de0', '#f47230', '#bdbdbd'
COL = {'own': OWN, 'other': OTHER}
CASES = [('a', 'Crossing 45°, 1:2 (dim filament)\nA, SNR 3: joins the other'),
         ('b', 'Crossing in z, 30°\nD2, SNR 3, xz: most twisted own path'),
         ('c', 'Passing contact 15°\nA, SNR 3: keeps the other (near tie)'),
         ('d', 'Bending crossing\nA, SNR 3: joins the other')]


def key_of(spec):
    n, ds, fam, cfg, p1, p2, var, snr, seed, probe = spec.split(':')
    return dict(family=fam, config=cfg, p1=round(float(p1), 5), p2=round(float(p2), 5), variant=var, dataset=ds,
                snr=round(float(snr), 5), seed=int(seed), probe=int(probe))


def panel(ax, J, A, R, letter, title):
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    xz = J['case'].startswith(('cross_xz', 'pass_z', 'contact_xz'))
    a2 = 2 if xz else 1
    M = np.array(J['mipxz'] if xz else J['mip'])
    d = J['res']['dec'][0]
    St = np.array(d['stretch'])
    lo = [St[:, 0].min() - (R + 2) * psf[0], St[:, a2].min() - (R + 2) * psf[a2]]
    hi = [St[:, 0].max() + (R + 2) * psf[0], St[:, a2].max() + (R + 2) * psf[a2]]
    sub = M[max(0, int(lo[1] / vox[a2])):int(hi[1] / vox[a2]) + 1, max(0, int(lo[0] / vox[0])):int(hi[0] / vox[0]) + 1]
    ax.imshow(M, cmap='gray_r', origin='lower', interpolation='nearest', aspect='equal', vmin=np.percentile(sub, 5),
              vmax=np.percentile(sub, 99.5), extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[a2], (M.shape[0] - 0.5) * vox[a2]))
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        ax.plot(F[:, 0], F[:, a2], color=OWN if kf == J['fil'] else OTHER, lw=0.9, ls=(0, (1, 1.5)), zorder=2)
    T = np.array(J['res']['p'])
    ax.plot(T[:, 0], T[:, a2], color='k', lw=0.6, zorder=4)
    ax.plot(St[:, 0], St[:, a2], color=OWN, lw=2.2, alpha=0.35, solid_capstyle='round', zorder=3)
    p, t = np.array(d['p0']), np.array(d['t0'])
    ax.plot(p[0], p[a2], 'x', ms=5, mew=1.0, color='k', zorder=8)
    ax.annotate('', xy=(p[0] + 6 * t[0], p[a2] + 6 * t[a2]), xytext=(p[0], p[a2]),
                arrowprops=dict(arrowstyle='-|>', color='k', lw=0.7, mutation_scale=6), zorder=8)
    lines = []
    for r in A.itertuples():
        c = COL.get(r.cat, GREY)
        if r.connected and isinstance(r.path, str) and r.path:
            P = np.vstack([p, np.array([[float(v) for v in q.split()] for q in r.path.split(';')])])
            ax.plot(P[:, 0], P[:, a2], color=c, lw=1.6 if r.taken else 0.9, zorder=6 if r.taken else 5)
        ax.plot(r.ax, [r.ay, r.ay, r.az][a2], '^', ms=4, mec=c, mfc=c if r.taken else 'w', mew=0.8, zorder=7)
        lines.append(f'{r.cat}{" (taken)" if r.taken else ""}: chord {r.pair_cost:.0f}, path {r.path_cost:.0f}, '
                     f'max {r.max_turn:.0f}, total {r.tot_turn:.0f}' if r.connected else f'{r.cat}: not connected')
    ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1], hi[1]); ax.set_xticks([]); ax.set_yticks([])
    ax.plot([lo[0] + 2, lo[0] + 2 + 5 * psf[0]], [lo[1] + 2] * 2, color='k', lw=1.5, zorder=9)
    ax.set_title(title, fontsize=5.8, loc='left')
    ax.text(0.0, -0.02, '\n'.join(lines), transform=ax.transAxes, fontsize=4.8, va='top')
    ax.annotate(letter, xy=(0, 1), xycoords='axes fraction', xytext=(-9, 16), textcoords='offset points', fontsize=9,
                fontweight='bold')


def main():
    raw = pd.read_csv(D + 'res/paths.csv', low_memory=False)
    raw['variant'] = raw.variant.fillna('').astype(str)
    for c in ['p1', 'p2', 'snr']:
        raw[c] = raw[c].astype(float).round(5)
    arms = pd.read_csv(D + 'arms.csv', low_memory=False)
    arms['variant'] = arms.variant.fillna('').astype(str)
    for c in ['p1', 'p2', 'snr']:
        arms[c] = arms[c].astype(float).round(5)
    df = arms.merge(raw[KEY + ['arm', 'path']], on=KEY + ['arm'])
    specs = {s.split(':')[0]: s for s in open(D + 'specs.txt').read().split()}
    fig, axs = plt.subplots(1, 4, figsize=(7.2, 2.9))
    for ax, (n, title) in zip(axs, CASES):
        J = json.load(open(D + f'ex/{n}.json'))
        k = key_of(specs[n])
        A = df
        for c, v in k.items():
            A = A[A[c] == v]
        assert len(A), n
        p0 = J['res']['dec'][0]['p0']
        assert np.allclose(p0, [A.p0x.iloc[0], A.p0y.iloc[0], A.p0z.iloc[0]], atol=1e-3), (n, p0)
        panel(ax, J, A, 7.5, n, title)
    fig.subplots_adjust(left=0.03, right=0.99, top=0.84, bottom=0.25, wspace=0.12)
    for ext in ('png', 'pdf'):
        fig.savefig(D + f'd0_paths.{ext}', dpi=300)


if __name__ == '__main__':
    main()
