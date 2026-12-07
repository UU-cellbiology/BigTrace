"""D0: typical gap probes where the resolver without connectivity and ALONE 2 (Sato connectivity alpha 0.5 above 0.2, mask 1.0 SD)
differ; A, SNR 3, per click, 10 SD tube. ResolverExamples -perclick -rtube 10 -out d0/gapcmp/res and -eig -perclick -rtube 10
-connect 0.2 -sato 0.5 -alone 2 -masksd 1 -out d0/gapcmp/alone2 (specs in d0/gapcmp/specs.txt).
Row 1: the resolver without connectivity over the maximum projection: the known filaments (own blue, other orange, dotted), the
tracer as it is (grey dashed), the resolver's trace (black), its join (blue band), the tube (grey, projected), entry (x), arms
(triangles). Row 2: ALONE 2, same crop. Row 3: the Sato measure in the plane through the entry relative to its reference (white:
at or below 0.2), the tube (grey), the entry's component (blue outline)."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from caseC_fig import draw, OWN, OTHER
from satolib import arm_cat

D = os.path.dirname(os.path.abspath(__file__)) + '/gapcmp/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
COLS = [('a', 'Empty gap 5 SD'), ('b', 'Empty gap 10 SD, far piece offset'), ('c', 'Dim segment 0.1x, 5 SD'),
        ('d', 'Empty gap 20 SD'), ('e', 'Empty gap 20 SD, far piece\nangled, parallel decoy')]


def resolver(ax, J, box):
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    M = np.array(J['mip'])
    x0, x1, y0, y1 = box
    sub = M[max(0, int(y0 / vox[1])):int(y1 / vox[1]) + 1, max(0, int(x0 / vox[0])):int(x1 / vox[0]) + 1]
    ax.imshow(M, cmap='gray_r', origin='lower', interpolation='nearest', aspect='equal', vmin=np.percentile(sub, 5),
              vmax=np.percentile(sub, 99.5), extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[1], (M.shape[0] - 0.5) * vox[1]))
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        own = kf == J['fil'] or (J['role'] == 'BRIDGE' and kf == J['cont'])
        ax.plot(F[:, 0], F[:, 1], color=OWN if own else OTHER, lw=1.0, ls=(0, (1, 1.5)), zorder=2)
    d = J['res']['dec'][0]
    # the tube, projected along z: within rtube + 0.5 SD of the stretch in xy
    X, Y = np.meshgrid(np.linspace(x0, x1, 200), np.linspace(y0, y1, 200))
    dm = np.full(X.shape, np.inf)
    for q in d['stretch']:
        dm = np.minimum(dm, np.sqrt(((X - q[0]) / psf[0]) ** 2 + ((Y - q[1]) / psf[1]) ** 2))
    ax.contour(X, Y, dm, levels=[J['rtube'] + 0.5], colors='0.55', linewidths=0.8)
    if d.get('joinPts'):
        P = np.array(d['joinPts'])
        ax.plot(P[:, 0], P[:, 1], color=OWN, lw=2.2, alpha=0.5, solid_capstyle='round', zorder=4)
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    ax.plot(B[:, 0], B[:, 1], color='0.5', lw=1.0, ls=(0, (3, 1.5)), zorder=4)
    ax.plot(R[:, 0], R[:, 1], color='k', lw=0.9, zorder=5)
    ax.plot(d['p0'][0], d['p0'][1], 'x', ms=5, mew=1.1, color='k', zorder=7)
    for a in d['arms']:
        c = arm_cat(J, a)
        ax.plot(a[0], a[1], '^', ms=4.5, mfc=OWN if c == 'own' else OTHER if c == 'other' else 'w', mec='k', mew=0.6, zorder=7)
    ax.text(0.98, 0.98, f"as it is: {J['base']['outcome']}\nno connectivity: {J['res']['outcome']} ({d['kind']})", transform=ax.transAxes,
            fontsize=5.5, ha='right', va='top', bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))


fig = plt.figure(figsize=(7.2, 5.4))
gs = fig.add_gridspec(3, 5, hspace=0.05, wspace=0.08, left=0.02, right=0.99, top=0.92, bottom=0.08)
for k, (name, title) in enumerate(COLS):
    Jr = json.load(open(f'{D}res/{name}.json')); Ja = json.load(open(f'{D}alone2/{name}.json'))
    a0, a1, a2 = fig.add_subplot(gs[0, k]), fig.add_subplot(gs[1, k]), fig.add_subplot(gs[2, k])
    draw(a1, a2, Ja, '', '', lab=f"ALONE 2 (case {Ja['res']['dec'][0]['alone']})")
    # one crop for all three rows: the tube box and the resolver's join
    (x0, x1), (y0, y1) = a1.get_xlim(), a1.get_ylim()
    dr = Jr['res']['dec'][0]
    P = np.array([dr['p0']] + [q for q in dr.get('joinPts') or []])
    x0, x1 = min(x0, P[:, 0].min() - 6), max(x1, P[:, 0].max() + 14)
    y0, y1 = min(y0, P[:, 1].min() - 6), max(y1, P[:, 1].max() + 6)
    h = max(x1 - x0, y1 - y0) / 2; cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    box = (cx - h, cx + h, cy - h, cy + h)
    resolver(a0, Jr, box)
    for ax in (a0, a1, a2):
        ax.set_xlim(box[0], box[1]); ax.set_ylim(box[2], box[3]); ax.set_xticks([]); ax.set_yticks([])
    a0.plot([box[0] + 2, box[0] + 2 + 5 * Jr['psf'][0]], [box[2] + 2] * 2, color='k', lw=1.5, zorder=8)
    a0.set_title(title, fontsize=5.8, loc='left')
    a0.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-6, 14), textcoords='offset points', fontsize=9, fontweight='bold', va='bottom')
for r, lab in enumerate(['resolver without connectivity', 'ALONE 2', 'Sato measure, ALONE 2']):
    fig.axes[r].set_ylabel(lab, fontsize=6)
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.5', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.9),
     Line2D([], [], color=OWN, lw=2.2, alpha=0.5), Line2D([], [], marker='x', ls='', ms=5, color='k'),
     Line2D([], [], marker='^', ls='', ms=4.5, mfc=OWN, mec='k'), Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'),
     Line2D([], [], color='0.55', lw=0.8), Line2D([], [], color=OWN, lw=1)]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'trace', 'join (resolver)', 'entry', 'arm on own', 'arm on other',
               'tube', "entry's component"], ncol=5, fontsize=6, frameon=False, loc='lower center', bbox_to_anchor=(0.5, 0.0),
           handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_gapcmp.png', dpi=300)
fig.savefig(D + 'd0_gapcmp.pdf')
print('written')
