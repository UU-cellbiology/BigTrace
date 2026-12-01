"""D0 step 2, figure: five example probes (ResolverExamples -out d0/examples), xy projection.
Known filaments (own blue, other orange), the tracer as it is (grey) and with the resolver (black), and every decision of the
resolver: entry (x), separation point (square), arms (triangles), where the trace continued (star)."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt

D = os.path.dirname(os.path.abspath(__file__)) + '/'
OWN, OTHER, GREY = '#257de0', '#f47230', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False, 'axes.linewidth': 0.6,
                     'xtick.major.width': 0.6, 'ytick.major.width': 0.6, 'xtick.major.size': 2, 'ytick.major.size': 2})

PANELS = [
    ('a', 'Ending on another (A)'),
    ('b', 'Single filament, its end (A)'),
    ('c', 'Empty gap, crossing beyond (A)'),
    ('d', 'Kissing pair at 3 SDs (D2)'),
    ('e', 'Crossing in z (A)'),
]
LABEL_OFFSETS = {'d': [(3, 4), (-4, 6), (4, -9), (4, -9)]}

def own_set(J):
    own = {J['fil']}
    if J['role'] == 'BRIDGE':
        own.add(J['cont'])
        own |= {k for k, f in enumerate(J['fils']) if f['ownPath']}
    return own

fig = plt.figure(figsize=(7.2, 5.0))
gs = fig.add_gridspec(2, 3, height_ratios=[1, 0.8])
axs = [fig.add_subplot(gs[0, 0]), fig.add_subplot(gs[0, 1]), fig.add_subplot(gs[0, 2]), fig.add_subplot(gs[1, 0:2]), fig.add_subplot(gs[1, 2])]
for ax, (name, title) in zip(axs, PANELS):
    J = json.load(open(D + 'examples/' + name + '.json'))
    own = own_set(J)
    psf = np.array(J['psf'])
    for k, f in enumerate(J['fils']):
        P = np.array(f['p'])
        ax.plot(P[:, 0], P[:, 1], color=OWN if k in own else OTHER, lw=4, alpha=0.35, solid_capstyle='round', zorder=1)
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    ax.plot(B[:, 0], B[:, 1], color='0.45', lw=0.9, ls=(0, (3, 1.5)), zorder=2)
    ax.plot(R[:, 0], R[:, 1], color='k', lw=0.9, zorder=3)
    ax.plot(R[0, 0], R[0, 1], 'o', ms=3.5, mfc='w', mec='k', mew=0.8, zorder=5)
    ax.plot(R[-1, 0], R[-1, 1], 's', ms=3, color='k', zorder=5)
    ax.plot(B[-1, 0], B[-1, 1], 's', ms=3, mfc='w', mec='0.45', mew=0.8, zorder=4)
    pts = [B[:, :2], R[:, :2]]
    for i, d in enumerate(J['res']['dec']):
        p0, pS = np.array(d['p0']), np.array(d['pS'])
        A = np.array(d['arms']) if d['arms'] else np.zeros((0, 6))
        ax.plot(p0[0], p0[1], 'x', ms=4.5, mew=1.0, color='k', zorder=6)
        ax.plot(pS[0], pS[1], 's', ms=3.2, mfc='none', mec='k', mew=0.6, zorder=6)
        for j, a in enumerate(A):
            ax.plot(a[0], a[1], '^', ms=3.2, mfc='w' if j != d['arm'] else 'k', mec='k', mew=0.6, zorder=6)
        if d['target'] is not None:
            tg = np.array(d['target'])
            ax.plot(tg[0], tg[1], '*', ms=6, color='k', zorder=7)
            ax.plot([p0[0], tg[0]], [p0[1], tg[1]], color='k', lw=0.4, ls=':', zorder=2)
        off = LABEL_OFFSETS.get(name, [(3, 3)] * 9)[i]
        ax.annotate(f"{i + 1} {d['kind'].lower()}", (p0[0], p0[1]), xytext=off, textcoords='offset points', fontsize=6)
        pts.append(np.vstack([p0[:2], pS[:2]] + ([A[:, :2]] if len(A) else [])))
    allp = np.vstack(pts)
    lo, hi = allp.min(0) - 6, allp.max(0) + 6
    if name == 'd':
        ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1] - 4, hi[1] + 4)
    else:
        c, h = (lo + hi) / 2, max(hi - lo) / 2
        ax.set_xlim(c[0] - h, c[0] + h); ax.set_ylim(c[1] - h, c[1] + h)
    ax.set_aspect('equal', adjustable='box')
    ax.set_xlabel('x (units)')
    ax.set_title(title, fontsize=7, loc='left')
    ax.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-22, 6), textcoords='offset points', fontsize=9, fontweight='bold', va='bottom')
    top = name == 'c'
    ax.text(0.03, 0.97 if top else 0.02, f"as it is: {J['base']['outcome']}\nresolver: {J['res']['outcome']}", transform=ax.transAxes, fontsize=6,
            va='top' if top else 'bottom')
for a in (axs[0], axs[3]): a.set_ylabel('y (units)')
from matplotlib.lines import Line2D
h = [Line2D([], [], color=OWN, lw=4, alpha=0.35), Line2D([], [], color=OTHER, lw=4, alpha=0.35),
     Line2D([], [], color='0.45', lw=0.9, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.9),
     Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec='k'), Line2D([], [], marker='x', ls='', ms=4.5, color='k'),
     Line2D([], [], marker='s', ls='', ms=3.2, mfc='none', mec='k'), Line2D([], [], marker='^', ls='', ms=3.2, mfc='w', mec='k'),
     Line2D([], [], marker='^', ls='', ms=3.2, color='k'), Line2D([], [], marker='*', ls='', ms=6, color='k')]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'with the resolver', 'click', 'entry (trigger)',
               'separation point', 'arm', 'arm taken', 'trace continues'], ncol=5, fontsize=6, frameon=False,
           loc='lower center', bbox_to_anchor=(0.5, 0.0), handlelength=1.6, columnspacing=1.0)
fig.subplots_adjust(left=0.07, right=0.99, top=0.95, bottom=0.17, wspace=0.3, hspace=0.35)
fig.savefig(D + 'examples/d0_examples.png', dpi=300)
fig.savefig(D + 'examples/d0_examples.pdf')
print('written')
