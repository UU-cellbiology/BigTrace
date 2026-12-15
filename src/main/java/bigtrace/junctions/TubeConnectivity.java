package bigtrace.junctions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

import net.imglib2.type.numeric.RealType;
import bigtrace.linefield.MovingBoxLineField;
import bigtrace.linefield.SteerableLineFilter;

/** Connectivity through the junction tube (FilamentResolver.bConnect): which of the entry and the arms are joined by the image inside
 * the tube, and the path between two of them.
 * <ul>
 * <li>The tube: the voxels of the field (the trace's grid) within R_TUBE + TUBE_TOL SDs of the stretch; a voxel is non-empty if its
 * line measure is above CONNECT_FRAC times the measure's reference (0: any; both measures are exactly 0 off ridges). The measure is the
 * saliency (reference salRef), or with CONNECT_SATO the line measure of Sato et al. 1998 with alpha = CONNECT_SATO (reference: its
 * median at the reference points of the trace, as salRef).</li>
 * <li>Nodes (the entry, the arms): the node's voxel, or if that is empty the most salient non-empty voxel next to it.</li>
 * <li>Components: of the non-empty voxels, 26-neighbourhood; two nodes are connected if they are in one component.</li>
 * <li>Path: the cheapest between two connected nodes (Dijkstra, 26-neighbourhood), cost of a step its length in SDs times
 * 1 - s / sMax + PATH_EPS (s the saliency of the voxel stepped onto, sMax the largest in the tube): saliency only, no line
 * directions.</li>
 * </ul> **/
class TubeConnectivity < T extends RealType< T > >
{
	final ResolverFields< T > img;
	final MovingBoxLineField< T > f;
	final double pathEps;
	final long [] vMin = new long[3], vMax = new long[3];
	final int nx, ny, nz;
	/** per voxel of the box: saliency, non-empty (inside the tube), component label (-1: none) **/
	final float [] sal;
	final boolean [] ok;
	final int [] lab;
	/** per node: its voxel (-1: none) and component (-1: none) **/
	final int [] node;
	final int [] comp;
	float sMax = 0;

	/** the Sato measure's alpha, NaN: the saliency **/
	final double satoAlpha;
	/** the measure's reference **/
	final double ref;
	private final double [] h = new double[6];

	/** f: the field over the junction; stretch: the tube's axis (physical); salRef: the saliency reference, refPts: the trace points
	 * it was taken from (physical), refPts2: other reference points whose median is combined with refPts' (FilamentResolver.combineRef;
	 * null: none); nodes {x, y, z, ...} (physical) **/
	TubeConnectivity(final FilamentResolver< T > r, final MovingBoxLineField< T > f_, final List<double[]> stretch, final double salRef,
			final List<double[]> refPts, final List<double[]> refPts2, final List<double[]> nodes)
	{
		img = r.fields;
		f = f_;
		pathEps = r.PATH_EPS;
		satoAlpha = r.CONNECT_SATO;
		if(Double.isNaN(satoAlpha))
			ref = salRef;
		else
			ref = refPts2 == null ? median(refPts) : r.combineRef(median(refPts), median(refPts2));
		final double [] lo = new double[3], hi = new double[3];
		img.bounds(stretch, r.R_TUBE + 1, lo, hi);
		img.voxelRange(f, lo, hi, vMin, vMax);
		nx = (int) (vMax[0] - vMin[0] + 1);
		ny = (int) (vMax[1] - vMin[1] + 1);
		nz = (int) (vMax[2] - vMin[2] + 1);
		final int nv = Math.max(0, nx * ny * nz);
		sal = new float[nv];
		ok = new boolean[nv];
		lab = new int[nv];
		Arrays.fill(lab, -1);
		final double thr = r.CONNECT_FRAC * ref, rMax = r.R_TUBE + r.TUBE_TOL;
		final long [] v = new long[3];
		for (int i = 0; i < nv; i++)
		{
			toVoxel(i, v);
			final double [] x = img.phys(f, v);
			boolean bIn = false;
			for (final double [] q : stretch)
				if(img.nd(x, q) <= rMax)
				{
					bIn = true;
					break;
				}
			if(!bIn)
				continue;
			final double s = measure(v);
			sal[i] = (float) s;
			ok[i] = s > thr;
			if(ok[i])
				sMax = Math.max(sMax, sal[i]);
		}
		node = new int[nodes.size()];
		comp = new int[nodes.size()];
		int nLab = 0;
		for (int k = 0; k < nodes.size(); k++)
		{
			node[k] = nodeVoxel(nodes.get(k));
			if(node[k] < 0)
			{
				comp[k] = -1;
				continue;
			}
			if(lab[node[k]] < 0)
				fill(node[k], nLab++);
			comp[k] = lab[node[k]];
		}
	}

