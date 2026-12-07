"""D0: the 60 deg crossings in xz (D2, SNR 3) that ALONE 2 with L 6 still stops: the resolver without connectivity (left of each
pair) and ALONE 2 + L 6 (right), same probe. In D2 (voxel 1,1,3; PSF 2,2,6) the steeper filament is 26 SDs long and ends 8.3-8.7 SDs
past the separation point, inside the 10 SD tube, so the tube surface carries only the two arms of the other filament.
ResolverExamples -eig -perclick -rtube 10 [-connect 0.2 -sato 0.5 -alone 2 -masksd 1 -sepext 6] -out d0/xz60/res|l6 (specs.txt).
Top: maximum projection along y, the known filaments (own blue, other orange, dotted), the tracer as it is (grey dashed), the trace
(black), the stretch (blue band) and separation point (open circle), entry (x), arms (triangles), paths between paired arms (orange).
Bottom: the Sato measure in the xz plane through the entry relative to its reference (white: at or below 0.2), the tube (grey), the
entry's component (blue outline), the mask band (orange dashed)."""
import os, json
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from caseC_fig import draw, OWN, OTHER

D = os.path.dirname(os.path.abspath(__file__)) + '/xz60/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
COLS = [('a', 'res', 'a', 'Probe 1, no connectivity', 'no connectivity'), ('b', 'l6', 'a', 'Probe 1, ALONE 2 + L 6', 'ALONE 2 + L 6'),
        ('c', 'res', 'b', 'Probe 2 (other direction),\nno connectivity', 'no connectivity'),
        ('d', 'l6', 'b', 'Probe 2 (other direction),\nALONE 2 + L 6', 'ALONE 2 + L 6')]
fig = plt.figure(figsize=(7.2, 4.6))
gs = fig.add_gridspec(2, 4, hspace=0.05, wspace=0.08, left=0.03, right=0.99, top=0.9, bottom=0.12)
for k, (letter, w, n, title, lab) in enumerate(COLS):
    J = json.load(open(f'{D}{w}/{n}.json'))
    draw(fig.add_subplot(gs[0, k]), fig.add_subplot(gs[1, k]), J, letter, title + '\ncrossing in xz 60 deg, D2, SNR 3', stretch=True,
         mask_sd=1.0, lab=lab)
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.5', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.9),
     Line2D([], [], color=OWN, lw=2.2, alpha=0.6), Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec=OWN),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'),
     Line2D([], [], marker='o', ls='', ms=4, color=OTHER, alpha=0.4), Line2D([], [], color='0.55', lw=0.8),
     Line2D([], [], color=OWN, lw=1), Line2D([], [], color=OTHER, lw=1, ls='--')]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'trace', 'stretch', 'separation point', 'entry', 'arm on other',
               'path between paired arms', 'tube', "entry's component", 'mask (1.0 SD)'], ncol=6, fontsize=6, frameon=False,
           loc='lower center', bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_xz60.png', dpi=300)
fig.savefig(D + 'd0_xz60.pdf')
print('written')
