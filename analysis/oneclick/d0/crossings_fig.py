"""D0: typical crossings where the first decision and the whole trace go wrong (SNR 3; ResolverExamples -out d0/crossings).
Maximum projection of the image along z, the known filaments (own blue, other orange, dotted), the tracer as it is (grey dashed)
and with the resolver (black), and one decision (the first, in f the second): entry (x), separation point (square), arms (triangles, filled = taken),
where the trace continued (star)."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D

D = os.path.dirname(os.path.abspath(__file__)) + '/crossings/'
OWN, OTHER = '#257de0', '#f47230'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False, 'axes.linewidth': 0.6,
                     'xtick.major.width': 0.6, 'ytick.major.width': 0.6, 'xtick.major.size': 2, 'ytick.major.size': 2})
PANELS = [('a', 'Bending crossing, R 8 SD, 30 deg (A):\nthe stepper turns, kept'),
          ('b', 'Same crossing, other side:\njoined onto the other arm'),
          ('c', 'Bending crossing, R 4 SD, 90 deg (A):\nstopped at the entry'),
          ('d', 'Bending crossing, R 4 SD, 60 deg (A):\nthe stepper turns, kept'),
          ('e', 'Straight crossing 30 deg, other 2x\nbrighter (A): joined onto the other'),
          ('f', 'Crossing 45 deg, other 0.5x (D2):\nstall before it, joined onto the other')]
DEC = {'f': 1}  # the decision shown (default the first)

def draw(ax, J, name, title, k=0):
    """one panel: the image projection, filaments, traces and decision k"""
    vox = np.array(J['vox']); M = np.array(J['mip'])
    own = {J['fil']} | ({J['cont']} if J['role'] == 'BRIDGE' else set())
    d0 = J['res']['dec'][k]
    pts = [np.array(d0['p0'])[:2], np.array(d0['pS'])[:2]] + [np.array(a)[:2] for a in d0['arms']]
    if d0['target'] is not None:
        pts.append(np.array(d0['target'])[:2])
    P = np.array(pts); c = (P.min(0) + P.max(0)) / 2; h = max((P.max(0) - P.min(0)).max() / 2 + 10, 18)
    x0, x1, y0, y1 = c[0] - h, c[0] + h, c[1] - h, c[1] + h
    sub = M[max(0, int(y0 / vox[1])):int(y1 / vox[1]) + 1, max(0, int(x0 / vox[0])):int(x1 / vox[0]) + 1]
    ax.imshow(M, cmap='gray_r', origin='lower', extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[1], (M.shape[0] - 0.5) * vox[1]),
              vmin=np.percentile(sub, 5), vmax=np.percentile(sub, 99.5) * 1.3, interpolation='nearest')
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        ax.plot(F[:, 0], F[:, 1], color=OWN if kf in own else OTHER, lw=1.0, ls=(0, (1, 1.5)), zorder=2)
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    ax.plot(B[:, 0], B[:, 1], color='0.55', lw=1.0, ls=(0, (3, 1.5)), zorder=3)
    ax.plot(R[:, 0], R[:, 1], color='k', lw=1.0, zorder=4)
    ax.plot(R[0, 0], R[0, 1], 'o', ms=3.5, mfc='w', mec='k', mew=0.8, zorder=6)
    p0, pS = np.array(d0['p0']), np.array(d0['pS'])
    ax.plot(p0[0], p0[1], 'x', ms=5, mew=1.1, color='k', zorder=7)
    ax.plot(pS[0], pS[1], 's', ms=3.5, mfc='w', mec='k', mew=0.7, zorder=7)
    for j, a in enumerate(d0['arms']):
        ax.plot(a[0], a[1], '^', ms=4, mfc='k' if j == d0['arm'] else 'w', mec='k', mew=0.7, zorder=7)
        ax.annotate('', xy=(a[0] + 5 * a[3], a[1] + 5 * a[4]), xytext=(a[0], a[1]), arrowprops=dict(arrowstyle='->', color='k', lw=0.6), zorder=7)
    if d0['target'] is not None:
        ax.plot(d0['target'][0], d0['target'][1], '*', ms=7, mfc='w', mec='k', mew=0.7, zorder=8)
    ax.set_xlim(x0, x1); ax.set_ylim(y0, y1); ax.set_aspect('equal')
    ax.set_title(title, fontsize=6.5, loc='left')
    ax.text(0.03, 0.03, f"as it is: {J['base']['outcome']}\nresolver: {J['res']['outcome']}\ndecision {k + 1}: {d0['kind'].lower()} ({d0['why']})",
            transform=ax.transAxes, fontsize=5.5, va='bottom', bbox=dict(fc='w', ec='none', alpha=0.75, pad=1))
    ax.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-16, 16), textcoords='offset points', fontsize=9, fontweight='bold', va='bottom')


if __name__ == '__main__':
    fig, axs = plt.subplots(2, 3, figsize=(7.2, 5.4))
    for ax, (name, title) in zip(axs.flat, PANELS):
        draw(ax, json.load(open(D + name + '.json')), name, title, DEC.get(name, 0))
    for ax in axs[1]:
        ax.set_xlabel('x (units)')
    for ax in axs[:, 0]:
        ax.set_ylabel('y (units)')
    h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
         Line2D([], [], color='0.55', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=1),
         Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec='k'), Line2D([], [], marker='x', ls='', ms=5, color='k'),
         Line2D([], [], marker='s', ls='', ms=3.5, mfc='w', mec='k'), Line2D([], [], marker='^', ls='', ms=4, mfc='w', mec='k'),
         Line2D([], [], marker='^', ls='', ms=4, color='k'), Line2D([], [], marker='*', ls='', ms=7, mfc='w', mec='k')]
    fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'with the resolver', 'click', 'entry', 'separation point',
                   'arm (arrow: direction)', 'arm taken', 'trace continues'], ncol=5, fontsize=6, frameon=False, loc='lower center',
               bbox_to_anchor=(0.5, 0.0), handlelength=1.6, columnspacing=1.0)
    fig.subplots_adjust(left=0.07, right=0.99, top=0.9, bottom=0.13, wspace=0.3, hspace=0.45)
    fig.savefig(D + 'd0_crossings.png', dpi=300)
    fig.savefig(D + 'd0_crossings.pdf')
    print('written')
