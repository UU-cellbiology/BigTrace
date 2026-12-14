"""Example 002, direction 2: the drift into z between junction 14's join and the stall at junction 16 (2026-12-14). a xz maximum
projection of a thin slab (y 474-483), b xy (z 14-27); semi-auto trace (white dashed), one-click trace (blue), junction 14's join path
(orange), the entry headings of junctions 15 and 16 (arrows, 4 SDs long, from the point whose heading is the entry's), the arms of
junction 15 (squares) and 16 (triangles), the taken arm filled. c z along x of both traces, the 2 SD chords of the two headings shaded.
Usage: exm002_j15.py trace.json roi.csv mip_xz.bin mip_xy.bin out"""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, CSV, MXZ, MXY, OUT = sys.argv[1:6]
V = 0.145; SDV = 2.3
BLUE, ORANGE, GREY = '#257de0', '#f47230', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
L = open(CSV).read().split('\n'); k = next(n for n, l in enumerate(L) if l.startswith('Name,semi-auto'))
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
j = json.load(open(J)); d = j['dirs'][1]; p = np.array(d['p']) / V
D14, D15, D16 = d['dec'][9], d['dec'][10], d['dec'][11]
join = np.array(D14['path']) / V
arc = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
def chord(dc, back):
    """the heading's chord: 2 SDs of trace ending `back` SDs before the entry (2.5 after mu1, A or B with ENTRY_BACK_HEADING; 0 at a stall)"""
    i0 = np.argmin(np.linalg.norm(p - np.array(dc['p0']) / V, axis=1))
    i = np.searchsorted(arc, arc[i0] - back * SDV); j = np.searchsorted(arc, arc[i] - 2 * SDV)
    return p[j], p[i]
win = lambda x: (p[:, 0] > 48) & (p[:, 0] < 127) & (p[:, 1] > 455)
fig = plt.figure(figsize=(7.2, 5.4))
gs = fig.add_gridspec(2, 2, height_ratios=[1.1, 0.9], hspace=0.35, wspace=0.18)
for c, (fn, ax2, lab, xy) in enumerate([(MXZ, 2, 'z', False), (MXY, 1, 'y', True)]):
    ax = fig.add_subplot(gs[0, c]); img, ext = mip(fn, xy)
    lo, hi = np.percentile(img, [1, 99.7])
    ax.imshow(img, cmap='gray', vmin=lo, vmax=hi, extent=ext, interpolation='nearest', aspect='equal')
    m = (ref[:, 0] > 48) & (ref[:, 0] < 127) & (ref[:, 1] > 455)
    ax.plot(ref[m, 0], ref[m, ax2], color='w', lw=1, ls='--', dashes=(3, 2), label='semi-auto')
    q = win(p); ax.plot(p[q, 0], p[q, ax2], color=BLUE, lw=1.1, label='one-click')
    ax.plot(join[:, 0], join[:, ax2], color=ORANGE, lw=1.4, label='join path, junction 14')
    for dc, mk, nm in [(D15, 's', '15'), (D16, '^', '16')]:
        p0 = np.array(dc['p0']) / V; t0 = np.array(dc['t0'])
        e = p0 + t0 * 4 * SDV
        ax.annotate('', xy=(e[0], e[ax2]), xytext=(p0[0], p0[ax2]), arrowprops=dict(arrowstyle='->', color='#ffd23f', lw=1.2))
        ax.text(p0[0] + 1, p0[ax2] - 2, nm, color='#ffd23f', fontsize=7)
        for i, a in enumerate(dc['arms']):
            a = np.array(a[:3]) / V
            ax.plot(a[0], a[ax2], mk, ms=4, mec='w', mew=0.6, mfc='w' if i == dc['arm'] else 'none')
    ax.set_xlim(127, 48); ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.12, 1.02, 'ab'[c], transform=ax.transAxes, fontsize=9, fontweight='bold')
    if c == 0: ax.legend(loc='lower left', fontsize=6, frameon=False, labelcolor='w')
ax = fig.add_subplot(gs[1, :])
m = (ref[:, 0] > 48) & (ref[:, 0] < 127) & (ref[:, 1] > 455); q = win(p)
ax.plot(ref[m, 0], ref[m, 2], color=GREY, lw=1.2, label='semi-auto')
ax.plot(p[q, 0], p[q, 2], '.-', color=BLUE, lw=0.8, ms=2, label='one-click')
ax.plot(join[:, 0], join[:, 2], '.-', color=ORANGE, lw=1, ms=2, label='join path, junction 14')
for dc, nm, back in [(D15, '15', 2.5), (D16, '16', 0)]:
    a, b = chord(dc, back); p0 = np.array(dc['p0']) / V
    ax.axvspan(b[0], a[0], color=GREY, alpha=0.35, lw=0)
    ax.plot([a[0], b[0]], [a[2], b[2]], color='k', lw=1.4)
    ax.axvline(p0[0], color='k', lw=0.6, ls=':')
    ax.text((a[0] + b[0]) / 2, 11.5, f"heading {nm}: {np.degrees(np.arcsin(dc['t0'][2])):.0f}\u00B0 into z", fontsize=6, ha='center', va='top')
ax.set_xlim(127, 48); ax.set_ylim(40, 10); ax.set_xlabel('x (voxels)'); ax.set_ylabel('z (voxels)')
ax.legend(loc='lower left', fontsize=6, frameon=False)
ax.text(-0.07, 1.02, 'c', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
