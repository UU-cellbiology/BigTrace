"""D0: why the own arm is not connected to the entry (connectivity through the tube, CONNECT_FRAC 0, 10 SD tube, per click;
ResolverExamples -perclick -rtube 10 -connect 0 -out d0/connect_ex ...). First decision of each probe. Top: maximum projection of the
image (along the axis across the plane of the two filaments) with the known filaments (own blue, other orange, dotted), the resolved
trace (black), the entry (x) and the arms (triangles). Bottom: the saliency in the plane through the entry (the field the resolver
computed, white = exactly 0), the tube (grey line), the component of the entry (blue outline) and the other components holding arms
(orange outline). The components are recomputed here from the saliency (26-neighbourhood in 3D) and match the resolver's (comp).
a-f: the own arm found but in another component than the entry; g, h: the own arm not found (the resolver bridged; now it stops)."""
import os, json
from collections import deque
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt

D = os.path.dirname(os.path.abspath(__file__)) + '/connect_ex/'
OWN, OTHER = '#257de0', '#f47230'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
PANELS = [('a', 'Crossing 90 deg, own 0.5x, A, SNR 3'), ('b', 'Crossing 60 deg, other 2x, A, SNR 3'),
          ('c', 'Crossing 90 deg, other 2x, A, SNR 3'), ('d', 'Crossing 90 deg, own 0.5x, D2, SNR 3'),
          ('e', 'Crossing in xz 90 deg, D2, SNR 0'), ('f', 'Crossing in xz 90 deg, D2, SNR 3'),
          ('g', 'Crossing 30 deg, own 0.5x, A, SNR 0'), ('h', 'Crossing in xz 60 deg, D2, SNR 3')]


def components(J, d):
    S = d['sal']; nx, ny, nz = S['dims']; mn = np.array(S['min'])
    V = np.array(S['v']).reshape(nz, ny, nx)
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    zz, yy, xx = np.meshgrid(np.arange(nz) + mn[2], np.arange(ny) + mn[1], np.arange(nx) + mn[0], indexing='ij')
    P = np.stack([xx * vox[0], yy * vox[1], zz * vox[2]], -1)
    dmin = np.full(V.shape, np.inf)
    for q in d['stretch']:
        dmin = np.minimum(dmin, np.sqrt((((P - np.array(q)) / psf) ** 2).sum(-1)))
    ok = (dmin <= J['rtube'] + 0.5) & (V > 0)
    lab = -np.ones(V.shape, int)

    def fill(i0, l):
        q = deque([i0]); lab[i0] = l
        while q:
            z, y, x = q.popleft()
            for dz in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    for dx in (-1, 0, 1):
                        a = (z + dz, y + dy, x + dx)
                        if 0 <= a[0] < nz and 0 <= a[1] < ny and 0 <= a[2] < nx and ok[a] and lab[a] < 0:
                            lab[a] = l; q.append(a)
    comps, L = [], 0
    for node in [d['p0']] + [a[:3] for a in d['arms']]:
        g = np.round(np.array(node) / vox).astype(int) - mn; i = (g[2], g[1], g[0])
        if not ok[i]:
            c = [(i[0] + a, i[1] + b, i[2] + e) for a in (-1, 0, 1) for b in (-1, 0, 1) for e in (-1, 0, 1)]
            c = [a for a in c if ok[a]]
            i = max(c, key=lambda a: V[a]) if c else None
        if i is None:
            comps.append(-1); continue
        if lab[i] < 0:
            fill(i, L); L += 1
        comps.append(int(lab[i]))
    assert comps == d['comp'], (comps, d['comp'])
    return V, lab, dmin, mn, comps


def arm_cat(J, a):
    best, cat = 1.5, 'noise'
    for k, f in enumerate(J['fils']):
        F = np.array(f['p']); dd = np.sqrt((((F - np.array(a[:3])) / np.array(J['psf'])) ** 2).sum(1)).min()
        if dd < best:
            best, cat = dd, 'own' if k == J['fil'] else 'other'
    return cat


