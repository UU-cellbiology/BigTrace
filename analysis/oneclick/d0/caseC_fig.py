"""D0: case C of the entry left alone: arms connected to the entry, but the pairing leaves the entry alone (the other arms are paired
with each other). Connectivity on the Sato measure (alpha 0.5, above 0.2 of its reference), 10 SD tube, per click; the decision is the
first of the probe. ResolverExamples -eig -perclick -rtube 10 -connect 0.2 -sato 0.5 -alone 2 -masksd 1.5 -out d0/caseC ...
Top: maximum projection of the image across the plane of the filaments, the known filaments (own blue, other orange, dotted), the
tracer as it is (grey dashed), the trace with the masked stepper (black: the stepper again from the entry, line points within 1.5 SD
of the paths between the paired arms not used), the paths between the paired arms (orange band), entry (x), arms (triangles).
Bottom: the Sato measure in the plane through the entry relative to its reference (white: at or below 0.2), the tube (grey), the
entry's component (blue outline), the masked band (orange dashed outline)."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from satolib import load_tube, sato, components, arm_cat

D = os.path.dirname(os.path.abspath(__file__)) + '/caseC/'
OWN, OTHER = '#257de0', '#f47230'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
PANELS = [('a', 'Contact ending 30 deg\nA, SNR 3'), ('b', 'Contact ending 15 deg, 1 SD\nA, SNR 3'),
          ('c', 'Crossing 30 deg, own 0.5x\nA, SNR 3'), ('d', 'Crossing in xz 60 deg\nD2, SNR 3'),
          ('e', 'Bending crossing R 4 SD, 60 deg\nA, SNR 3'), ('f', 'Bundle joining 30 deg\nA, SNR 3'),
          ('g', 'Contact passing in xz 30 deg\nD2, SNR 3'), ('h', 'Gap 5 SD, crossing in the gap\nA, SNR 3')]
ALPHA, FRAC = 0.5, 0.2


def draw(axi, axs, J, name, title, stretch=False, mask_sd=1.5, lab='masked'):
    d = J['res']['dec'][0]
    V, L, dmin, mn = load_tube(J, d)
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    inside = dmin <= J['rtube'] + 0.5
    xz = J['case'].startswith(('cross_xz', 'pass_z', 'contact_xz'))
    a2, kx = (2, 1) if xz else (1, 2)
    lo = [mn[0] * vox[0], mn[a2] * vox[a2]]
    hi = [(mn[0] + V.shape[2] - 1) * vox[0], (mn[a2] + V.shape[2 - a2] - 1) * vox[a2]]
    cats = [arm_cat(J, a) for a in d['arms']]
    # image and traces
    M = np.array(J['mipxz'] if xz else J['mip'])
    sub = M[int(lo[1] / vox[a2]):int(hi[1] / vox[a2]) + 1, int(lo[0] / vox[0]):int(hi[0] / vox[0]) + 1]
    axi.imshow(M, cmap='gray_r', origin='lower', interpolation='nearest', aspect='equal', vmin=np.percentile(sub, 5),
               vmax=np.percentile(sub, 99.5), extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[a2], (M.shape[0] - 0.5) * vox[a2]))
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        own = kf == J['fil'] or (J['role'] == 'BRIDGE' and kf == J['cont'])
        axi.plot(F[:, 0], F[:, a2], color=OWN if own else OTHER, lw=1.0, ls=(0, (1, 1.5)), zorder=2)
    if d.get('mask'):
        Q = np.array(d['mask'])
        axi.scatter(Q[:, 0], Q[:, a2], s=9, color=OTHER, alpha=0.35, lw=0, zorder=3)
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    axi.plot(B[:, 0], B[:, a2], color='0.5', lw=1.0, ls=(0, (3, 1.5)), zorder=4)
    axi.plot(R[:, 0], R[:, a2], color='k', lw=0.9, zorder=5)
    axi.set_title(title, fontsize=5.8, loc='left')
    axi.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-9, 16), textcoords='offset points', fontsize=9, fontweight='bold',
                 va='bottom')
    axi.text(0.98, 0.02, f"as it is: {J['base']['outcome']}\n{lab}: {J['res']['outcome']}", transform=axi.transAxes, fontsize=5.5,
             ha='right', va='bottom', bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))
    # measure, components, mask band
    R0 = np.array(J['res']['p']); i0 = int(np.argmin(((R0 - np.array(d['p0'])) ** 2).sum(1)))
    ref = [np.round(q / vox).astype(int) - mn for q in R0[max(0, i0 - 10):i0 + 1]]
    ref = [(g[2], g[1], g[0]) for g in ref if all(0 <= g[a] < V.shape[2 - a] for a in range(3))]
    S3 = sato(L, ALPHA); rf = np.median([S3[i] for i in ref])
    ok = inside & (S3 > FRAC * rf)
    comps, labs = components(ok, [d['p0']], vox, mn)
    ik = int(round(d['p0'][kx] / vox[kx])) - mn[kx]
    sl = (lambda A: A[:, ik, :]) if xz else (lambda A: A[ik, :, :])
    S = np.where(sl(ok), sl(S3) / rf, np.nan)
    cm = plt.get_cmap('Greys').copy(); cm.set_bad('white')
    axs.imshow(S, cmap=cm, origin='lower', vmin=0, vmax=1.5, interpolation='nearest', aspect='equal',
               extent=(lo[0] - 0.5 * vox[0], hi[0] + 0.5 * vox[0], lo[1] - 0.5 * vox[a2], hi[1] + 0.5 * vox[a2]))
    X = np.linspace(lo[0], hi[0], V.shape[2]); Y = np.linspace(lo[1], hi[1], V.shape[2 - a2])
    axs.contour(X, Y, sl(dmin), levels=[J['rtube'] + 0.5], colors='0.55', linewidths=0.8)
    if comps[0] >= 0:
        axs.contour(X, Y, (sl(labs) == comps[0]).astype(float), levels=[0.5], colors=OWN, linewidths=1.0)
    if d.get('mask'):
        zz, yy, xx = np.meshgrid(np.arange(V.shape[0]) + mn[2], np.arange(V.shape[1]) + mn[1], np.arange(V.shape[2]) + mn[0], indexing='ij')
        P = sl(np.stack([xx * vox[0], yy * vox[1], zz * vox[2]], -1))
        dm = np.full(P.shape[:2], np.inf)
        for q in d['mask']:
            dm = np.minimum(dm, np.sqrt((((P - np.array(q)) / psf) ** 2).sum(-1)))
        axs.contour(X, Y, dm, levels=[mask_sd], colors=OTHER, linewidths=1.0, linestyles='dashed')
    R1 = np.array(J['res']['p'])
    axs.plot(R1[:, 0], R1[:, a2], color='k', lw=0.8, zorder=5)
    if stretch:
        St = np.array(d['stretch'])
        for ax in (axi, axs):
            ax.plot(St[:, 0], St[:, a2], color=OWN, lw=2.2, alpha=0.6, solid_capstyle='round', zorder=6)
            ax.plot(d['pS'][0], d['pS'][a2], 'o', ms=3.5, mfc='w', mec=OWN, mew=1, zorder=7)
    for ax in (axi, axs):
        ax.plot(d['p0'][0], d['p0'][a2], 'x', ms=5, mew=1.1, color='k', zorder=7)
        for a, c in zip(d['arms'], cats):
            ax.plot(a[0], a[a2], '^', ms=4.5, mfc=OWN if c == 'own' else OTHER if c == 'other' else 'w', mec='k', mew=0.6, zorder=7)
        ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1], hi[1]); ax.set_xticks([]); ax.set_yticks([])
        ax.plot([lo[0] + 2, lo[0] + 2 + 5 * psf[0]], [lo[1] + 2] * 2, color='k', lw=1.5, zorder=8)
    axs.text(0.98, 0.02, ('xz' if xz else 'xy') + ' plane at the entry', transform=axs.transAxes, fontsize=5.5, ha='right', va='bottom',
             bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))


if __name__ == '__main__':
    fig = plt.figure(figsize=(7.2, 7.8))
    outer = fig.add_gridspec(2, 1, hspace=0.13, left=0.03, right=0.99, top=0.95, bottom=0.07)
    for r in range(2):
        inner = outer[r].subgridspec(2, 4, hspace=0.05, wspace=0.08)
        for c in range(4):
            name, title = PANELS[4 * r + c]
            draw(fig.add_subplot(inner[0, c]), fig.add_subplot(inner[1, c]), json.load(open(D + name + '.json')), name, title)
    h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))),
         Line2D([], [], color='0.5', lw=1, ls=(0, (3, 1.5))), Line2D([], [], color='k', lw=0.9),
         Line2D([], [], marker='o', ls='', ms=4, color=OTHER, alpha=0.4), Line2D([], [], color=OTHER, lw=1, ls='--'),
         Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='^', ls='', ms=4.5, mfc=OWN, mec='k'),
         Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'), Line2D([], [], color='0.55', lw=0.8), Line2D([], [], color=OWN, lw=1)]
    fig.legend(h, ['own filament', 'other filament', 'tracer as it is', 'masked stepper', 'path between paired arms', 'mask (1.5 SD)',
                   'entry', 'arm on own', 'arm on other', 'tube', "entry's component"], ncol=6, fontsize=6, frameon=False, loc='lower center',
               bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
    fig.savefig(D + 'd0_caseC.png', dpi=300)
    fig.savefig(D + 'd0_caseC.pdf')
    print('written')
