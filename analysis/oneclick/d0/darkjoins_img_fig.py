"""D0: the images under the wrong joins of d0_darkjoins (same examples, same crops), noise-free (SNR 0, top) and at SNR 6
(bottom, same seed), without the traces. Maximum projection along z (ResolverExamples -rtube 10 -out d0/darkjoins <name>_snr0/6:...);
the crop is the one of d0_darkjoins (the decision's entry, arms and join). Grey scale per panel: 5th to 99.5th percentile of the crop."""
import os, json
import numpy as np, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt

D = os.path.dirname(os.path.abspath(__file__)) + '/darkjoins/'
plt.rcParams.update({'font.size': 7, 'axes.linewidth': 0.6})
PANELS = [('a', 1, 'Crossing 45 deg, own 0.5x (other 2x)'), ('b', 0, 'Passing in z, 30 deg, 4 SDs'),
          ('c', 0, 'Contact ending, 15 deg'), ('d', 1, 'Contact passing, 15 deg'),
          ('e', 0, 'Empty gap 10 SDs, parallel decoy'), ('f', 0, 'Dim segment 0.25x, 20 SDs'),
          ('g', 0, 'Straight bundle, 20 deg'), ('h', 0, 'Bending crossing, R 16 SD, 30 deg')]

def crop(J, k):
    d = J['res']['dec'][k]
    P = np.array([d['p0'][:2]] + [a[:2] for a in d['arms']] + [q[:2] for q in d['joinPts']])
    c = (P.min(0) + P.max(0)) / 2; h = max((P.max(0) - P.min(0)).max() / 2 + 8, 16)
    return c[0] - h, c[0] + h, c[1] - h, c[1] + h, J['psf'][0]

def image(ax, J, box):
    x0, x1, y0, y1, sd = box
    vox = np.array(J['vox']); M = np.array(J['mip'])
    sub = M[max(0, int(y0 / vox[1])):int(y1 / vox[1]) + 1, max(0, int(x0 / vox[0])):int(x1 / vox[0]) + 1]
    ax.imshow(M, cmap='gray_r', origin='lower', extent=(-0.5 * vox[0], (M.shape[1] - 0.5) * vox[0], -0.5 * vox[1], (M.shape[0] - 0.5) * vox[1]),
              vmin=np.percentile(sub, 5), vmax=np.percentile(sub, 99.5), interpolation='nearest')
    ax.set_xlim(x0, x1); ax.set_ylim(y0, y1); ax.set_aspect('equal')
    ax.set_xticks([]); ax.set_yticks([])
    w = x1 - x0
    ax.plot([x0 + 0.05 * w, x0 + 0.05 * w + 5 * sd], [y0 + 0.05 * w] * 2, color='k', lw=1.5)
    ax.text(x0 + 0.05 * w + 2.5 * sd, y0 + 0.07 * w, '5 SD', ha='center', va='bottom', fontsize=5.5, color='k')

fig = plt.figure(figsize=(7.2, 8.2))
outer = fig.add_gridspec(2, 1, hspace=0.12, left=0.05, right=0.99, top=0.95, bottom=0.01)
for r in range(2):
    inner = outer[r].subgridspec(2, 4, hspace=0.04, wspace=0.12)
    for c in range(4):
        name, k, title = PANELS[4 * r + c]
        J = json.load(open(D + name + '.json'))
        box = crop(J, k)
        for j, snr in enumerate([0, 6]):
            ax = fig.add_subplot(inner[j, c])
            image(ax, json.load(open(D + f'{name}_snr{snr}.json')), box)
            if c == 0:
                ax.set_ylabel(f'SNR {snr}', fontsize=7)
            if j == 0:
                ax.set_title(title, fontsize=6.2, loc='left')
                ax.annotate(name, xy=(0, 1), xycoords='axes fraction', xytext=(-10, 14), textcoords='offset points', fontsize=9,
                            fontweight='bold', va='bottom')
fig.savefig(D + 'd0_darkjoins_images.png', dpi=300)
fig.savefig(D + 'd0_darkjoins_images.pdf')
print('written')
