package bigtrace.junctions;

import java.util.List;

/** Geometry helpers of the junction resolver (FilamentResolver): positions are physical {x, y, z}; arms and candidates
 * {x, y, z, dx, dy, dz, ...}. Angles in degrees. **/
final class JunctionGeometry
{
	private JunctionGeometry() {}

	/** squared physical distance **/
	static double d2(final double [] a, final double [] b)
	{
		return (a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]);
	}

	/** distance in units of s per axis (e.g. PSF SDs) **/
	static double nd(final double [] a, final double [] b, final double [] s)
	{
		double q = 0;
		for (int d = 0; d < 3; d++)
			q += (a[d] - b[d]) * (a[d] - b[d]) / (s[d] * s[d]);
		return Math.sqrt(q);
	}

	/** arc length of the polyline pts at each of its points (physical) **/
	static double [] arcs(final List<double[]> pts)
	{
		final double [] arc = new double[pts.size()];
		for (int i = 1; i < arc.length; i++)
			arc[i] = arc[i - 1] + Math.sqrt(d2(pts.get(i), pts.get(i - 1)));
		return arc;
	}

	/** heading at point i: the chord over the last len of trace (physical) **/
	static double [] heading(final List<double[]> pts, final double [] arc, final int i, final double len)
	{
		int j = i;
		while (j > 0 && arc[i] - arc[j] < len)
			j--;
		return unit(pts.get(j), pts.get(i));
	}

	/** unit vector from a to b (zero if they coincide) **/
	static double [] unit(final double [] a, final double [] b)
	{
		final double [] t = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		final double nn = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
		if(nn > 0)
			for (int d = 0; d < 3; d++)
				t[d] /= nn;
		return t;
	}

	/** the angle (deg) between a and b; 90 if either is zero **/
	static double ang(final double [] a, final double [] b)
	{
		final double na = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]), nb = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
		if(na == 0 || nb == 0)
			return 90;
		final double c = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (na * nb);
		return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, c))));
	}

	/** the mean of the bends of a (its direction reversed) and b onto the chord a -> b (deg); a, b {x, y, z, dx, dy, dz, ...} **/
	static double pairCost(final double [] a, final double [] b)
	{
		final double [] u = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		return 0.5 * (ang(new double [] {-a[3], -a[4], -a[5]}, u) + ang(new double [] {b[3], b[4], b[5]}, u));
	}
}
