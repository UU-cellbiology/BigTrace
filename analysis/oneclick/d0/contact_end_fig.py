"""D0: contact ending lost with the heading from 2.5 SDs back (-ebackhead 2.5, FilamentResolver.ENTRY_BACK_HEADING). R 7.5, L 8,
ALONE 2 with mask 1.0 SD, Sato connectivity: ResolverExamples -perclick -connect 0.2 -sato 0.5 -alone 2 -masksd 1 -rtube 7.5 -sepext 8
[-ebackhead 2.5] -out d0/ebz/hce/off|h (d0/ebz/hce/specs.txt). Filament 2 (own) ends 2 SDs short of filament 1 at 15 deg (a) and
30 deg (f). Panels as in kiss_fig.py; the dashed arrow is the own filament's direction."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from caseC_fig import draw, OWN, OTHER

D = os.path.dirname(os.path.abspath(__file__)) + '/ebz/hce/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
COLS = [('a', 'off', 'a', '15°, A, SNR 0, heading at trigger', 'trigger'), ('b', 'h', 'a', '15°, A, SNR 0, heading 2.5 SD back', 'H 2.5'),
        ('c', 'off', 'f', '30°, D2, SNR 3, heading at trigger', 'trigger'), ('d', 'h', 'f', '30°, D2, SNR 3, heading 2.5 SD back', 'H 2.5')]
fig = plt.figure(figsize=(7.2, 4.6))
gs = fig.add_gridspec(2, 4, hspace=0.05, wspace=0.08, left=0.03, right=0.99, top=0.9, bottom=0.12)
for k, (letter, w, n, title, lab) in enumerate(COLS):
    J = json.load(open(f'{D}{w}/{n}.json'))
    ai, asx = fig.add_subplot(gs[0, k]), fig.add_subplot(gs[1, k])
    draw(ai, asx, J, letter, 'Contact ending 2 SD short\n' + title, stretch=True, mask_sd=1.0, lab=lab)
    d = J['res']['dec'][0]
    p, t = np.array(d['p0']), np.array(d['t0'])
    f2 = np.array(J['fils'][1]['p']); o = (f2[-1] - f2[-200]); o /= np.linalg.norm(o)
    for ax in (ai, asx):
        ax.annotate('', xy=(p[0] + 8 * t[0], p[1] + 8 * t[1]), xytext=(p[0], p[1]),
                    arrowprops=dict(arrowstyle='-|>', color='k', lw=0.8, mutation_scale=7), zorder=8)
        ax.annotate('', xy=(p[0] + 8 * o[0], p[1] + 8 * o[1]), xytext=(p[0], p[1]),
                    arrowprops=dict(arrowstyle='-|>', color=OWN, lw=0.7, ls='--', mutation_scale=6), zorder=7)
    ai.text(0.02, 0.98, f"margin {d['margin']:.1f}°, {d['kind']}, {J['res']['outcome']}", transform=ai.transAxes, fontsize=5.5,
            va='top', bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.5', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.9),
     Line2D([], [], color=OWN, lw=2.2, alpha=0.6), Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec=OWN),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], color=OWN, lw=0.7, ls='--'),
     Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'), Line2D([], [], color='0.55', lw=0.8),
     Line2D([], [], color=OWN, lw=1)]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'trace', 'stretch', 'separation point', 'entry (arrow: heading)',
               "own filament's direction", 'arm on other', 'tube', "entry's component"], ncol=6, fontsize=6, frameon=False,
           loc='lower center', bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_contact_end.png', dpi=300)
fig.savefig(D + 'd0_contact_end.pdf')
print('written')
