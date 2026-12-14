"""Zoom on one decision of a OneClickReplay JSON (2026-12-14): a xy, b xz maximum projections of a box with the semi-auto trace (grey
dashed), the one-click trace (blue), the decision's stretch (thick blue), the tube outline in xy (R_TUBE around the stretch), its arms
(arrows, orange = taken), the points after it where the trigger fired without a decision (orange dots) and the next decision's entry
(white); c distance to the semi-auto trace and mu1, A, B after the separation point; grey: kept without the trigger (the stepper's
points out to R_TUBE + STEPPER_SD + 1 SDs from the stretch, then the 3 SD hold-off).
Usage: exm_zoom.py trace.json roi.csv roiName mip.bin dir dec out"""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
J, CSV, NAME, MIP, DIR, DEC, OUT = sys.argv[1:8]; DIR, DEC = int(DIR) - 1, int(DEC) - 1
VOX, SD, R, LEAVE, HOLD = 0.145, 2.3, 7.5, 7.5 + 2 + 1, 3
BLUE, ORANGE, GREY = '#257de0', '#f47230', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
L = open(CSV).read().split('\n'); k = L.index('Name,' + NAME)
while not L[k].startswith('SegmentsNumber'): k += 1
ref = []
for l in L[k+1:]:
    if l.startswith(('BT_Roi', 'End')): break
    if l and not l.startswith('Segment'): ref.append([float(v) for v in l.strip(',').split(',')[:3]])
ref = np.array(ref)
with open(MIP, 'rb') as f:
    nx, ny, nz, x0, y0, z0 = struct.unpack('>6i', f.read(24))
    mz = np.frombuffer(f.read(4 * nx * ny), '>f4').reshape(ny, nx)
    my = np.frombuffer(f.read(4 * nx * nz), '>f4').reshape(nz, nx)
j = json.load(open(J)); d = j['dirs'][DIR]; dc = d['dec'][DEC]
sig = np.array(d['sig']); p = sig[:, :3] / VOX; arc = sig[:, 3] / VOX / SD
st = np.array(dc['stretch']) / VOX
iS = int(np.argmin(np.linalg.norm(p - np.array(dc['pS']) / VOX, axis=1)))
nxt = d['dec'][DEC + 1]['p0'] if DEC + 1 < len(d['dec']) else None
iN = int(np.argmin(np.linalg.norm(p - np.array(nxt) / VOX, axis=1))) if nxt else len(p) - 1
dst = np.array([np.min(np.linalg.norm(st - q, axis=1)) for q in p]) / SD
iL = next((i for i in range(iS, len(p)) if dst[i] > LEAVE), iS)
iH = next((i for i in range(iL, len(p)) if arc[i] - arc[iL] >= HOLD), iL)
fired = [i for i in range(iS + 1, iN) if int(sig[i, 8])]
fig = plt.figure(figsize=(7.2, 3.0))
gs = fig.add_gridspec(1, 3, width_ratios=[1, 1, 1.1], wspace=0.4)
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
    for a_i, a in enumerate(dc['arms']):
        ap = np.array(a[:3]) / VOX; ad = np.array(a[3:6])
        ax.annotate('', xy=(ap[0] + 8 * ad[0], ap[ax2] + 8 * ad[ax2]), xytext=(ap[0], ap[ax2]),
                    arrowprops=dict(arrowstyle='->', color=ORANGE if a_i == dc['arm'] else 'w', lw=1.1))
    ax.plot(p[fired, 0], p[fired, ax2], 'o', ms=2.2, color=ORANGE, mec='none')
    for q, mfc in [(dc['p0'], 'k'), (nxt, 'white')]:
        if q is not None:
            q = np.array(q) / VOX; ax.plot(q[0], q[ax2], 'o', ms=3.5, mfc=mfc, mec='k', mew=0.6)
    ax.set_xlim(x0, x0 + nx); ax.set_ylim(o + n, o); ax.set_xlabel('x (voxels)'); ax.set_ylabel(f'{lab} (voxels)')
    ax.text(-0.18, 1.03, 'ab'[c], transform=ax.transAxes, fontsize=9, fontweight='bold')
ax = fig.add_subplot(gs[2])
dm = np.array([np.min(np.linalg.norm(ref - q, axis=1)) for q in p]) / SD
s = slice(max(0, iS - 10), min(len(p), iN + 10)); x = arc[s] - arc[iS]
ax.axvspan(0, arc[iH] - arc[iS], color=GREY, alpha=0.35, lw=0)
ax.plot(x, dm[s], color=BLUE, lw=1, label='distance to semi-auto (SDs)')
ax.axhline(1.5, color=BLUE, lw=0.5, ls=':')
ax2 = ax.twinx(); ax2.spines['top'].set_visible(False)
ax2.plot(x, sig[s, 4], color=ORANGE, lw=1, label='mu1')
B = np.where(sig[s, 7] > 0, sig[s, 6] / np.where(sig[s, 7] > 0, sig[s, 7], 1), np.nan)
ax2.plot(x, B, color='k', lw=0.8, label='B')
ax2.axhline(0.94, color=ORANGE, lw=0.5, ls=':'); ax2.axhline(1.25, color='k', lw=0.5, ls=':')
if nxt: ax.axvline(arc[iN] - arc[iS], color='k', lw=0.6)
ax.set_xlabel('arc after the separation point (SDs)'); ax.set_ylabel('distance to semi-auto (SDs)'); ax2.set_ylabel('mu1, B')
h1, l1 = ax.get_legend_handles_labels(); h2, l2 = ax2.get_legend_handles_labels()
ax.legend(h1 + h2, l1 + l2, loc='upper left', fontsize=6, frameon=False, bbox_to_anchor=(0, 1.2), ncol=2)
ax.text(-0.22, 1.03, 'c', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
print('separation arc %.1f, leave end %.1f SDs later, hold end %.1f SDs later, next decision %.1f SDs later; fired without decision: %d points, arcs %s'
      % (arc[iS], arc[iL] - arc[iS], arc[iH] - arc[iS], arc[iN] - arc[iS], len(fired), np.round(arc[fired] - arc[iS], 1)))
