"""Example 003, junction 4 (direction 1, path tie-break run): the arm search on the tube's shell (2026-12-14). a xy (z 0-25), b xz slab
(y 334-352) maximum projections; semi-auto (white dashed), one-click (blue), the stretch entry -> separation point (yellow), the shell's
line points with saliency >= SAL_FRAC x salRef: passed the direction test (|cos| to the outward normal >= 0.707, green) or not (orange,
size ~ saliency), the arm found (white circle). c along the semi-auto trace past the separation point: saliency / salRef and |cos| of the
shell's line points within 1.5 SDs of it. Usage: exm003_j4.py trace.json roi.csv mip_xy.bin mip_xz.bin out"""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, CSV, MXY, MXZ, OUT = sys.argv[1:6]
V = 0.145; SDA = np.array([2.3, 2.3, 2.6])
BLUE, ORANGE, GREEN, GREY = '#257de0', '#f47230', '#3cb371', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
L = open(CSV).read().split('\n'); k = next(n for n, l in enumerate(L) if l.startswith(('Name,semiauto', 'Name,semi-auto')))
while not L[k].startswith('SegmentsNumber'): k += 1
ref = []
for l in L[k + 1:]:
    if l.startswith(('BT_Roi', 'End')): break
    if l and not l.startswith('Segment'): ref.append([float(v) for v in l.strip(',').split(',')[:3]])
ref = np.array(ref)
def mip(fn, xy):
    with open(fn, 'rb') as f:
        nx, ny, nz, x0, y0, z0 = struct.unpack('>6i', f.read(24))
        a = np.frombuffer(f.read(4 * nx * ny), '>f4').reshape(ny, nx); b = np.frombuffer(f.read(4 * nx * nz), '>f4').reshape(nz, nx)
    return (a, (x0 - .5, x0 + nx - .5, y0 + ny - .5, y0 - .5)) if xy else (b, (x0 - .5, x0 + nx - .5, z0 + nz - .5, z0 - .5))
j = json.load(open(J)); d = j['dirs'][0]; dc = d['dec'][3]
p = np.array(d['p']) / V; S = np.array(dc['shell']); S[:, :3] /= V
st = np.array(dc['stretch']) / V; p0 = np.array(dc['p0']) / V; pS = np.array(dc['pS']) / V
lp = S[(S[:, 5] == 1) & (S[:, 4] >= 0.25)]; ok = lp[:, 6] >= 0.707
fig = plt.figure(figsize=(7.2, 5.2)); gs = fig.add_gridspec(2, 2, height_ratios=[1.15, 0.8], hspace=0.4, wspace=0.2)
for c, (fn, ax2, lab, xy) in enumerate([(MXY, 1, 'y', True), (MXZ, 2, 'z', False)]):
    ax = fig.add_subplot(gs[0, c]); img, ext = mip(fn, xy); lo, hi = np.percentile(img, [1, 99.7])
    ax.imshow(img, cmap='gray', vmin=lo, vmax=hi, extent=ext, interpolation='nearest', aspect='equal')
    sel = (lp[:, 1] > 334) & (lp[:, 1] < 352) if not xy else (lp[:, 2] < 25)
    ax.scatter(lp[sel & ~ok, 0], lp[sel & ~ok, ax2], s=3 + 6 * lp[sel & ~ok, 4], c=ORANGE, lw=0, alpha=0.8, label='line point, direction > 45°')
    ax.scatter(lp[sel & ok, 0], lp[sel & ok, ax2], s=3 + 6 * lp[sel & ok, 4], c=GREEN, lw=0, label='line point, passed')
    m = (ref[:, 0] > ext[0]) & (ref[:, 0] < ext[1])
    ax.plot(ref[m, 0], ref[m, ax2], color='w', lw=1, ls='--', dashes=(3, 2), label='semi-auto')
    q = (p[:, 0] > ext[0]) & (p[:, 0] < ext[1]); ax.plot(p[q, 0], p[q, ax2], color=BLUE, lw=1, label='one-click')
    ax.plot(st[:, 0], st[:, ax2], color='#ffd23f', lw=1.8, label='stretch')
    for a in dc['arms']:
        a = np.array(a[:3]) / V; ax.plot(a[0], a[ax2], 'o', ms=5, mfc='none', mec='w', mew=1)
    ax.set_xlim(ext[0], ext[1]); ax.set_ylim(ext[2], ext[3]); ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.13, 1.02, 'ab'[c], transform=ax.transAxes, fontsize=9, fontweight='bold')
    if c == 0: ax.legend(loc='lower left', fontsize=5.5, frameon=False, labelcolor='w', markerscale=2)
ax = fig.add_subplot(gs[1, :])
dref = np.array([np.sqrt((((ref - s[:3]) / SDA) ** 2).sum(1)).min() for s in lp]); nr = dref < 1.5
ax.scatter(lp[nr, 0], lp[nr, 4], s=8, c=BLUE, lw=0, label='saliency / salRef')
ax.scatter(lp[nr, 0], lp[nr, 6], s=8, c=ORANGE, lw=0, label='|cos| line direction to outward normal')
ax.axhline(0.707, color=ORANGE, lw=0.6, ls='--'); ax.axhline(0.25, color=BLUE, lw=0.6, ls='--')
ax.set_xlabel('x (voxels)'); ax.set_ylabel('value'); ax.legend(loc='upper left', fontsize=6, frameon=False)
ax.set_title("shell line points within 1.5 SDs of the semi-auto trace", fontsize=7, loc='left')
ax.text(-0.07, 1.02, 'c', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
