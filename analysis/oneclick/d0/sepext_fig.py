"""D0: the stretch after a stepper stop (FilamentResolver.SEP_EXT_SD), over the image: two 30 deg crossings with the own filament at
0.5x (A, SNR 3; d0/sepext, sepext_ex.py), without (L 0) and with the stretch going on to 6 SDs from the entry (L 6). Sato connectivity
(alpha 0.5, 0.2), 10 SD tube, per click, ALONE 2 with mask 1.0 SD. Top: maximum projection, the known filaments (own blue, other
orange, dotted), the tracer as it is (grey dashed), the resolver's trace (black), the stretch (blue band) and the separation point
(open circle), entry (x), arms (triangles), paths between paired arms (orange). Bottom: the Sato measure in the plane through the
entry relative to its reference (white: at or below 0.2), the tube (grey), the entry's component (blue outline), the mask band."""
import os, json
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from caseC_fig import draw, OWN, OTHER

D = os.path.dirname(os.path.abspath(__file__)) + '/sepext/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
COLS = [('a', 'L0', 'c', 'Panel c of d0_caseC, L 0'), ('b', 'L6', 'c', 'Panel c of d0_caseC, L 6 SD'),
        ('c', 'L0', 's8', 'Another probe (s8), L 0'), ('d', 'L6', 's8', 'Another probe (s8), L 6 SD')]
fig = plt.figure(figsize=(7.2, 4.4))
gs = fig.add_gridspec(2, 4, hspace=0.05, wspace=0.08, left=0.03, right=0.99, top=0.9, bottom=0.12)
for k, (letter, L, n, title) in enumerate(COLS):
    J = json.load(open(f'{D}{L}/{n}.json'))
    draw(fig.add_subplot(gs[0, k]), fig.add_subplot(gs[1, k]), J, letter, title + '\ncrossing 30 deg, own 0.5x, A, SNR 3', stretch=True, mask_sd=1.0, lab='resolver')
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.5', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.9),
     Line2D([], [], color=OWN, lw=2.2, alpha=0.6), Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec=OWN),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='^', ls='', ms=4.5, mfc=OWN, mec='k'),
     Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'), Line2D([], [], color='0.55', lw=0.8), Line2D([], [], color=OWN, lw=1),
     Line2D([], [], color=OTHER, lw=1, ls='--')]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'resolver trace', 'stretch', 'separation point', 'entry',
               'arm on own', 'arm on other', 'tube', "entry's component", 'mask (1.0 SD)'], ncol=6, fontsize=6, frameon=False,
           loc='lower center', bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_sepext.png', dpi=300)
fig.savefig(D + 'd0_sepext.pdf')
print('written')
