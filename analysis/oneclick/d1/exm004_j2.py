"""Example 004, junction 2 (direction 1, stall): why the arm on the semi-auto filament is not taken (2026-12-15). a xy (z 98-140),
b xz (y 336-372) maximum projections; semi-auto (white dashed), one-click (blue), the arms (circles: taken orange, not connected white).
c the connectivity's measure (Sato, alpha 0.5) along the semi-auto trace (maximum over the 3x3x3 voxels around each point) against the
arc length from the entry; grey: the reference points (the 10 trace points up to the entry at a stall); dashed: the threshold 0.2 x the
reference as used (stall: those 10 points) and as the trailing reference would give it (median 4-12 SDs of trace before the entry, the
points inside the stored box). Usage: exm004_j2.py field/trace001.json roi.csv mip_xy.bin mip_xz.bin out"""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, CSV, MXY, MXZ, OUT = sys.argv[1:6]
V = 0.145; SDA = np.array([2.3, 2.3, 2.6])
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
j = json.load(open(J)); d = j['dirs'][0]; dc = d['dec'][1]; F = dc['field']
p = np.array(d['p']) / V; p0 = np.array(dc['p0']) / V; arms = [np.array(a[:3]) / V for a in dc['arms']]
nx, ny, nz = F['dims']; mn = np.array(F['min'])
M = np.array(F['m'], np.float32).reshape(nz, ny, nx)
def m3(q):
    v = np.round(q).astype(int) - mn
    if (v < 1).any() or v[0] >= nx - 1 or v[1] >= ny - 1 or v[2] >= nz - 1: return np.nan
    return M[v[2] - 1:v[2] + 2, v[1] - 1:v[1] + 2, v[0] - 1:v[0] + 2].max()
def mv(q):
    v = np.round(q).astype(int) - mn
    if (v < 0).any() or v[0] >= nx or v[1] >= ny or v[2] >= nz: return np.nan
    return M[v[2], v[1], v[0]]
#reference points: the 10 trace points up to the entry; trailing: 4-12 SDs of trace before the entry
iT = int(np.argmin(((p - p0) ** 2).sum(1)))
arc = np.concatenate([[0], np.cumsum(np.sqrt(((np.diff(p, axis=0) / SDA) ** 2).sum(1)))]); back = arc[iT] - arc
refStall = F['ref']; trail = [mv(p[i]) for i in range(iT + 1) if 4 <= back[i] <= 12]; trail = np.array([t for t in trail if t == t])
refTrail = np.median(trail)
print('reference at the stall %.2f (threshold %.2f); trailing %.2f from %d points (threshold %.2f)' % (refStall, 0.2 * refStall, refTrail, len(trail), 0.2 * refTrail))
fig = plt.figure(figsize=(7.2, 5.0)); gs = fig.add_gridspec(2, 2, height_ratios=[1.2, 0.75], hspace=0.38, wspace=0.25)
for c, (fn, ax2, lab, xy) in enumerate([(MXY, 1, 'y', True), (MXZ, 2, 'z', False)]):
    ax = fig.add_subplot(gs[0, c]); img, ext = mip(fn, xy); lo, hi = np.percentile(img, [1, 99.7])
    ax.imshow(img, cmap='gray', vmin=lo, vmax=hi, extent=ext, interpolation='nearest', aspect='equal')
    box = lambda q: (q[:, 0] > ext[0]) & (q[:, 0] < ext[1]) & (q[:, ax2] > min(ext[2:])) & (q[:, ax2] < max(ext[2:]))
    m = box(ref); ax.plot(np.where(m, ref[:, 0], np.nan), ref[:, ax2], color='w', lw=1, ls='--', dashes=(3, 2), label='semi-auto')
    q = box(p); ax.plot(np.where(q, p[:, 0], np.nan), p[:, ax2], color=BLUE, lw=1, label='one-click')
    ax.plot(p0[0], p0[ax2], 'x', color='#ffd23f', ms=5, mew=1.2, label='entry (stall)')
    for a, (col, nm) in zip(arms, [(ORANGE, 'arm 0, taken'), ('w', 'arm 1, not connected')]):
        ax.plot(a[0], a[ax2], 'o', ms=6, mfc='none', mec=col, mew=1.2, label=nm)
    ax.set_xlim(ext[0], ext[1]); ax.set_ylim(ext[2], ext[3]); ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.16, 1.02, 'ab'[c], transform=ax.transAxes, fontsize=9, fontweight='bold')
    if c == 0: ax.legend(loc='lower left', fontsize=5.5, frameon=False, labelcolor='w')
ax = fig.add_subplot(gs[1, :])
iE = int(np.argmin(((ref - p0) ** 2).sum(1)))
ra = np.concatenate([[0], np.cumsum(np.sqrt(((np.diff(ref, axis=0) / SDA) ** 2).sum(1)))]); ra = ra - ra[iE]
mm = np.array([m3(r) for r in ref]); sel = (ra > -9) & (ra < 17)
ax.plot(ra[sel], mm[sel] / refStall, color=BLUE, lw=1, label='semi-auto trace')
pa = -(back[:iT + 1]); pm = np.array([m3(q) for q in p[:iT + 1]]); s2 = pa > -9
ax.plot(pa[s2], pm[s2] / refStall, color=GREY, lw=1, label='one-click trace before the entry')
r0 = arc[max(0, iT - 10)] - arc[iT]; ax.axvspan(r0, 0, color=GREY, alpha=0.35, lw=0, label='reference points (stall)')
ax.axhline(0.2, color=ORANGE, lw=0.8, ls='--', label='threshold 0.2 x reference (stall)')
ax.axhline(0.2 * refTrail / refStall, color=BLUE, lw=0.8, ls='--', label='0.2 x trailing reference (4-12 SDs back)')
ia = int(np.argmin(((ref - arms[1]) ** 2).sum(1))); ax.axvline(ra[ia], color='k', lw=0.6, ls=':'); ax.text(ra[ia], 1.02, 'arm 1', ha='center', fontsize=6)
ax.axvline(0, color='k', lw=0.6, ls=':'); ax.text(0, 1.02, 'entry', ha='center', fontsize=6)
ax.set_xlabel('arc length along the semi-auto trace from the entry (SDs)'); ax.set_ylabel('Sato / reference (stall)')
ax.set_ylim(0, 1.15); ax.legend(loc="upper right", bbox_to_anchor=(1, 0.93), fontsize=5.5, frameon=False, ncol=2)
ax.text(-0.07, 1.02, 'c', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=300, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
