"""D0: the 4 tight S curves in z (D2, SNR 3) that are traced to the end with a 5 SD tube and lost with a 10 SD tube
(ResolverExamples -rtube r -out d0/zcurve). Side view: maximum projection of the image along y (rows z), the filament (blue, dotted),
the tracer as it is (grey dashed) and with the resolver (black), the first decision: entry (x), separation point (square), arms
(triangles, filled = taken), the tube axis (thick grey) and the band within 0.5 SD of its surface in the xz plane (shaded; distances
in SDs per axis, PSF 2 units in x and 6 in z)."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from matplotlib.patches import Patch

D = os.path.dirname(os.path.abspath(__file__)) + '/zcurve/'
OWN = '#257de0'
TOL = 0.5
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False, 'axes.linewidth': 0.6,
                     'xtick.major.width': 0.6, 'ytick.major.width': 0.6, 'xtick.major.size': 2, 'ytick.major.size': 2})
ROWS = [('s1p0', 'seed 1, traced towards x = 10'), ('s2p0', 'seed 2, traced towards x = 10'),
        ('s1p1', 'seed 1, traced towards x = 90'), ('s2p1', 'seed 2, traced towards x = 90')]
Z0, Z1 = 10, 72

def draw(ax, J, name, title):
    vox, psf = np.array(J['vox']), np.array(J['psf']); M = np.array(J['mipxz'])
    ext = (-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[2], (M.shape[0] - 0.5) * vox[2])
    ax.imshow(M, cmap='gray_r', origin='lower', extent=ext, aspect='auto', vmin=np.percentile(M, 5), vmax=np.percentile(M, 99.7) * 1.2,
              interpolation='nearest')
    d = J['res']['dec'][0]; S = np.array(d['stretch']); R_ = J['rtube']
    X, Z = np.meshgrid(np.linspace(0, 100, 400), np.linspace(Z0, Z1, 250))
    dist = np.min(np.hypot((X[..., None] - S[:, 0]) / psf[0], (Z[..., None] - S[:, 2]) / psf[2]), axis=-1)
    ax.contourf(X, Z, dist, levels=[R_ - TOL, R_ + TOL], colors=['#bdbdbd'], alpha=0.55, zorder=1.5)
    ax.contour(X, Z, dist, levels=[R_], colors=['0.4'], linewidths=0.5, zorder=1.6)
    F = np.array(J['fils'][0]['p'])
    ax.plot(F[:, 0], F[:, 2], color=OWN, lw=1.0, ls=(0, (1, 1.5)), zorder=2)
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    ax.plot(B[:, 0], B[:, 2], color='0.55', lw=1.0, ls=(0, (3, 1.5)), zorder=3)
    ax.plot(R[:, 0], R[:, 2], color='k', lw=1.0, zorder=4)
    ax.plot(R[0, 0], R[0, 2], 'o', ms=3.5, mfc='w', mec='k', mew=0.8, zorder=6)
    ax.plot(S[:, 0], S[:, 2], color='0.45', lw=3, alpha=0.6, solid_capstyle='round', zorder=3.5)
    ax.plot(d['p0'][0], d['p0'][2], 'x', ms=5, mew=1.1, color='k', zorder=7)
    ax.plot(d['pS'][0], d['pS'][2], 's', ms=3.5, mfc='w', mec='k', mew=0.7, zorder=7)
    for j, a in enumerate(d['arms']):
        ax.plot(a[0], a[2], '^', ms=4, mfc='k' if j == d['arm'] else 'w', mec='k', mew=0.7, zorder=7)
    ax.set_xlim(0, 100); ax.set_ylim(Z0, Z1); ax.set_aspect('equal')
    ax.set_title(title, fontsize=6.5, loc='left')
    ax.text(0.01, 0.03, f"resolver: {J['res']['outcome']}; decision 1: {d['kind'].lower()} ({d['why']}), {len(d['arms'])} arm(s)",
            transform=ax.transAxes, fontsize=5.5, va='bottom', bbox=dict(fc='w', ec='none', alpha=0.75, pad=1))
    ax.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-16, 8), textcoords='offset points', fontsize=9, fontweight='bold', va='bottom')

fig, axs = plt.subplots(4, 2, figsize=(7.2, 6.4))
for r, (case, title) in enumerate(ROWS):
    for c, rt in enumerate(['5', '10']):
        J = json.load(open(D + f'{case}_r{rt}.json'))
        draw(axs[r, c], J, 'abcdefgh'[2 * r + c], f'{title}: tube {rt} SD')
for ax in axs[-1]:
    ax.set_xlabel('x (units)')
for ax in axs[:, 0]:
    ax.set_ylabel('z (units)')
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color='0.55', lw=1, ls=(0, (3, 1.5))),
     Line2D([], [], color='k', lw=1), Line2D([], [], marker='o', ls='', ms=3.5, mfc='w', mec='k'),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='s', ls='', ms=3.5, mfc='w', mec='k'),
     Line2D([], [], color='0.45', lw=3, alpha=0.6), Patch(facecolor='#bdbdbd', alpha=0.55, edgecolor='0.4', lw=0.5),
     Line2D([], [], marker='^', ls='', ms=4, color='k')]
fig.legend(h, ['filament', 'tracer as it is', 'with the resolver', 'click', 'entry', 'separation point', 'tube axis',
               'tube surface +- 0.5 SD (xz)', 'arm taken'], ncol=5, fontsize=6, frameon=False, loc='lower center',
           bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
fig.subplots_adjust(left=0.07, right=0.99, top=0.96, bottom=0.1, wspace=0.12, hspace=0.45)
fig.savefig(D + 'd0_zcurve.png', dpi=300)
fig.savefig(D + 'd0_zcurve.pdf')
print('written')
