"""ExM_MT example 001 (2026-12-14): one-click trace with the resolver against the semi-auto trace.
Inputs: the OneClickReplay -diag JSON, the profile and projections from the Prof scratch tool, the BigTrace ROI CSV.
a, b: maximum projections (xy, xz) with the semi-auto trace (grey), the one-click trace (blue), the decisions (numbers),
junction 1's stretch (thick) and where the filament crosses junction 3's tube (orange); c: saliency (one-sided tubeness)
along the semi-auto trace with each decision's reference and 0.5 x it (the arm threshold)."""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, PROF, MIP, OUT = sys.argv[1:5]
VOX = 0.145
BLUE, ORANGE, GREY = '#257de0', '#f47230', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
j = json.load(open(J))
pr = np.genfromtxt(PROF, delimiter=',', names=True)
with open(MIP, 'rb') as f:
    nx, ny, nz, x0, y0, z0 = struct.unpack('>6i', f.read(24))
    mz = np.frombuffer(f.read(4 * nx * ny), '>f4').reshape(ny, nx)
    my = np.frombuffer(f.read(4 * nx * nz), '>f4').reshape(nz, nx)
dirs = [np.array(d['p']) / VOX for d in j['dirs']]
decs = [(k, n, dc) for k, d in enumerate(j['dirs']) for n, dc in enumerate(d['dec'])]
fig = plt.figure(figsize=(7.2, 6.0))
gs = fig.add_gridspec(3, 1, height_ratios=[1.0, 1.05, 0.9], hspace=0.35)
for row, (img, ax2, lab, ext) in enumerate([(mz, 1, 'y', (x0, x0 + nx, y0 + ny, y0)), (my, 2, 'z', (x0, x0 + nx, z0 + nz, z0))]):
    ax = fig.add_subplot(gs[row])
    lo, hi = np.percentile(img, [1, 99.7])
    ax.imshow(img, cmap='gray', vmin=lo, vmax=hi, extent=ext, aspect='equal', interpolation='nearest')
    ax.plot(pr['x'], pr['y' if ax2 == 1 else 'z'], color=GREY, lw=0.8, ls='--', label='semi-auto')
    for i, p in enumerate(dirs):
        ax.plot(p[:, 0], p[:, ax2], color=BLUE, lw=0.9, label='one-click' if i == 0 else None)
    for k, n, dc in decs:
        p0 = np.array(dc['p0']) / VOX
        st = np.array(dc['stretch']) / VOX
        if len(st) > 3:
            ax.plot(st[:, 0], st[:, ax2], color=BLUE, lw=2.5, alpha=0.5)
        ax.plot(p0[0], p0[ax2], 'o', ms=3, mfc='white', mec='k', mew=0.6)
        ax.annotate(f"{k+1}.{n+1}", (p0[0], p0[ax2]), xytext=(2, -7 if (n % 2) else 3), textcoords='offset points', fontsize=6, color='w')
    ax.plot(331, 345 if ax2 == 1 else 141, 'x', color=ORANGE, ms=5, mew=1.2, label='filament on junction 3 tube (sal 0.43 x ref)')
    ax.set_xlim(x0, x0 + nx); ax.set_ylim(ext[2], ext[3])
    ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.06, 1.02, 'ab'[row], transform=ax.transAxes, fontsize=9, fontweight='bold')
    if row == 0:
        ax.legend(loc='lower right', fontsize=6, frameon=False, labelcolor='w')
ax = fig.add_subplot(gs[2])
ax.plot(pr['x'], pr['sal'], color=GREY, lw=0.9, label='saliency along semi-auto (max within 1 voxel)')
for k, n, dc in decs:
    x = dc['p0'][0] / VOX
    ax.plot([x - 6, x + 6], [dc['salRef']] * 2, color=BLUE, lw=1.5)
    ax.plot([x - 6, x + 6], [0.5 * dc['salRef']] * 2, color=BLUE, lw=0.8, ls=':')
    ax.annotate(f"{k+1}.{n+1}", (x, dc['salRef']), xytext=(0, 3), textcoords='offset points', fontsize=6, ha='center')
ax.plot(331, 0.43 * j['dirs'][0]['dec'][2]['salRef'], 'x', color=ORANGE, ms=5, mew=1.2)
ax.set_yscale('log'); ax.set_xlim(x0, x0 + nx)
ax.set_xlabel('x (voxels)'); ax.set_ylabel('saliency')
ax.plot([], [], color=BLUE, lw=1.5, label="decision's reference (salRef)"); ax.plot([], [], color=BLUE, lw=0.8, ls=':', label='arm threshold 0.5 x salRef')
ax.legend(loc='upper left', fontsize=6, frameon=False, ncol=3)
ax.text(-0.06, 1.02, 'c', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
