"""D0: straight kissing pairs (closest 2 SDs) lost with a smaller tube: ALONE 2 + L 6 with a 10 SD tube against ALONE 2 + L 8 with a
7.5 SD tube, same probe (on the straight filament). ResolverExamples -eig -perclick -connect 0.2 -sato 0.5 -alone 2 -masksd 1
-rtube 10 -sepext 6 | -rtube 7.5 -sepext 8 -out d0/kiss/r10|r7.5 (specs.txt).
Top: maximum projection, the known filaments (own blue, other orange, dotted), the tracer as it is (grey dashed), the trace (black),
the stretch (blue band) and separation point (open circle), entry (x) with its heading (arrow), arms (triangles). Bottom: the Sato
measure in the plane through the entry relative to its reference (white: at or below 0.2), the tube (grey), the entry's component."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from caseC_fig import draw, OWN, OTHER

D = os.path.dirname(os.path.abspath(__file__)) + '/kiss/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
COLS = [('a', 'r10', 'a', 'A, SNR 3, tube 10 SD, L 6', 'R 10'), ('b', 'r7.5', 'a', 'A, SNR 3, tube 7.5 SD, L 8', 'R 7.5'),
        ('c', 'r10', 'b', 'D2, SNR 6, tube 10 SD, L 6', 'R 10'), ('d', 'r7.5', 'b', 'D2, SNR 6, tube 7.5 SD, L 8', 'R 7.5')]
fig = plt.figure(figsize=(7.2, 4.6))
gs = fig.add_gridspec(2, 4, hspace=0.05, wspace=0.08, left=0.03, right=0.99, top=0.9, bottom=0.12)
for k, (letter, w, n, title, lab) in enumerate(COLS):
    J = json.load(open(f'{D}{w}/{n}.json'))
    ai, asx = fig.add_subplot(gs[0, k]), fig.add_subplot(gs[1, k])
    draw(ai, asx, J, letter, 'Straight kissing pair, closest 2 SD\n' + title, stretch=True, mask_sd=1.0, lab=lab)
    d = J['res']['dec'][0]
    p, t = np.array(d['p0']), np.array(d['t0'])
    for ax in (ai, asx):
        ax.annotate('', xy=(p[0] + 8 * t[0], p[1] + 8 * t[1]), xytext=(p[0], p[1]),
                    arrowprops=dict(arrowstyle='-|>', color='k', lw=0.8, mutation_scale=7), zorder=8)
    ai.text(0.02, 0.98, f"margin {d['margin']:.1f}°, {d['kind']}", transform=ai.transAxes, fontsize=5.5, va='top',
            bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.5', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.9),
     Line2D([], [], color=OWN, lw=2.2, alpha=0.6), Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec=OWN),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='^', ls='', ms=4.5, mfc=OWN, mec='k'),
     Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'), Line2D([], [], color='0.55', lw=0.8),
     Line2D([], [], color=OWN, lw=1)]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'trace', 'stretch', 'separation point', 'entry (arrow: heading)',
               'arm on own', 'arm on other', 'tube', "entry's component"], ncol=6, fontsize=6, frameon=False,
           loc='lower center', bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_kiss.png', dpi=300)
fig.savefig(D + 'd0_kiss.pdf')
print('written')
