"""D1 synthetic set: the 11 shallow crossings (cross_xy 15 deg, PASS) traced right before the additions of 2026-12-14 and wrong with
them (ResolverBench d1/synth/before vs today). Traces from ResolverExamples -preset [-salreftrail false -sepmax 0 -salfrac 0.5
-borderjunction false -holdjoin NaN -keeptoshell false] -out d1/synth/xlosses/before|today (specs in d1/synth/xlosses/specs.txt).
Per case two panels, before (left) and today (right): maximum projection along z, the filaments (own blue, other orange, dotted), the
tracer alone (grey dashed), the trace with the resolver (black), every decision's stretch (blue band) with its entry (x, numbered) and
heading (arrow), arms (open triangles), the click (square); scale bar 5 SDs.
Other sets: synth_xlosses_fig.py dir run_a label_a run_b label_b "title" (dir under d1/synth, with specs.txt and one folder per run)."""
import os, json, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt

A = sys.argv[1:] if len(sys.argv) > 1 else ['xlosses', 'before', 'before', 'today', 'today',
                                              'Shallow crossings (15°, xy) right before 2026-12-14, wrong with its additions; scale bar 5 SDs']
D = os.path.dirname(os.path.abspath(__file__)) + '/synth/' + A[0] + '/'
RA, LA, RB, LB, TITLE = A[1:6]
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
OWN, OTHER = '#257de0', '#f47230'
CASES = [l for l in open(D + 'specs.txt').read().split()]


def panel(ax, J, title, lab, lim):
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    M = np.array(J['mip'])
    lo, hi = lim
    sub = M[max(0, int(lo[1] / vox[1])):int(hi[1] / vox[1]) + 1, max(0, int(lo[0] / vox[0])):int(hi[0] / vox[0]) + 1]
    ax.imshow(M, cmap='gray_r', origin='lower', interpolation='nearest', aspect='equal', vmin=np.percentile(sub, 5),
              vmax=np.percentile(sub, 99.5), extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[1], (M.shape[0] - 0.5) * vox[1]))
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        ax.plot(F[:, 0], F[:, 1], color=OWN if kf == J['fil'] else OTHER, lw=1.0, ls=(0, (1, 1.5)), zorder=2)
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    ax.plot(B[:, 0], B[:, 1], color='0.5', lw=1.0, ls=(0, (3, 1.5)), zorder=4)
    ax.plot(R[:, 0], R[:, 1], color='k', lw=0.9, zorder=5)
    ax.plot(R[0, 0], R[0, 1], 's', ms=3, color='k', zorder=6)
    txt = []
    for i, d in enumerate(J['res']['dec']):
        St = np.array(d['stretch'])
        L = np.sum(np.linalg.norm(np.diff(St, axis=0) / psf, axis=1)) if len(St) > 1 else 0
        txt.append(f"{i + 1} {d['kind']} ({d['why']}), stretch {L:.1f} SD")
        if d['kind'] == 'KEEP' and d['why'] == 'stall':
            continue
        ax.plot(St[:, 0], St[:, 1], color=OWN, lw=2.2, alpha=0.45, solid_capstyle='round', zorder=6)
        p, t = np.array(d['p0']), np.array(d['t0'])
        ax.plot(p[0], p[1], 'x', ms=4, mew=0.9, color='k', zorder=7)
        ax.annotate(str(i + 1), (p[0], p[1]), xytext=(-5, 3), textcoords='offset points', fontsize=5, zorder=9)
        ax.annotate('', xy=(p[0] + 6 * t[0], p[1] + 6 * t[1]), xytext=(p[0], p[1]),
                    arrowprops=dict(arrowstyle='-|>', color='k', lw=0.6, mutation_scale=5), zorder=8)
        for a in d['arms']:
            ax.plot(a[0], a[1], '^', ms=3.2, mfc='w', mec='k', mew=0.6, zorder=7)
    ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1], hi[1]); ax.set_xticks([]); ax.set_yticks([])
    ax.plot([lo[0] + 2, lo[0] + 2 + 5 * psf[0]], [lo[1] + 2] * 2, color='k', lw=1.5, zorder=8)
    if title:
        ax.set_title(title, fontsize=5.6, loc='left')
    ax.text(0.0, -0.03, f"{lab}: {J['res']['outcome']}\n" + '\n'.join(txt), transform=ax.transAxes, fontsize=4.6, va='top')


NR = (len(CASES) + 2) // 2
fig = plt.figure(figsize=(7.2, 1.5 * NR))
gs = fig.add_gridspec(NR, 5, width_ratios=[1, 1, 0.06, 1, 1], hspace=0.62, wspace=0.04, left=0.01, right=0.99, top=0.95, bottom=0.05)
for k, spec in enumerate(CASES):
    n, ds, fam, cfg, p1, p2, var, snr, seed, probe = spec.split(':')
    Jb, Jt = (json.load(open(f'{D}{r}/{n}.json')) for r in (RA, RB))
    P = np.vstack([np.array(J[w]['p']) for J in (Jb, Jt) for w in ('base', 'res')])
    psf = np.array(Jb['psf'])
    lim = ([P[:, 0].min() - 2 * psf[0], P[:, 1].min() - 4 * psf[1]], [P[:, 0].max() + 2 * psf[0], P[:, 1].max() + 4 * psf[1]])
    r, c = k // 2, 3 * (k % 2)
    title = f"{'abcdefghijk'[k]}  {ds}, {'noise-free' if float(snr) == 0 else 'SNR ' + snr}, seed {seed}, probe {probe}" + \
        ('' if A[0] == 'xlosses' else f", {cfg} {p1}°")
    panel(fig.add_subplot(gs[r, c]), Jb, title, LA, lim)
    panel(fig.add_subplot(gs[r, c + 1]), Jt, '', LB, lim)
ax = fig.add_subplot(gs[NR - 1, 3:]); ax.axis('off')
from matplotlib.lines import Line2D
h = [Line2D([], [], color=OWN, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, ls=(0, (1, 1.5))), Line2D([], [], color='0.5', ls=(0, (3, 1.5))),
     Line2D([], [], color='k', lw=0.9), Line2D([], [], color=OWN, lw=2.2, alpha=0.45), Line2D([], [], marker='x', color='k', ls=''),
     Line2D([], [], marker='^', mfc='w', mec='k', ls=''), Line2D([], [], marker='s', color='k', ls='', ms=3)]
ax.legend(h, ['own filament', 'other filament', 'tracer alone', 'with the resolver', 'stretch (trigger to separation point)',
              'entry, heading', 'arm', 'click'], loc='center', fontsize=5.5, frameon=False, ncol=2)
fig.suptitle(TITLE, fontsize=7, x=0.02, ha='left')
fig.savefig(D + 'synth_' + A[0] + '.png', dpi=300)
fig.savefig(D + 'synth_' + A[0] + '.pdf')
print('written')
