"""D0: the tube of a decision as exported by ResolverExamples -eig (saliency "v" and hessian eigenvalues "l", largest first), the
tube mask, line measures from the eigenvalues and 26-connected components. Used by sato.py and sato_fig.py."""
import numpy as np
from collections import deque


def load_tube(J, d):
    S = d['sal']; nx, ny, nz = S['dims']; mn = np.array(S['min'])
    V = np.array(S['v']).reshape(nz, ny, nx)
    L = np.array(S['l']).reshape(nz, ny, nx, 3)
    vox, psf = np.array(J['vox']), np.array(J['psf'])
    zz, yy, xx = np.meshgrid(np.arange(nz) + mn[2], np.arange(ny) + mn[1], np.arange(nx) + mn[0], indexing='ij')
    P = np.stack([xx * vox[0], yy * vox[1], zz * vox[2]], -1)
    dmin = np.full(V.shape, np.inf)
    for q in d['stretch']:
        dmin = np.minimum(dmin, np.sqrt((((P - np.array(q)) / psf) ** 2).sum(-1)))
    return V, L, dmin, mn


def ours(L):
    """SteerableLineFilter.saliency: line direction = smallest |lambda|; 0 if one of the other two is positive, else minus their sum"""
    a = np.abs(L); k = a.argmin(-1)
    o = np.where(np.arange(3)[None, None, None, :] == k[..., None], 0.0, L)
    return np.where((o > 0).any(-1), 0.0, -o.sum(-1))


def sato(L, alpha=0.25, g12=1.0, g23=1.0):
    """Sato et al. 1998 (as recalled): l1 >= l2 >= l3; |l3| (l2/l3)^g23 w(l1; l2), w = (1 + l1/|l2|)^g12 for l1 <= 0,
    (1 - alpha l1/|l2|)^g12 for 0 < l1 < |l2|/alpha; 0 otherwise (l2 >= 0 too)"""
    l1, l2, l3 = L[..., 0], L[..., 1], L[..., 2]
    ok = (l2 < 0) & (l3 < 0)
    a2 = np.where(ok, -l2, 1.0)
    w = np.where(l1 <= 0, 1 + l1 / a2, 1 - alpha * l1 / a2)
    ok &= w > 0
    w = np.clip(w, 0, None)
    return np.where(ok, np.abs(l3) * (np.where(ok, l2 / np.where(ok, l3, 1), 0)) ** g23 * w ** g12, 0.0)


def components(ok, nodes, vox, mn):
    """labels of the 26-connected components of ok (z, y, x) reached from the nodes (physical {x, y, z, ...}); a node on an empty
    voxel moves to its most salient non-empty neighbour (by ok only: the first found); -1 if none"""
    nz, ny, nx = ok.shape
    lab = -np.ones(ok.shape, int)
    comps, L = [], 0
    for node in nodes:
        g = np.round(np.array(node[:3]) / vox).astype(int) - mn; i = (g[2], g[1], g[0])
        if not (0 <= i[0] < nz and 0 <= i[1] < ny and 0 <= i[2] < nx):
            comps.append(-1); continue
        if not ok[i]:
            c = [(i[0] + a, i[1] + b, i[2] + e) for a in (-1, 0, 1) for b in (-1, 0, 1) for e in (-1, 0, 1)]
            c = [a for a in c if 0 <= a[0] < nz and 0 <= a[1] < ny and 0 <= a[2] < nx and ok[a]]
            i = c[0] if c else None
        if i is None:
            comps.append(-1); continue
        if lab[i] < 0:
            q = deque([i]); lab[i] = L
            while q:
                z, y, x = q.popleft()
                for dz in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        for dx in (-1, 0, 1):
                            a = (z + dz, y + dy, x + dx)
                            if 0 <= a[0] < nz and 0 <= a[1] < ny and 0 <= a[2] < nx and ok[a] and lab[a] < 0:
                                lab[a] = L; q.append(a)
            L += 1
        comps.append(int(lab[i]))
    return comps, lab


def arm_cat(J, a):
    """the arm's filament: own (or the continuation of a BRIDGE probe), other, noise (none within 1.5 SDs)"""
    own = {J['fil']} | ({J['cont']} if J['role'] == 'BRIDGE' else set())
    best, cat = 1.5, 'noise'
    for k, f in enumerate(J['fils']):
        F = np.array(f['p']); dd = np.sqrt((((F - np.array(a[:3])) / np.array(J['psf'])) ** 2).sum(1)).min()
        if dd < best:
            best, cat = dd, 'own' if k in own else 'other'
    return cat
