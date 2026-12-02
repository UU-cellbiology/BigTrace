"""D0: the junction placed where A fires (all three detectors, left) or where mu1 fires (mu1 alone, right), noise-free, A dataset
(ResolverExamples [-dets mu1] -out d0/timing). The tube the arms are searched on: the trace from the entry to the separation point
(thick grey) and the band within 0.5 SD of its 5 SD radius (shaded, xy distance); the entry heading (arrow from the entry) and the
arms with their directions. Rows: straight kissing pair 1.5 SDs, crossings at 30 and 45 deg with the other filament 2x as bright,
traced along the dim one."""
import os, json
import numpy as np
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from matplotlib.patches import Patch
import crossings_fig as cf

D = os.path.dirname(os.path.abspath(__file__)) + '/timing/'
R_TUBE, TOL = 5.0, 0.5
ROWS = [('kiss', 'Kissing pair 1.5 SD'), ('c30', 'Crossing 30 deg, other 2x'), ('c45', 'Crossing 45 deg, other 2x')]
COLS = [('A', 'A timing'), ('M', 'mu1 alone')]

def tube(ax, J, d):
    S = np.array(d['stretch']); sd = J['psf'][0]
    x0, x1 = ax.get_xlim(); y0, y1 = ax.get_ylim()
    X, Y = np.meshgrid(np.linspace(x0, x1, 300), np.linspace(y0, y1, 300))
    dist = np.min(np.hypot(X[..., None] - S[:, 0], Y[..., None] - S[:, 1]), axis=-1) / sd
    ax.contourf(X, Y, dist, levels=[R_TUBE - TOL, R_TUBE + TOL], colors=['#bdbdbd'], alpha=0.45, zorder=1.5)
    ax.contour(X, Y, dist, levels=[R_TUBE], colors=['0.4'], linewidths=0.5, zorder=1.6)
    ax.plot(S[:, 0], S[:, 1], color='0.45', lw=3, alpha=0.6, solid_capstyle='round', zorder=3.5)
    p0, t0 = np.array(d['p0']), np.array(d['t0'])
    ax.annotate('', xy=(p0[0] + 3 * sd * t0[0], p0[1] + 3 * sd * t0[1]), xytext=(p0[0], p0[1]),
                arrowprops=dict(arrowstyle='-|>', color='#257de0', lw=1.2, mutation_scale=7), zorder=9)

fig, axs = plt.subplots(3, 2, figsize=(7.2, 9.6))
for r, (case, rtitle) in enumerate(ROWS):
    for c, (det, ctitle) in enumerate(COLS):
        ax = axs[r, c]
        J = json.load(open(D + case + det + '.json'))
        d = J['res']['dec'][0]
        cf.draw(ax, J, 'abcdef'[r * 2 + c], f'{rtitle}: {ctitle}', 0)
        tube(ax, J, d)
for ax in axs[-1]:
    ax.set_xlabel('x (units)')
for ax in axs[:, 0]:
    ax.set_ylabel('y (units)')
h = [Line2D([], [], color=cf.OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=cf.OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.55', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=1),
     Line2D([], [], color='0.45', lw=3, alpha=0.6), Patch(facecolor='#bdbdbd', alpha=0.45, edgecolor='0.4', lw=0.5),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], color='#257de0', lw=1.2, marker='>', ms=4),
     Line2D([], [], marker='s', ls='', ms=3.5, mfc='w', mec='k'), Line2D([], [], marker='^', ls='', ms=4, mfc='w', mec='k'),
     Line2D([], [], marker='^', ls='', ms=4, color='k'), Line2D([], [], marker='*', ls='', ms=7, mfc='w', mec='k')]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'with the resolver', 'tube axis (entry to separation)',
               'tube surface (5 +- 0.5 SD, xy)', 'entry', 'entry heading', 'separation point', 'arm (arrow: direction)',
               'arm taken', 'trace continues'], ncol=4, fontsize=6, frameon=False, loc='lower center', bbox_to_anchor=(0.5, 0.0),
           handlelength=1.8, columnspacing=1.0)
fig.subplots_adjust(left=0.08, right=0.99, top=0.96, bottom=0.08, wspace=0.25, hspace=0.3)
fig.savefig(D + 'd0_timing.png', dpi=300)
fig.savefig(D + 'd0_timing.pdf')
print('written')
