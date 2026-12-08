"""D0: probes the candidate gets wrong where the saliency gets them right. Candidate: one-sided tubeness as the line measure
(SteerableLineFilter.bTubenessOneSided), mu1 weight = measure^0.5 (FilamentTrigger.MU1_POWER), heading 2.5 SDs back also on B
triggers (FilamentResolver.ENTRY_BACK_B); plugin preset otherwise. ResolverExamples -eig -perclick -preset [-onesided -mu1pow 0.5
-ebackb] -out d0/cand/ref|cand (specs in d0/cand/specs.txt). One example per group of losses (ebackb_cmp.py lists all 23).
Top row the saliency, bottom row the candidate: maximum projection (xz for crossings in z), the known filaments (own blue, other
orange, dotted), the tracer alone (grey dashed), the trace with the resolver (black), every decision's stretch (blue band),
entry of every decision (x, numbered) with its heading (arrow), arms (open triangles); the click (square)."""
import os, json, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

D = os.path.dirname(os.path.abspath(__file__)) + '/cand/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
CASES = [('a', 'Contact 30°, end 1 SD\nA, SNR 3, END'), ('b', 'Dim gap 5 SD (0.25)\nD2, SNR 3, BRIDGE'),
         ('c', 'Bending crossing 3D, 60°\nD2, SNR 3, PASS'), ('d', 'Crossing in z, 30°\nD2, noise-free, PASS'),
         ('e', 'Crossing 45°, 1:2\nD2, SNR 3, PASS'), ('f', 'Joining bundle\nD2, SNR 3, PASS')]
ROWS = [('ref', 'saliency'), ('cand', 'candidate')]
OWN, OTHER = '#257de0', '#f47230'


def whole(ax, J, letter, title, lab):
    """maximum projection over the bounding box of both traces (+ 6 SDs), every decision's entry, separation point and arms"""
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    xz = J['case'].startswith(('cross_xz', 'pass_z', 'contact_xz'))
    a2 = 2 if xz else 1
    M = np.array(J['mipxz'] if xz else J['mip'])
    B = np.array(J['base']['p']); R = np.array(J['res']['p'])
    P = np.vstack([B, R])
    lo = [P[:, 0].min() - 6 * psf[0], P[:, a2].min() - 6 * psf[a2]]
    hi = [P[:, 0].max() + 6 * psf[0], P[:, a2].max() + 6 * psf[a2]]
    sub = M[max(0, int(lo[1] / vox[a2])):int(hi[1] / vox[a2]) + 1, max(0, int(lo[0] / vox[0])):int(hi[0] / vox[0]) + 1]
    ax.imshow(M, cmap='gray_r', origin='lower', interpolation='nearest', aspect='equal', vmin=np.percentile(sub, 5),
              vmax=np.percentile(sub, 99.5), extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[a2], (M.shape[0] - 0.5) * vox[a2]))
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        own = kf == J['fil'] or (J['role'] == 'BRIDGE' and kf == J['cont'])
        ax.plot(F[:, 0], F[:, a2], color=OWN if own else OTHER, lw=1.0, ls=(0, (1, 1.5)), zorder=2)
    ax.plot(B[:, 0], B[:, a2], color='0.5', lw=1.0, ls=(0, (3, 1.5)), zorder=4)
    ax.plot(R[:, 0], R[:, a2], color='k', lw=0.9, zorder=5)
    ax.plot(R[0, 0], R[0, a2], 's', ms=3, color='k', zorder=6)
    for i, d in enumerate(J['res']['dec']):
        if d['kind'] == 'KEEP' and d['why'] == 'stall':
            continue
        St = np.array(d['stretch'])
        ax.plot(St[:, 0], St[:, a2], color=OWN, lw=2.0, alpha=0.5, solid_capstyle='round', zorder=6)
        ax.plot(d['p0'][0], d['p0'][a2], 'x', ms=4.5, mew=1.0, color='k', zorder=7)
        ax.annotate(str(i + 1), (d['p0'][0], d['p0'][a2]), xytext=(-6, 3), textcoords='offset points', fontsize=5, zorder=9)
        p, t = np.array(d['p0']), np.array(d['t0'])
        ax.annotate('', xy=(p[0] + 6 * t[0], p[a2] + 6 * t[a2]), xytext=(p[0], p[a2]),
                    arrowprops=dict(arrowstyle='-|>', color='k', lw=0.7, mutation_scale=6), zorder=8)
        for a in d['arms']:
            ax.plot(a[0], a[a2], '^', ms=3.5, mfc='w', mec='k', mew=0.6, zorder=7)
    ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1], hi[1]); ax.set_xticks([]); ax.set_yticks([])
    ax.plot([lo[0] + 2, lo[0] + 2 + 5 * psf[0]], [lo[1] + 2] * 2, color='k', lw=1.5, zorder=8)
    if title:
        ax.set_title(title, fontsize=5.8, loc='left')
    if letter:
        ax.annotate(letter, xy=(0, 1), xycoords='axes fraction', xytext=(-9, 16), textcoords='offset points', fontsize=9,
                    fontweight='bold', va='bottom')
    dec = '; '.join(f"{i + 1} {x['kind']} ({x['why']})" for i, x in enumerate(J['res']['dec']) if x['kind'] != 'KEEP' or x['why'] != 'stall')
    ax.text(0.02, 0.98, f"{lab}: {J['res']['outcome']}\n{dec}", transform=ax.transAxes, fontsize=4.6, va='top',
            bbox=dict(fc='w', ec='none', alpha=0.8, pad=1))


fig = plt.figure(figsize=(7.2, 3.9))
gs = fig.add_gridspec(2, len(CASES), hspace=0.12, wspace=0.08, left=0.03, right=0.99, top=0.88, bottom=0.02)
for c, (n, title) in enumerate(CASES):
    for r, (w, lab) in enumerate(ROWS):
        J = json.load(open(f'{D}{w}/{n}.json'))
        whole(fig.add_subplot(gs[r, c]), J, 'abcdef'[c] if r == 0 else '', title if r == 0 else '', lab)
fig.savefig(D + 'd0_cand.png', dpi=300)
fig.savefig(D + 'd0_cand.pdf')
print('written')
