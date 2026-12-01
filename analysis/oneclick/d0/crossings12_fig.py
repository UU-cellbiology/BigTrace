"""D0: crossings of a dim filament with one twice as bright (the 1:2 crossings), traced along the dim one: noise-free (top) and
at SNR 6 (bottom), seed 1 (ResolverExamples -out d0/crossings12). Panels as in crossings_fig.py."""
import os, json
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
import crossings_fig as cf

D = os.path.dirname(os.path.abspath(__file__)) + '/crossings12/'
COLS = [('a', '30 deg, other 2x (A)'), ('b', '45 deg, other 2x (A)'), ('c', '30 deg, other 2x (D2)')]
fig, axs = plt.subplots(2, 3, figsize=(7.2, 5.4))
for row, (snr, lab) in enumerate([('0', 'noise-free'), ('6', 'SNR 6')]):
    for col, (name, title) in enumerate(COLS):
        ax = axs[row, col]
        cf.draw(ax, json.load(open(D + name + snr + '.json')), 'abcdef'[row * 3 + col], f'{title}, {lab}')
for ax in axs[1]:
    ax.set_xlabel('x (units)')
for ax in axs[:, 0]:
    ax.set_ylabel('y (units)')
h = [Line2D([], [], color=cf.OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=cf.OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.55', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=1),
     Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec='k'), Line2D([], [], marker='x', ls='', ms=5, color='k'),
     Line2D([], [], marker='s', ls='', ms=3.5, mfc='w', mec='k'), Line2D([], [], marker='^', ls='', ms=4, mfc='w', mec='k'),
     Line2D([], [], marker='^', ls='', ms=4, color='k'), Line2D([], [], marker='*', ls='', ms=7, mfc='w', mec='k')]
fig.legend(h, ['own filament (dim)', 'other filament (2x)', 'tracer as it is', 'with the resolver', 'click', 'entry', 'separation point',
               'arm (arrow: direction)', 'arm taken', 'trace continues'], ncol=5, fontsize=6, frameon=False, loc='lower center',
           bbox_to_anchor=(0.5, 0.0), handlelength=1.6, columnspacing=1.0)
fig.subplots_adjust(left=0.07, right=0.99, top=0.93, bottom=0.13, wspace=0.3, hspace=0.35)
fig.savefig(D + 'd0_crossings12.png', dpi=300)
fig.savefig(D + 'd0_crossings12.pdf')
print('written')