	/** the median of the measure at the points P (physical) **/
	double median(final List<double[]> P)
	{
		final double [] m = new double[P.size()];
		for (int k = 0; k < m.length; k++)
			m[k] = measure(img.gridVoxel(P.get(k)));
		Arrays.sort(m);
		return m[m.length / 2];
	}

	/** the line measure at the voxel v **/
	double measure(final long [] v)
	{
		//the field's own measure if it is the one asked for (saliency, or tubeness with the same alpha): stored, not computed again
		if(Double.isNaN(satoAlpha) ? Double.isNaN(f.tubenessAlpha()) : satoAlpha == f.tubenessAlpha())
			return f.saliencyAtVoxel(v);
		if(!f.hessianAtVoxel(v, h))
			return 0.0;
		return SteerableLineFilter.sato(h, satoAlpha, 1, 1);
	}

	/** nodes a and b are in one component **/
	boolean connected(final int a, final int b)
	{
		return comp[a] >= 0 && comp[a] == comp[b];
	}

	void toVoxel(final int i, final long [] v)
	{
		v[0] = vMin[0] + i % nx;
		v[1] = vMin[1] + (i / nx) % ny;
		v[2] = vMin[2] + i / (nx * ny);
	}

	/** index of the voxel (x, y, z) in the box, -1 outside **/
	int index(final long x, final long y, final long z)
	{
		if(x < vMin[0] || x > vMax[0] || y < vMin[1] || y > vMax[1] || z < vMin[2] || z > vMax[2])
			return -1;
		return (int) ((z - vMin[2]) * nx * ny + (y - vMin[1]) * nx + (x - vMin[0]));
	}

	/** the node's voxel, or the most salient non-empty voxel next to it; -1 if none **/
	int nodeVoxel(final double [] x)
	{
		final long [] g = img.gridVoxel(x);
		final int i0 = index(g[0], g[1], g[2]);
		if(i0 >= 0 && ok[i0])
			return i0;
		int iBest = -1;
		for (int dz = -1; dz <= 1; dz++)
			for (int dy = -1; dy <= 1; dy++)
				for (int dx = -1; dx <= 1; dx++)
				{
					final int i = index(g[0] + dx, g[1] + dy, g[2] + dz);
					if(i >= 0 && ok[i] && (iBest < 0 || sal[i] > sal[iBest]))
						iBest = i;
				}
		return iBest;
	}

	/** labels the component of i0 with l (breadth first) **/
	void fill(final int i0, final int l)
	{
		final ArrayDeque<Integer> q = new ArrayDeque<>();
		lab[i0] = l;
		q.add(i0);
		final long [] v = new long[3];
		while (!q.isEmpty())
		{
			final int i = q.poll();
			toVoxel(i, v);
			for (int dz = -1; dz <= 1; dz++)
				for (int dy = -1; dy <= 1; dy++)
					for (int dx = -1; dx <= 1; dx++)
					{
						final int j = index(v[0] + dx, v[1] + dy, v[2] + dz);
						if(j >= 0 && ok[j] && lab[j] < 0)
						{
							lab[j] = l;
							q.add(j);
						}
					}
		}
	}

	/** the cheapest path from node a to node b through non-empty voxels (physical, a's voxel left out, b's last); null if there is none **/
	List<double[]> path(final int a, final int b)
	{
		if(node[a] < 0 || node[b] < 0 || comp[a] != comp[b])
			return null;
		final double [] dist = new double[ok.length];
		final int [] prev = new int[ok.length];
		Arrays.fill(dist, Double.POSITIVE_INFINITY);
		final PriorityQueue<double[]> pq = new PriorityQueue<>((u, w) -> Double.compare(u[0], w[0]));
		dist[node[a]] = 0;
		prev[node[a]] = -1;
		pq.add(new double [] {0, node[a]});
		final long [] v = new long[3], u = new long[3];
		while (!pq.isEmpty())
		{
			final double [] e = pq.poll();
			final int i = (int) e[1];
			if(e[0] > dist[i])
				continue;
			if(i == node[b])
				break;
			toVoxel(i, v);
			final double [] xi = img.phys(f, v);
			for (int dz = -1; dz <= 1; dz++)
				for (int dy = -1; dy <= 1; dy++)
					for (int dx = -1; dx <= 1; dx++)
					{
						final int j = index(v[0] + dx, v[1] + dy, v[2] + dz);
						if(j < 0 || j == i || !ok[j])
							continue;
						toVoxel(j, u);
						final double c = dist[i] + img.nd(xi, img.phys(f, u)) * (1 - sal[j] / sMax + pathEps);
						if(c < dist[j])
						{
							dist[j] = c;
							prev[j] = i;
							pq.add(new double [] {c, j});
						}
					}
		}
		if(Double.isInfinite(dist[node[b]]))
			return null;
		final ArrayList<double[]> out = new ArrayList<>();
		for (int i = node[b]; i != node[a]; i = prev[i])
		{
			toVoxel(i, v);
			out.add(img.phys(f, v));
		}
		Collections.reverse(out);
		return out;
	}
}
