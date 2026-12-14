"""One-click replays of one click over the image (2026-12-14). Rows: one per run (label=dir), xy maximum projection with the semi-auto
trace (grey dashed), the one-click trace (blue), decisions numbered per click (ARM / MASKED filled orange, KEEP white); last row
xz of the first two runs. Usage: exm_runs.py roi.csv roiName mip.bin out label=run_dir ..."""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
CSV, NAME, MIP, OUT = sys.argv[1:5]
RUNS = [a.split('=', 1) for a in sys.argv[5:]]
VOX = 0.145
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
n = len(RUNS)
fig, axs = plt.subplots(1, n, figsize=(3.6 * n, 3.9))
axs = np.atleast_1d(axs)
for i, (lab, d) in enumerate(RUNS):
    ax = axs[i]; j = json.load(open(d + '/trace001.json'))
    lo, hi = np.percentile(mz, [1, 99.8])
    ax.imshow(mz, cmap='gray', vmin=lo, vmax=hi, extent=(x0, x0 + nx, y0 + ny, y0), interpolation='nearest')
    ax.plot(ref[:, 0], ref[:, 1], color=GREY, lw=0.9, ls='--')
    m = 0
    for dd in j['dirs']:
        p = np.array(dd['p']) / VOX; ax.plot(p[:, 0], p[:, 1], color=BLUE, lw=0.9)
    for dd in j['dirs']:
        for dc in dd['dec']:
            m += 1; p0 = np.array(dc['p0']) / VOX
            ax.plot(p0[0], p0[1], 'o', ms=3, mec='k', mew=0.5, mfc='white' if dc['kind'] == 'KEEP' else ORANGE)
            ax.annotate(str(m), (p0[0], p0[1]), xytext=(2, 2), textcoords='offset points', fontsize=5.5, color='w')
    ax.set_xlim(x0, x0 + nx); ax.set_ylim(y0 + ny, y0)
    ax.set_title(lab, fontsize=7, loc='left', pad=2); ax.set_xlabel('x (voxels)')
    if i == 0: ax.set_ylabel('y (voxels)')
    ax.text(-0.08, 1.02, 'abcdef'[i], transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
