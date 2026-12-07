"""D0: connectivity in the tube with our saliency against a Sato-style measure (Sato et al. 1998, as recalled; alpha 0.25, gammas 1),
offline (sato.py, sato_sweep.py). Columns: two disconnected crossings (d0/sato a, e: first decision, connectivity on) and three
dark joins (d0/sato djc, dje, djf: the decision of d0_darkjoins, connectivity off). Rows: the image (maximum projection across the
plane of the filaments) with the known filaments (own blue, other orange, dotted); our saliency, non-zero support (CONNECT_FRAC 0);
Sato, support; Sato above 0.3 of its reference. Each measure in the plane through the entry, relative to its reference (the median
at the 10 trace points before the entry; white = at or below the threshold); the tube (grey), the entry's component (blue
outline) and the components of the own arms or the join target (orange outline); entry (x), own arms (blue triangles), other arms
(orange), the join target (star)."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from satolib import load_tube, ours, sato, components, arm_cat

D = os.path.dirname(os.path.abspath(__file__)) + '/sato/'
OWN, OTHER = '#257de0', '#f47230'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
COLS = [('a', 0, 'a', 'Crossing 90 deg, own 0.5x\nA, SNR 3'), ('e', 0, 'b', 'Crossing in xz 90 deg\nD2, SNR 0'),
        ('djc', 0, 'c', 'Contact ending 15 deg, A, SNR 3\ndark join onto the other'),
        ('dje', 0, 'd', 'Gap 10 SD, decoy, A, SNR 3\ndark join onto the decoy'),
        ('djf', 0, 'e', 'Dim 0.25x, 20 SD, A, SNR 3\ndark join onto noise')]
ROWS = [('ours, > 0', ours, 0.0), ('Sato 0.25, > 0', lambda L: sato(L, 0.25), 0.0), ('Sato 0.25, > 0.3 ref', lambda L: sato(L, 0.25), 0.3)]


def column(axs, n, k, letter, title):
    J = json.load(open(D + n + '.json')); d = J['res']['dec'][k]
    V, L, dmin, mn = load_tube(J, d)
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    inside = dmin <= J['rtube'] + 0.5
    xz = J['case'].startswith(('cross_xz', 'pass_z'))
    a2, kx = (2, 1) if xz else (1, 2)
    R = np.array(J['res']['p']); i0 = int(np.argmin(((R - np.array(d['p0'])) ** 2).sum(1)))
    ref = [np.round(q / vox).astype(int) - mn for q in R[max(0, i0 - 10):i0 + 1]]
    ref = [(g[2], g[1], g[0]) for g in ref if all(0 <= g[a] < V.shape[2 - a] for a in range(3))]
    cats = [arm_cat(J, a) for a in d['arms']]
    tgt = d.get('target') if n.startswith('dj') else None
    lo = [mn[0] * vox[0], mn[a2] * vox[a2]]
    hi = [(mn[0] + V.shape[2] - 1) * vox[0], (mn[a2] + V.shape[2 - a2] - 1) * vox[a2]]
    # image
    M = np.array(J['mipxz'] if xz else J['mip'])
    sub = M[int(lo[1] / vox[a2]):int(hi[1] / vox[a2]) + 1, int(lo[0] / vox[0]):int(hi[0] / vox[0]) + 1]
    ax = axs[0]
    ax.imshow(M, cmap='gray_r', origin='lower', interpolation='nearest', aspect='equal', vmin=np.percentile(sub, 5),
              vmax=np.percentile(sub, 99.5), extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[a2], (M.shape[0] - 0.5) * vox[a2]))
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        own = kf == J['fil'] or (J['role'] == 'BRIDGE' and kf == J['cont'])
        ax.plot(F[:, 0], F[:, a2], color=OWN if own else OTHER, lw=1.0, ls=(0, (1, 1.5)))
    ax.set_title(title, fontsize=5.8, loc='left')
    ax.annotate(letter, xy=(0, 1), xycoords='axes fraction', xytext=(-9, 14), textcoords='offset points', fontsize=9,
                fontweight='bold', va='bottom')
    ik = int(round(d['p0'][kx] / vox[kx])) - mn[kx]
    sl = (lambda A: A[:, ik, :]) if xz else (lambda A: A[ik, :, :])
    X = np.linspace(lo[0], hi[0], V.shape[2]); Y = np.linspace(lo[1], hi[1], V.shape[2 - a2])
    for r, (lab, f, fr) in enumerate(ROWS):
        ax = axs[r + 1]
        Mf = f(L); rf = np.median([Mf[i] for i in ref])
        ok = inside & (Mf > fr * rf)
        nodes = [d['p0']] + ([tgt] if tgt is not None else [a for a, c in zip(d['arms'], cats) if c == 'own'])
        comps, labs = components(ok, nodes, vox, mn)
        S = sl(Mf) / rf
        S = np.where(sl(ok), S, np.nan)
        cm = plt.get_cmap('Greys').copy(); cm.set_bad('white')
        ax.imshow(S, cmap=cm, origin='lower', vmin=0, vmax=1.5, interpolation='nearest', aspect='equal',
                  extent=(lo[0] - 0.5 * vox[0], hi[0] + 0.5 * vox[0], lo[1] - 0.5 * vox[a2], hi[1] + 0.5 * vox[a2]))
        ax.contour(X, Y, sl(dmin), levels=[J['rtube'] + 0.5], colors='0.55', linewidths=0.8)
        Lb = sl(labs)
        if comps[0] >= 0:
            ax.contour(X, Y, (Lb == comps[0]).astype(float), levels=[0.5], colors=OWN, linewidths=1.0)
        for c in set(comps[1:]) - {comps[0], -1}:
            ax.contour(X, Y, (Lb == c).astype(float), levels=[0.5], colors=OTHER, linewidths=1.0)
        joined = comps[0] >= 0 and any(c == comps[0] for c in comps[1:])
        txt = ('target joined' if joined else 'wall kept') if tgt is not None else ('own arm reached' if joined else 'own arm cut off')
        ax.text(0.98, 0.02, txt, transform=ax.transAxes, fontsize=5.5, ha='right', va='bottom', bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))
        if letter == 'a':
            ax.set_ylabel(lab, fontsize=6.5)
    for ax in axs:
        ax.plot(d['p0'][0], d['p0'][a2], 'x', ms=5, mew=1.1, color='k', zorder=7)
        for a, c in zip(d['arms'], cats):
            ax.plot(a[0], a[a2], '^', ms=4.5, mfc=OWN if c == 'own' else OTHER if c == 'other' else 'w', mec='k', mew=0.6, zorder=7)
        if tgt is not None:
            ax.plot(tgt[0], tgt[a2], '*', ms=7, mfc='k', mec='w', mew=0.4, zorder=8)
        ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1], hi[1]); ax.set_xticks([]); ax.set_yticks([])
        ax.plot([lo[0] + 2, lo[0] + 2 + 5 * psf[0]], [lo[1] + 2] * 2, color='k', lw=1.5, zorder=8)
    axs[0].text(0.98, 0.02, ('xz' if xz else 'xy') + ', 5 SD bar', transform=axs[0].transAxes, fontsize=5.5, ha='right', va='bottom',
                bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))


fig = plt.figure(figsize=(7.2, 6.4))
gs = fig.add_gridspec(4, 5, hspace=0.06, wspace=0.08, left=0.05, right=0.99, top=0.92, bottom=0.08)
for c, (n, k, letter, title) in enumerate(COLS):
    column([fig.add_subplot(gs[r, c]) for r in range(4)], n, k, letter, title)
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='^', ls='', ms=4.5, mfc=OWN, mec='k'),
     Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'), Line2D([], [], marker='*', ls='', ms=7, color='k'),
     Line2D([], [], color='0.55', lw=0.8), Line2D([], [], color=OWN, lw=1), Line2D([], [], color=OTHER, lw=1)]
fig.legend(h, ['own filament', 'other filament', 'entry', 'own arm', 'other arm', 'join target', 'tube', "entry's component",
               'component of own arm / target'], ncol=5, fontsize=6, frameon=False, loc='lower center', bbox_to_anchor=(0.5, 0.0),
           handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_sato.png', dpi=300)
fig.savefig(D + 'd0_sato.pdf')
print('written')