def draw(axi, axs, J, name, title):
    d = J['res']['dec'][0]
    V, lab, dmin, mn, comps = components(J, d)
    vox = np.array(J['vox'])
    # the plane of the filaments: across y for crossings in xz, else across z
    xz = J['case'].startswith('cross_xz') or J['case'].startswith('pass_z')
    ax2 = 2 if xz else 1     # vertical axis of the panels (z or y)
    k = 1 if xz else 2       # axis across the plane
    M = np.array(J['mipxz'] if xz else J['mip'])
    nzyx = V.shape
    lo = [mn[0] * vox[0], mn[ax2] * vox[ax2]]
    hi = [(mn[0] + nzyx[2] - 1) * vox[0], (mn[ax2] + nzyx[2 - ax2] - 1) * vox[ax2]]
    ext = (-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[ax2], (M.shape[0] - 0.5) * vox[ax2])
    sub = M[int(lo[1] / vox[ax2]):int(hi[1] / vox[ax2]) + 1, int(lo[0] / vox[0]):int(hi[0] / vox[0]) + 1]
    axi.imshow(M, cmap='gray_r', origin='lower', extent=ext, vmin=np.percentile(sub, 5), vmax=np.percentile(sub, 99.5),
               interpolation='nearest', aspect='equal')
    for kf, f in enumerate(J['fils']):
        F = np.array(f['p'])
        axi.plot(F[:, 0], F[:, ax2], color=OWN if kf == J['fil'] else OTHER, lw=1.0, ls=(0, (1, 1.5)))
    R = np.array(J['res']['p'])
    axi.plot(R[:, 0], R[:, ax2], color='k', lw=0.8)
    # saliency in the plane through the entry
    ik = int(round(d['p0'][k] / vox[k])) - mn[k]
    sl = (lambda A: A[:, ik, :]) if xz else (lambda A: A[ik, :, :])
    S, Lb, Dm = sl(V), sl(lab), sl(dmin)
    S = np.where(S > 0, S, np.nan)
    sext = (lo[0] - 0.5 * vox[0], hi[0] + 0.5 * vox[0], lo[1] - 0.5 * vox[ax2], hi[1] + 0.5 * vox[ax2])
    cm = plt.get_cmap('Greys').copy(); cm.set_bad('white')
    axs.imshow(S, cmap=cm, origin='lower', extent=sext, vmin=0, vmax=np.nanpercentile(S, 99), interpolation='nearest', aspect='equal')
    X = np.linspace(lo[0], hi[0], S.shape[1]); Y = np.linspace(lo[1], hi[1], S.shape[0])
    axs.contour(X, Y, Dm, levels=[J['rtube'] + 0.5], colors='0.55', linewidths=0.8)
    c0 = comps[0]
    if c0 >= 0:
        axs.contour(X, Y, (Lb == c0).astype(float), levels=[0.5], colors=OWN, linewidths=1.0)
    for c in set(comps[1:]) - {c0, -1}:
        axs.contour(X, Y, (Lb == c).astype(float), levels=[0.5], colors=OTHER, linewidths=1.0)
    for ax in (axi, axs):
        ax.plot(d['p0'][0], d['p0'][ax2], 'x', ms=5, mew=1.1, color='k', zorder=7)
        for j, a in enumerate(d['arms']):
            c = arm_cat(J, a)
            ax.plot(a[0], a[ax2], '^', ms=4.5, mfc=OWN if c == 'own' else OTHER if c == 'other' else 'w', mec='k', mew=0.6, zorder=7)
        ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1], hi[1])
        ax.set_xticks([]); ax.set_yticks([])
        sd = J['psf'][0]
        ax.plot([lo[0] + 2, lo[0] + 2 + 5 * sd], [lo[1] + 2] * 2, color='k', lw=1.5, zorder=8)
    axi.set_title(title, fontsize=6, loc='left')
    axi.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-9, 12), textcoords='offset points', fontsize=9, fontweight='bold',
                 va='bottom')
    axi.text(0.98, 0.02, ('xz' if xz else 'xy') + f"; arms {len(d['arms'])}, components {len(set(c for c in comps if c >= 0))}",
             transform=axi.transAxes, fontsize=5.5, ha='right', va='bottom', bbox=dict(fc='w', ec='none', alpha=0.75, pad=1))
    axs.text(0.98, 0.02, f"saliency, plane {'y' if xz else 'z'} = {d['p0'][k]:.0f}", transform=axs.transAxes, fontsize=5.5,
             ha='right', va='bottom', bbox=dict(fc='w', ec='none', alpha=0.75, pad=1))


fig = plt.figure(figsize=(7.2, 7.6))
outer = fig.add_gridspec(2, 1, hspace=0.12, left=0.03, right=0.99, top=0.95, bottom=0.07)
for r in range(2):
    inner = outer[r].subgridspec(2, 4, hspace=0.05, wspace=0.08)
    for c in range(4):
        name, title = PANELS[4 * r + c]
        draw(fig.add_subplot(inner[0, c]), fig.add_subplot(inner[1, c]), json.load(open(D + name + '.json')), name, title)
from matplotlib.lines import Line2D
h = [Line2D([], [], color=OWN, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color=OTHER, lw=1, ls=(0, (1, 1.5))), Line2D([], [], color='k', lw=0.8),
     Line2D([], [], marker='x', ls='', ms=5, color='k'), Line2D([], [], marker='^', ls='', ms=4.5, mfc=OWN, mec='k'),
     Line2D([], [], marker='^', ls='', ms=4.5, mfc=OTHER, mec='k'), Line2D([], [], color='0.55', lw=0.8),
     Line2D([], [], color=OWN, lw=1), Line2D([], [], color=OTHER, lw=1)]
fig.legend(h, ['own filament', 'other filament', 'trace (connectivity)', 'entry', 'arm on own', 'arm on other', 'tube',
               "entry's component", 'other component with arms'], ncol=5, fontsize=6, frameon=False, loc='lower center',
           bbox_to_anchor=(0.5, 0.0), handlelength=1.8, columnspacing=1.0)
fig.savefig(D + 'd0_connect_ex.png', dpi=300)
fig.savefig(D + 'd0_connect_ex.pdf')
print('written')
