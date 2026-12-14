"""ExM_MT example 002, junction 5 (direction 2, 2) with the user preset of 2026-12-14: a xy, b xz maximum projections (z 0-35) with
the semi-auto trace (grey dashed), the one-click trace (blue), the stretch (thick blue), the tube's outline in xy (R_TUBE 7.5 SDs
around the stretch, thin grey), arm 0 (orange arrow, taken) and the points where mu1 fired within the 3 SDs after the join (held
back, orange dots); c distance of the one-click trace to the semi-auto trace and mu1 against the arc after the join.
Usage: exm002_j5.py trace.json roi.csv mip_j5.bin out"""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, CSV, MIP, OUT = sys.argv[1:5]
VOX, SD, R = 0.145, 2.3, 7.5
BLUE, ORANGE, GREY = '#257de0', '#f47230', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
L = open(CSV).read().split('\n'); k = L.index('Name,semi-auto002')
while not L[k].startswith('SegmentsNumber'): k += 1
ref = np.array([[float(v) for v in l.strip(',').split(',')[:3]] for l in L[k+1:] if l and not l.startswith(('Segment', 'End', 'BT_Roi'))])
with open(MIP, 'rb') as f:
    nx, ny, nz, x0, y0, z0 = struct.unpack('>6i', f.read(24))
    mz = np.frombuffer(f.read(4 * nx * ny), '>f4').reshape(ny, nx)
    my = np.frombuffer(f.read(4 * nx * nz), '>f4').reshape(nz, nx)
j = json.load(open(J)); d = j['dirs'][1]; dc = d['dec'][1]
sig = np.array(d['sig']); p = sig[:, :3] / VOX; arc = sig[:, 3] / VOX / SD
st = np.array(dc['stretch']) / VOX; a0 = np.array(dc['arms'][0]) ; a0p = a0[:3] / VOX; a0d = a0[3:6]
tgt = np.array(dc['target']) / VOX; it = int(np.argmin(np.linalg.norm(p - tgt, axis=1)))
held = [i for i in range(it, len(p)) if arc[i] - arc[it] < 3 and int(sig[i, 8]) & 1]
fig = plt.figure(figsize=(7.2, 3.0))
gs = fig.add_gridspec(1, 3, width_ratios=[1, 1, 1.1], wspace=0.35)
for c, (img, ax2, lab) in enumerate([(mz, 1, 'y'), (my, 2, 'z')]):
    ax = fig.add_subplot(gs[c]); o = (x0, y0, z0)[ax2]; n = (ny, nz)[c]
    lo, hi = np.percentile(img, [1, 99.8])
    ax.imshow(img, cmap='gray', vmin=lo, vmax=hi, extent=(x0, x0 + nx, o + n, o), interpolation='nearest', aspect='equal')
    ax.plot(ref[:, 0], ref[:, ax2], color=GREY, lw=1.0, ls='--')
    ax.plot(p[:, 0], p[:, ax2], color=BLUE, lw=0.9)
    ax.plot(st[:, 0], st[:, ax2], color=BLUE, lw=3, alpha=0.5)
    if c == 0:
        gx, gy = np.meshgrid(np.arange(x0, x0 + nx, 0.5), np.arange(y0, y0 + ny, 0.5))
        dd = np.min(np.hypot(gx[..., None] - st[:, 0], gy[..., None] - st[:, 1]), axis=2) / SD
        ax.contour(gx, gy, dd, levels=[R], colors=[GREY], linewidths=0.6)
    ax.annotate('', xy=(a0p[0] + 8 * a0d[0], a0p[ax2] + 8 * a0d[ax2]), xytext=(a0p[0], a0p[ax2]),
                arrowprops=dict(arrowstyle='->', color=ORANGE, lw=1.2))
    ax.plot(p[held, 0], p[held, ax2], 'o', ms=2.5, color=ORANGE, mec='none')
    p0 = np.array(dc['p0']) / VOX; ax.plot(p0[0], p0[ax2], 'o', ms=3.5, mfc='white', mec='k', mew=0.6)
    ax.set_xlim(x0, x0 + nx); ax.set_ylim(o + n, o); ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.15, 1.03, 'ab'[c], transform=ax.transAxes, fontsize=9, fontweight='bold')
ax = fig.add_subplot(gs[2])
dm = np.array([np.min(np.linalg.norm(ref - q, axis=1)) for q in p]) / SD
s = slice(max(0, it - 15), min(len(p), it + 45)); x = arc[s] - arc[it]
ax.plot(x, dm[s], color=BLUE, lw=1, label='distance to semi-auto (SDs)')
ax.axhline(1.5, color=GREY, lw=0.6, ls=':')
ax2 = ax.twinx(); ax2.spines['top'].set_visible(False)
ax2.plot(x, sig[s, 4], color=ORANGE, lw=1, label='mu1'); ax2.axhline(0.94, color=ORANGE, lw=0.6, ls=':')
ax.axvspan(0, 3, color=GREY, alpha=0.3, lw=0)
ax.set_xlabel('arc after the join to arm 0 (SDs)'); ax.set_ylabel('distance to semi-auto (SDs)'); ax2.set_ylabel('mu1')
ax.text(1.5, ax.get_ylim()[1] * 0.92, 'trigger\nheld', ha='center', fontsize=6, va='top')
h1, l1 = ax.get_legend_handles_labels(); h2, l2 = ax2.get_legend_handles_labels()
ax.legend(h1 + h2, l1 + l2, loc='upper left', fontsize=6, frameon=False, bbox_to_anchor=(0, 1.15))
ax.text(-0.2, 1.03, 'c', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
