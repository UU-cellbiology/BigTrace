"""ExM_MT example 002, direction 2 between x 30 and 190 with the user preset of 2026-12-14: a xy maximum projection (z 5-50), b xz
maximum projection of the slab y 470-498, with the semi-auto trace (white dashed), the one-click trace (blue), decisions numbered
per click (orange: joined an arm) and the arms of junction 14 (arrows; orange: taken, green: arm 0, on the semi-auto trace, paired
with arm 3); c saliency along both against x.
Usage: exm002_x77.py trace.json roi.csv mip_xy.bin mip_xz.bin profile.csv out"""
import json, struct, sys
import numpy as np, pandas as pd, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, CSV, MXY, MXZ, PROF, OUT = sys.argv[1:7]
VOX = 0.145
BLUE, ORANGE, GREY, GREEN = '#257de0', '#f47230', '#bdbdbd', '#3cb371'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
L = open(CSV).read().split('\n'); k = L.index('Name,semi-auto002')
while not L[k].startswith('SegmentsNumber'): k += 1
ref = np.array([[float(v) for v in l.strip(',').split(',')[:3]] for l in L[k+1:] if l and not l.startswith(('Segment', 'End', 'BT_Roi'))])
def mip(fn, which):
    with open(fn, 'rb') as f:
        nx, ny, nz, x0, y0, z0 = struct.unpack('>6i', f.read(24))
        a = np.frombuffer(f.read(4 * nx * ny), '>f4').reshape(ny, nx); b = np.frombuffer(f.read(4 * nx * nz), '>f4').reshape(nz, nx)
    return (a, (x0, x0 + nx, y0 + ny, y0)) if which == 'xy' else (b, (x0, x0 + nx, z0 + nz, z0))
j = json.load(open(J)); d = j['dirs'][1]; n1 = len(j['dirs'][0]['dec'])
p = np.array(d['p']) / VOX
fig = plt.figure(figsize=(7.2, 6.2))
gs = fig.add_gridspec(3, 1, height_ratios=[1, 0.75, 0.7], hspace=0.45)
for r, (fn, ax2, lab) in enumerate([(MXY, 1, 'y'), (MXZ, 2, 'z')]):
    ax = fig.add_subplot(gs[r]); img, ext = mip(fn, 'xy' if r == 0 else 'xz')
    lo, hi = np.percentile(img, [1, 99.7])
    ax.imshow(img, cmap='gray', vmin=lo, vmax=hi, extent=ext, interpolation='nearest', aspect='equal')
    m = (ref[:, 0] > ext[0]) & (ref[:, 0] < ext[1]) & (ref[:, 1] > 440)
    ax.plot(ref[m, 0], ref[m, ax2], color='w', lw=1.0, ls='--', dashes=(3, 2))
    q = (p[:, 0] > ext[0]) & (p[:, 0] < ext[1]) & (p[:, 1] > 440)
    ax.plot(p[q, 0], p[q, ax2], color=BLUE, lw=1.1)
    for nn, dc in enumerate(d['dec']):
        p0 = np.array(dc['p0']) / VOX
        if not (ext[0] < p0[0] < ext[1] and p0[1] > 440): continue
        ax.plot(p0[0], p0[ax2], 'o', ms=3.5, mec='k', mew=0.5, mfc='white' if dc['kind'] == 'KEEP' else ORANGE)
        ax.annotate(str(n1 + nn + 1), (p0[0], p0[ax2]), xytext=(2, 3), textcoords='offset points', fontsize=6, color='w')
        if n1 + nn + 1 == 14:
            for ai, a in enumerate(dc['arms']):
                ap = np.array(a[:3]) / VOX; ad = np.array(a[3:6])
                col = ORANGE if ai == dc['arm'] else GREEN if ai in (0, 3) else GREY
                ax.annotate('', xy=(ap[0] + 9 * ad[0], ap[ax2] + 9 * ad[ax2]), xytext=(ap[0], ap[ax2]), arrowprops=dict(arrowstyle='->', color=col, lw=1.2))
    ax.set_xlim(ext[0], ext[1]); ax.set_ylim(ext[2], ext[3]); ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.07, 1.03, 'ab'[r], transform=ax.transAxes, fontsize=9, fontweight='bold')
ax = fig.add_subplot(gs[2]); pr = pd.read_csv(PROF)
for lab, col, nm in [('ref', GREY, 'semi-auto'), ('oc', BLUE, 'one-click')]:
    s = pr[pr.label == lab]; ax.plot(s.x, s.sal, '.', ms=2.5, color=col, label=nm)
dc14 = d['dec'][14 - n1 - 1]; ax.axhline(dc14['salRef'], color='k', lw=0.6, ls=':'); ax.axhline(0.25 * dc14['salRef'], color='k', lw=0.6, ls='--')
ax.set_xlim(30, 190); ax.set_xlabel('x (voxels)'); ax.set_ylabel('saliency (max within 1 voxel)')
ax.legend(loc='upper right', fontsize=6, frameon=False, ncol=2)
ax.text(-0.07, 1.03, 'c', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
