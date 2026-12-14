"""ExM_MT example 001: the trace as it is against the three changes (2026-12-14). a-c: xy projection with the semi-auto trace
(grey dashed) and the one-click trace (blue), decisions numbered (direction.junction; ARM filled orange, KEEP white): a the tracer as
it is, b the trailing saliency reference alone, c all three (trailing reference, follow limit 8 SDs, arm threshold 0.25); d share of
the semi-auto trace covered and decision time per setting. Usage: exm_compare.py roi.csv mip.bin out run_dir..."""
import json, struct, sys
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
CSV, MIP, OUT = sys.argv[1:4]; RUNS = sys.argv[4:]
VOX, SD = 0.145, 2.3
BLUE, ORANGE, GREY = '#257de0', '#f47230', '#bdbdbd'
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False})
L = open(CSV).read().split('\n'); k = L.index('Name,semi-auto')
while not L[k].startswith('SegmentsNumber'): k += 1
ref = np.array([[float(v) for v in l.strip(',').split(',')] for l in L[k+1:] if l and not l.startswith(('Segment', 'End'))])
with open(MIP, 'rb') as f:
    nx, ny, nz, x0, y0, z0 = struct.unpack('>6i', f.read(24))
    mz = np.frombuffer(f.read(4 * nx * ny), '>f4').reshape(ny, nx)
def dmin(a, b):
    return np.array([np.min(np.linalg.norm(b - q, axis=1)) for q in a])
names = {'off': 'as it is', 'salref': 'trailing salRef', 'sepmax': 'follow limit 8 SDs', 'salfrac': 'arm threshold 0.25',
         'all3': 'all three'}
J = {r.rstrip('/').split('/')[-1]: json.load(open(r + '/trace001.json')) for r in RUNS}
fig = plt.figure(figsize=(7.2, 7.4))
gs = fig.add_gridspec(4, 1, height_ratios=[1, 1, 1, 0.8], hspace=0.45)
lo, hi = np.percentile(mz, [1, 99.7])
for row, key in enumerate(['off', 'salref', 'all3']):
    ax = fig.add_subplot(gs[row]); j = J[key]
    ax.imshow(mz, cmap='gray', vmin=lo, vmax=hi, extent=(x0, x0 + nx, y0 + ny, y0), interpolation='nearest')
    ax.plot(ref[:, 0], ref[:, 1], color=GREY, lw=0.8, ls='--')
    for d in j['dirs']:
        p = np.array(d['p']) / VOX; ax.plot(p[:, 0], p[:, 1], color=BLUE, lw=1.0)
    for kk, d in enumerate(j['dirs']):
        for n, dc in enumerate(d['dec']):
            p0 = np.array(dc['p0']) / VOX
            ax.plot(p0[0], p0[1], 'o', ms=3.2, mec='k', mew=0.5, mfc=ORANGE if dc['kind'] != 'KEEP' else 'white')
            ax.annotate(f"{kk+1}.{n+1}", (p0[0], p0[1]), xytext=(1.5, 3 if n % 2 == 0 else -8), textcoords='offset points', fontsize=5.5, color='w')
    ax.set_xlim(x0, x0 + nx); ax.set_ylim(y0 + ny, y0); ax.set_ylabel('y (voxels)')
    if row == 2: ax.set_xlabel('x (voxels)')
    ax.set_title(names[key], fontsize=7, loc='left', pad=2)
    ax.text(-0.07, 1.02, 'abc'[row], transform=ax.transAxes, fontsize=9, fontweight='bold')
ax = fig.add_subplot(gs[3])
keys = [r.rstrip('/').split('/')[-1] for r in RUNS]
cov, tms = [], []
for key in keys:
    allp = np.vstack([np.array(d['p']) / VOX for d in J[key]['dirs']])
    cov.append(100 * np.mean(dmin(ref, allp) <= 1.5 * SD))
    tms.append(sum(dc['ms'] for d in J[key]['dirs'] for dc in d['dec']) / 1000)
xs = np.arange(len(keys))
ax.bar(xs - 0.18, cov, 0.36, color=BLUE, label='semi-auto trace covered (%)')
ax2 = ax.twinx(); ax2.spines['top'].set_visible(False)
ax2.bar(xs + 0.18, tms, 0.36, color=GREY, label='decision time (s)')
ax.set_xticks(xs); ax.set_xticklabels([names[k] for k in keys]); ax.set_ylabel('covered (%)'); ax2.set_ylabel('decision time (s)')
ax.set_ylim(0, 110)
for x, c, t in zip(xs, cov, tms):
    ax.text(x - 0.18, c + 2, f"{c:.0f}", ha='center', fontsize=6); ax2.text(x + 0.18, t + 0.08, f"{t:.1f}", ha='center', fontsize=6)
h1, l1 = ax.get_legend_handles_labels(); h2, l2 = ax2.get_legend_handles_labels()
ax.legend(h1 + h2, l1 + l2, loc='upper left', fontsize=6, frameon=False, ncol=2, bbox_to_anchor=(0, 1.18))
ax.text(-0.07, 1.02, 'd', transform=ax.transAxes, fontsize=9, fontweight='bold')
fig.savefig(OUT + '.png', dpi=200, bbox_inches='tight'); fig.savefig(OUT + '.pdf', bbox_inches='tight')
