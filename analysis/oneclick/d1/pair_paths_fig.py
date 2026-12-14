"""The cheapest tube paths between the entry and the arms of one decision over the image (2026-12-14): a xy, b xz maximum projections
(box from MipBox) with the semi-auto trace (white dashed), the one-click trace (thin blue), the paths (solid: the pairing chosen,
E-a1 + a0-a3; dashed: the other, E-a0 + a1-a3) labelled with their path cost (pair_paths.py). Usage: pair_paths_fig.py trace.json
roi.csv roiName mip_xy.bin mip_xz.bin dir dec out"""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, CSV, NAME, MXY, MXZ, DIR, DEC, OUT = sys.argv[1:9]; DIR, DEC = int(DIR) - 1, int(DEC) - 1
VOX = 0.145
BLUE, ORANGE, GREEN, GREY = '#257de0', '#f47230', '#3cb371', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
L = open(CSV).read().split('\n'); k = L.index('Name,' + NAME)
while not L[k].startswith('SegmentsNumber'): k += 1
ref = []
for l in L[k+1:]:
    if l.startswith(('BT_Roi', 'End')): break
    if l and not l.startswith('Segment'): ref.append([float(v) for v in l.strip(',').split(',')[:3]])
ref = np.array(ref)
def mip(fn, xy):
    with open(fn, 'rb') as f:
        nx, ny, nz, x0, y0, z0 = struct.unpack('>6i', f.read(24))
        a = np.frombuffer(f.read(4 * nx * ny), '>f4').reshape(ny, nx); b = np.frombuffer(f.read(4 * nx * nz), '>f4').reshape(nz, nx)
    return (a, (x0, x0 + nx, y0 + ny, y0)) if xy else (b, (x0, x0 + nx, z0 + nz, z0))
j = json.load(open(J)); d = j['dirs'][DIR]; dc = d['dec'][DEC]
pc = {r['pair']: r['path_cost'] for r in json.load(open(J.replace('.json', f'_d{DIR + 1}j{DEC + 1}_pairs.json')))}
nodes = [np.array(dc['p0']) / VOX] + [np.array(a[:3]) / VOX for a in dc['arms']]
name = lambda i: 'E' if i == 0 else f'a{i - 1}'
style = {'E-a1': (ORANGE, '-'), 'a0-a3': (GREEN, '-'), 'E-a0': (ORANGE, '--'), 'a1-a3': (GREEN, '--')}
p = np.array(d['p']) / VOX
fig, axs = plt.subplots(1, 2, figsize=(7.2, 3.2), gridspec_kw=dict(wspace=0.3))
for c, (fn, ax2, lab) in enumerate([(MXY, 1, 'y'), (MXZ, 2, 'z')]):
    ax = axs[c]; img, ext = mip(fn, c == 0)
    lo, hi = np.percentile(img, [1, 99.7])
    ax.imshow(img, cmap='gray', vmin=lo, vmax=hi, extent=ext, interpolation='nearest', aspect='equal')
    m = (ref[:, 0] > ext[0]) & (ref[:, 0] < ext[1]) & (ref[:, 1] > 440)
    ax.plot(ref[m, 0], ref[m, ax2], color='w', lw=0.9, ls='--', dashes=(3, 2))
    q = (p[:, 0] > ext[0]) & (p[:, 0] < ext[1]) & (p[:, 1] > 440)
    ax.plot(p[q, 0], p[q, ax2], color=BLUE, lw=0.7, alpha=0.8)
    for pr in dc['pairs']:
        nm = f"{name(pr['i'])}-{name(pr['j'])}"
        if nm not in style: continue
        P = np.vstack([nodes[pr['i']], np.array(pr['path']) / VOX, nodes[pr['j']]]); col, ls = style[nm]
        ax.plot(P[:, 0], P[:, ax2], color=col, ls=ls, lw=2.2 if ls == '--' else 1.2, zorder=4 if ls == '--' else 3, label=f"{nm}: path cost {pc[nm]:.0f}°, chord {pr['cost']:.0f}°")
    for i, nd in enumerate(nodes[:5]):
        if i in (0, 1, 2, 4):
            ax.plot(nd[0], nd[ax2], 'o', ms=3, mfc='w', mec='k', mew=0.5)
            ax.annotate(name(i), (nd[0], nd[ax2]), xytext=(2, 3), textcoords='offset points', fontsize=6, color='w')
    ax.set_xlim(95, 165); ax.set_ylim((505, 465) if c == 0 else (50, 5)); ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.15, 1.03, 'ab'[c], transform=ax.transAxes, fontsize=9, fontweight='bold')
axs[0].legend(loc='upper left', bbox_to_anchor=(0, -0.22), fontsize=6, frameon=False, ncol=2)
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
