"""D0: tubeness (Sato, alpha 0.5) as the line measure of the whole one-click tracer (OneClickCore.dTubenessAlpha) against the
saliency. Examples: ResolverExamples -eig -perclick -preset [-tubeness] -out d0/tub/ex_ref|ex_tub (specs in tub/specs.txt);
bench: MultiFilamentBench / ResolverBench -perclick -snr 0,3,6 [-tubeness] -> d0/tub/off_*, res_* (tubeness_cmp.py).
a: saliency and tubeness along the own filament through a 90 deg crossing (A, noise-free; eigenvalues exported with -eig),
relative to their median along the path. b, c: straight kissing pair, closest 2 SDs, A noise-free, resolver on, saliency (b) and
tubeness (c): maximum projection with the known filaments (own blue, other orange, dotted), the tracer alone (grey dashed), the
trace with the resolver (black), stretch, entry (x) and heading (arrow), arms (triangles); bottom: the Sato measure in the plane
through the entry (as in kiss_fig.py). d: the 90 deg crossing with tubeness. e: share of first decisions whose trigger included mu1."""
import os, json, sys
import numpy as np, pandas as pd, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from caseC_fig import draw, OWN, OTHER
from satolib import load_tube, ours, sato

D = os.path.dirname(os.path.abspath(__file__)) + '/tub/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
SAL, TUB = '0.6', 'k'


def clean(ax):
    ax.spines['top'].set_visible(False); ax.spines['right'].set_visible(False)
    ax.tick_params(width=0.6, length=2.5, labelsize=6)


def label(ax, s):
    ax.annotate(s, xy=(0, 1), xycoords='axes fraction', xytext=(-22, 8), textcoords='offset points', fontsize=9, fontweight='bold',
                va='bottom')


fig = plt.figure(figsize=(7.2, 3.3))
gs = fig.add_gridspec(2, 4, hspace=0.08, wspace=0.12, left=0.07, right=0.99, top=0.86, bottom=0.11, width_ratios=[1.15, 1, 1, 1])

# a: profile along the own filament through the 90 deg crossing
left = gs[:, 0].subgridspec(2, 1, hspace=0.75)
ax = fig.add_subplot(left[0])
J = json.load(open(D + 'ex_ref/e.json')); d = J['res']['dec'][0]
V, L, dmin, mn = load_tube(J, d); vox, psf = np.array(J['vox']), np.array(J['psf'])
F = np.array(J['fils'][J['fil']]['p']); G = np.array(J['fils'][1 - J['fil']]['p'])
s = np.r_[0, np.cumsum(np.sqrt((np.diff(F / psf, axis=0) ** 2).sum(1)))]
ic = int(np.argmin([np.min(((G - q) ** 2).sum(1)) for q in F]))
S0, S1 = ours(L), sato(L, 0.5)
x, y0, y1 = [], [], []
for k, q in enumerate(F):
    g = np.round(q / vox).astype(int) - mn
    if all(0 <= g[a] < V.shape[2 - a] for a in range(3)):
        x.append(s[k] - s[ic]); y0.append(S0[g[2], g[1], g[0]]); y1.append(S1[g[2], g[1], g[0]])
x, y0, y1 = np.array(x), np.array(y0), np.array(y1)
ax.plot(x, y0 / np.median(y0), color=SAL, lw=1, label='saliency')
ax.plot(x, y1 / np.median(y1), color=TUB, lw=1, label='tubeness')
ax.axvline(0, color='#bdbdbd', lw=0.6, ls=':')
ax.set_xlim(-8, 8); ax.set_ylim(0, 1.7)
ax.set_xlabel('along own filament from the crossing (SD)', fontsize=6, labelpad=1)
ax.set_ylabel('relative to median', fontsize=6)
ax.legend(fontsize=5.5, frameon=False, loc='lower left')
ax.set_title('90° crossing, A, noise-free', fontsize=5.8, loc='left')
clean(ax); label(ax, 'a')

# e: trigger reasons of the first decision
ax = fig.add_subplot(left[1])
k = ['family', 'config', 'p1', 'p2', 'variant', 'dataset', 'snr', 'seed', 'probe']
a = pd.read_csv(D + 'res_ref/decisions.csv'); b = pd.read_csv(D + 'res_tub/decisions.csv')
fams = ['crossing', 'contact', 'kiss', 'bundle']
r0 = [100 * a[a.family == f].trig_why.astype(str).str.contains('mu1').mean() for f in fams]
r1 = [100 * b[b.family == f].trig_why.astype(str).str.contains('mu1').mean() for f in fams]
xx = np.arange(len(fams))
ax.bar(xx - 0.18, r0, 0.36, color=SAL, label='saliency')
ax.bar(xx + 0.18, r1, 0.36, color=TUB, label='tubeness')
ax.set_xticks(xx); ax.set_xticklabels(fams, fontsize=6)
ax.set_ylabel('first trigger with mu1 (%)', fontsize=6)
ax.legend(fontsize=5.5, frameon=False, loc='upper right')
ax.set_ylim(0, 60)
clean(ax)
ax.annotate('e', xy=(0, 1), xycoords='axes fraction', xytext=(-22, 8), textcoords='offset points', fontsize=9, fontweight='bold',
            va='bottom')

COLS = [('b', 'ex_ref', 'a', 'Kissing pair 2 SD, A, noise-free\nsaliency', 'resolver', True),
        ('c', 'ex_tub', 'a', 'Kissing pair 2 SD, A, noise-free\ntubeness', 'resolver', True),
        ('d', 'ex_tub', 'e', '90° crossing, A, noise-free\ntubeness', 'resolver', False)]
for c, (letter, w, n, title, lab, arrow) in enumerate(COLS):
    J = json.load(open(f'{D}{w}/{n}.json'))
    ai, asx = fig.add_subplot(gs[0, c + 1]), fig.add_subplot(gs[1, c + 1])
    draw(ai, asx, J, letter, title, stretch=True, mask_sd=1.0, lab=lab)
    d = J['res']['dec'][0]
    if arrow:
        p, t = np.array(d['p0']), np.array(d['t0'])
        for axx in (ai, asx):
            axx.annotate('', xy=(p[0] + 8 * t[0], p[1] + 8 * t[1]), xytext=(p[0], p[1]),
                         arrowprops=dict(arrowstyle='-|>', color='k', lw=0.8, mutation_scale=7), zorder=8)
    ai.text(0.02, 0.98, f"trigger {d['why']}, margin {d['margin']:.1f}°, {d['kind']}", transform=ai.transAxes, fontsize=5.5,
            va='top', bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))
fig.savefig(D + 'd0_tub.png', dpi=300)
fig.savefig(D + 'd0_tub.pdf')
print('written')
