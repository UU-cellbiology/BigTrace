"""D0: wrong joins (target not on the own continuation) with a dark stretch of more than 3 SDs along the Hermite curve, 10 SD tube
(ResolverExamples -rtube 10 -out d0/darkjoins; the probes before each one are traced first, as in the bench, so the decisions are the
bench's, d0/joins10). Top: maximum projection along z of the image the tracer saw (noisy), the known filaments (own blue, other orange,
dotted), the tracer as it is (grey dashed) and with the resolver (black); the decision shown: entry (x), arms (triangles, filled =
taken), the join (thick; black where the saliency is at least 0.5 of the trace's reference, red where it is below). Bottom: the
saliency along the join (relative), arc in SDs from the entry."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D

D = os.path.dirname(os.path.abspath(__file__)) + '/darkjoins/'
OWN, OTHER, DARK = '#257de0', '#f47230', '#d62728'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False, 'axes.linewidth': 0.6,
                     'xtick.major.width': 0.6, 'ytick.major.width': 0.6, 'xtick.major.size': 2, 'ytick.major.size': 2})
# name, decision shown, title (situation; the tracer as it is; what the join does)
PANELS = [('a', 1, 'Crossing 45 deg, other 0.5x\nSNR 3; join onto noise'),
          ('b', 0, 'Passing in z, 30 deg, 4 SDs\nSNR 3; join onto the other'),
          ('c', 0, 'Contact ending, 15 deg\nSNR 3; join onto the other'),
          ('d', 1, 'Contact passing, 15 deg\nSNR 6; join onto the other'),
          ('e', 0, 'Empty gap 10 SDs, parallel decoy\nSNR 3; join onto the decoy'),
          ('f', 0, 'Dim segment 0.25x, 20 SDs\nSNR 3; join onto noise'),
          ('g', 0, 'Straight bundle, 20 deg\nSNR 3; join onto the other'),
          ('h', 0, 'Bending crossing, R 16 SD, 30 deg\nSNR 3; join onto the other')]

def draw(ax, ap, J, name, k, title):
    vox = np.array(J['vox']); M = np.array(J['mip']); sd = J['psf'][0]
    own = {J['fil']} | ({J['cont']} if J['role'] == 'BRIDGE' else set())
    d = J['res']['dec'][k]
    P = np.array([d['p0'][:2]] + [a[:2] for a in d['arms']] + [q[:2] for q in d['joinPts']])
    c = (P.min(0) + P.max(0)) / 2; h = max((P.max(0) - P.min(0)).max() / 2 + 8, 16)
    x0, x1, y0, y1 = c[0] - h, c[0] + h, c[1] - h, c[1] + h
    sub = M[max(0, int(y0 / vox[1])):int(y1 / vox[1]) + 1, max(0, int(x0 / vox[0])):int(x1 / vox[0]) + 1]
    ax.imshow(M, cmap='gray_r', origin='lower', extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[1], (M.shape[0] - 0.5) * vox[1]),
              vmin=np.percentile(sub, 5), vmax=np.percentile(sub, 99.5) * 1.2, interpolation='nearest')
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        ax.plot(F[:, 0], F[:, 1], color=OWN if kf in own else OTHER, lw=1.0, ls=(0, (1, 1.5)), zorder=2)
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    ax.plot(B[:, 0], B[:, 1], color='0.55', lw=1.0, ls=(0, (3, 1.5)), zorder=3)
    ax.plot(R[:, 0], R[:, 1], color='k', lw=0.8, zorder=4)
    Q = np.array([d['p0']] + d['joinPts']); S = np.array([np.nan] + d['joinSal'])
    for i in range(1, len(Q)):
        ax.plot(Q[i - 1:i + 1, 0], Q[i - 1:i + 1, 1], color=DARK if S[i] < 0.5 else 'k', lw=2.2, solid_capstyle='round', zorder=5)
    ax.plot(d['p0'][0], d['p0'][1], 'x', ms=5, mew=1.1, color='k', zorder=7)
    for j, a in enumerate(d['arms']):
        ax.plot(a[0], a[1], '^', ms=4, mfc='k' if j == d['arm'] else 'w', mec='k', mew=0.7, zorder=7)
    ax.set_xlim(x0, x1); ax.set_ylim(y0, y1); ax.set_aspect('equal')
    ax.set_xticks([]); ax.set_yticks([])
    ax.plot([x0 + 0.05 * 2 * h, x0 + 0.05 * 2 * h + 5 * sd], [y0 + 0.05 * 2 * h] * 2, color='k', lw=1.5, zorder=8)
    ax.text(x0 + 0.05 * 2 * h + 2.5 * sd, y0 + 0.05 * 2 * h + 0.02 * 2 * h, '5 SD', ha='center', va='bottom', fontsize=5.5, zorder=8)
    ax.set_title(title, fontsize=6, loc='left')
    ax.text(0.98, 0.02, f"as it is: {J['base']['outcome']}\nresolver: {J['res']['outcome']}\ndecision {k + 1} of {len(J['res']['dec'])}",
            transform=ax.transAxes, fontsize=5.5, ha='right', va='bottom', bbox=dict(fc='w', ec='none', alpha=0.75, pad=1))
    ax.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-10, 16), textcoords='offset points', fontsize=9, fontweight='bold', va='bottom')
    # saliency profile
    arc = np.concatenate([[0], np.cumsum(np.hypot.reduce([np.diff(Q[:, i]) / J['psf'][i] for i in range(3)], axis=0))])[1:]
    s = np.array(d['joinSal'])
    for i in range(len(s)):
        if s[i] < 0.5:
            ap.axvspan(arc[i - 1] if i > 0 else 0, arc[i], color=DARK, alpha=0.3, lw=0)
    ap.plot(arc, s, color='k', lw=0.8)
    ap.axhline(0.5, color='0.5', lw=0.6, ls='--')
    ap.set_xlim(0, arc[-1]); ap.set_ylim(0, max(1.6, np.nanmax(s) * 1.05))
    ap.set_xlabel('arc along the join (SD)', fontsize=6, labelpad=1)
    ap.text(0.98, 0.95, f"longest dark {d['joinDark']:.1f} SD", transform=ap.transAxes, fontsize=5.5, ha='right', va='top')

fig = plt.figure(figsize=(7.2, 6.6))
gs = fig.add_gridspec(2, 4, hspace=0.75, wspace=0.3, left=0.07, right=0.99, top=0.92, bottom=0.2)
for i, (name, k, title) in enumerate(PANELS):
    r, c = divmod(i, 4)
    ax = fig.add_subplot(gs[r, c]); ap = fig.add_axes([0, 0, 0.1, 0.1])
    draw(ax, ap, json.load(open(D + name + '.json')), name, k, title)
    ax.apply_aspect()
    b = ax.get_position()
    ap.set_position([b.x0, b.y0 - 0.115, b.width, 0.07])
    if c == 0:
        ap.set_ylabel('saliency\n(rel.)', fontsize=6)
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], color='0.55', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.8),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='^', ls='', ms=4, mfc='w', mec='k'),
     Line2D([], [], marker='^', ls='', ms=4, color='k'), Line2D([], [], color='k', lw=2.2), Line2D([], [], color=DARK, lw=2.2)]
fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'with the resolver', 'entry', 'arm', 'arm taken',
               'join, saliency >= 0.5', 'join, saliency < 0.5 (dark)'], ncol=5, fontsize=6, frameon=False, loc='lower center',
           bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_darkjoins.png', dpi=300)
fig.savefig(D + 'd0_darkjoins.pdf')
print('written')
