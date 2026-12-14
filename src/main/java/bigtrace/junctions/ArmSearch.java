package bigtrace.junctions;

import java.util.ArrayList;
import java.util.List;

import net.imglib2.type.numeric.RealType;
import bigtrace.linefield.MovingBoxLineField;
import bigtrace.oneclick.OneClickCore;

/** Where filaments leave a junction (FilamentResolver, parameters there): the arms, line points on the surface of a tube around the
 * stretch of the trace through the junction, and the bridge candidates, line points in a cone ahead of the separation point. Each
 * found point is {x, y, z, dx, dy, dz, distance (SDs), saliency, ...}, physical, merged within MERGE_SD (the most salient kept). **/
class ArmSearch < T extends RealType< T > >
{
	final FilamentResolver< T > r;
	final ResolverFields< T > img;

	ArmSearch(final FilamentResolver< T > r_)
	{
		r = r_;
		img = r.fields;
	}

	/** arms: line points on the surface of the tube of radius R_TUBE around the stretch, direction within ARM_DEG of the outward normal,
	 * saliency at least SAL_FRAC salRef, more than BEFORE_SD from the points of before. Each: {x, y, z, dx, dy, dz (outward), distance,
	 * saliency}, most salient first **/
	List<double[]> tube(final MovingBoxLineField< T > f, final List<double[]> stretch, final List<double[]> before, final double salRef)
	{
		return tube(f, stretch, before, salRef, null);
	}

	/** tube; with diag not null, every shell voxel and the result of each test to diag (JunctionDecision.shellDiag), observe-only **/
	List<double[]> tube(final MovingBoxLineField< T > f, final List<double[]> stretch, final List<double[]> before, final double salRef,
			final List<double[]> diag)
	{
		final double [] lo = new double[3], hi = new double[3];
		img.bounds(stretch, r.R_TUBE + 1, lo, hi);
		final long [] vMin = new long[3], vMax = new long[3];
		img.voxelRange(f, lo, hi, vMin, vMax);
		final double cosArm = Math.cos(Math.toRadians(r.ARM_DEG));
		final ArrayList<double[]> all = new ArrayList<>();
		final long [] v = new long[3];
		final OneClickCore.LinePoint lp = new OneClickCore.LinePoint();
		for (v[2] = vMin[2]; v[2] <= vMax[2]; v[2]++)
			for (v[1] = vMin[1]; v[1] <= vMax[1]; v[1]++)
				for (v[0] = vMin[0]; v[0] <= vMax[0]; v[0]++)
				{
					final double [] x = img.phys(f, v);
					double dn = Double.POSITIVE_INFINITY;
					double [] nearest = null;
					for (final double [] s : stretch)
					{
						final double dd = img.nd(x, s);
						if(dd < dn)
						{
							dn = dd;
							nearest = s;
						}
					}
					if(Math.abs(dn - r.R_TUBE) > r.TUBE_TOL)
						continue;
					final double s0 = f.saliencyAtVoxel(v);
					if(diag != null)
					{
						//all tests, whatever fails first
						final boolean bLine = img.walker.linePoint(v, lp);
						double csD = Double.NaN, nearD = Double.NaN;
						if(bLine)
						{
							final double [] rr = {x[0] - nearest[0], x[1] - nearest[1], x[2] - nearest[2]};
							final double rn = Math.sqrt(rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]);
							csD = Math.abs((lp.t[0] * rr[0] + lp.t[1] * rr[1] + lp.t[2] * rr[2]) / rn);
							nearD = near(before, img.phys(f, lp.x), r.BEFORE_SD) ? 1 : 0;
						}
						diag.add(new double [] {x[0], x[1], x[2], dn, s0 / salRef, bLine ? 1 : 0, csD, nearD});
					}
					if(!(s0 >= r.SAL_FRAC * salRef))
						continue;
					if(!img.walker.linePoint(v, lp))
						continue;
					final double [] rr = {x[0] - nearest[0], x[1] - nearest[1], x[2] - nearest[2]};
					final double rn = Math.sqrt(rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]);
					final double cs = (lp.t[0] * rr[0] + lp.t[1] * rr[1] + lp.t[2] * rr[2]) / rn;
					if(Math.abs(cs) < cosArm)
						continue;
					final double [] xl = img.phys(f, lp.x);
					if(near(before, xl, r.BEFORE_SD))
						continue;
					final double sg = cs < 0 ? -1 : 1;
					all.add(new double [] {xl[0], xl[1], xl[2], sg * lp.t[0], sg * lp.t[1], sg * lp.t[2], dn, s0});
				}
		return merge(all, 7);
	}

	/** the box (physical) of the cone of length CONE_LEN SDs from x0 along t, to lo, hi **/
	void coneBounds(final double [] x0, final double [] t, final double [] lo, final double [] hi)
	{
		for (int d = 0; d < 3; d++)
		{
			final double a = x0[d], b = x0[d] + r.CONE_LEN * img.psf[d] * t[d];
			lo[d] = Math.min(a, b) - r.CONE_LEN * img.psf[d] * 0.75;
			hi[d] = Math.max(a, b) + r.CONE_LEN * img.psf[d] * 0.75;
		}
	}

	/** bridge candidates: line points within CONE_MIN..CONE_LEN SDs of x0, within CONE_DEG of t (position), line direction within
	 * CONE_BETA_PRE of t, saliency at least CONE_SAL_PRE salRef, more than BEFORE_SD from the path; merged within MERGE_SD.
	 * Each: {x, y, z, dx, dy, dz (along t), distance (SDs), saliency, alpha, beta} **/
	List<double[]> cone(final MovingBoxLineField< T > f, final double [] x0, final double [] t, final List<double[]> path, final double salRef)
	{
		final double [] lo = new double[3], hi = new double[3];
		coneBounds(x0, t, lo, hi);
		final long [] vMin = new long[3], vMax = new long[3];
		img.voxelRange(f, lo, hi, vMin, vMax);
		final double cA = Math.cos(Math.toRadians(r.CONE_DEG)), cB = Math.cos(Math.toRadians(r.CONE_BETA_PRE));
		final ArrayList<double[]> all = new ArrayList<>();
		final long [] v = new long[3];
		final OneClickCore.LinePoint lp = new OneClickCore.LinePoint();
		for (v[2] = vMin[2]; v[2] <= vMax[2]; v[2]++)
			for (v[1] = vMin[1]; v[1] <= vMax[1]; v[1]++)
				for (v[0] = vMin[0]; v[0] <= vMax[0]; v[0]++)
				{
					final double [] x = img.phys(f, v);
					final double dn = img.nd(x, x0);
					if(dn > r.CONE_LEN || dn < r.CONE_MIN)
						continue;
					final double [] rr = {x[0] - x0[0], x[1] - x0[1], x[2] - x0[2]};
					final double rn = Math.sqrt(rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]);
					final double ca = (rr[0] * t[0] + rr[1] * t[1] + rr[2] * t[2]) / rn;
					if(ca < cA)
						continue;
					final double s0 = f.saliencyAtVoxel(v);
					if(!(s0 >= r.CONE_SAL_PRE * salRef))
						continue;
					if(!img.walker.linePoint(v, lp))
						continue;
					final double cb = lp.t[0] * t[0] + lp.t[1] * t[1] + lp.t[2] * t[2];
					if(Math.abs(cb) < cB)
						continue;
					final double [] xl = img.phys(f, lp.x);
					if(near(path, xl, r.BEFORE_SD))
						continue;
					final double sg = cb < 0 ? -1 : 1;
					all.add(new double [] {xl[0], xl[1], xl[2], sg * lp.t[0], sg * lp.t[1], sg * lp.t[2], dn, s0, Math.toDegrees(Math.acos(Math.min(1, ca))),
							Math.toDegrees(Math.acos(Math.min(1, Math.abs(cb))))});
				}
		return merge(all, 7);
	}

	/** q lies on the line of the arm a: within PAIRED_SD of it, line directions within PAIRED_DEG **/
	boolean onLine(final double [] q, final double [] a)
	{
		final double [] dl = {a[3], a[4], a[5]};
		final double nl = Math.sqrt(dl[0] * dl[0] + dl[1] * dl[1] + dl[2] * dl[2]);
		for (int d = 0; d < 3; d++)
			dl[d] /= nl;
		final double [] v = {q[0] - a[0], q[1] - a[1], q[2] - a[2]};
		final double s = v[0] * dl[0] + v[1] * dl[1] + v[2] * dl[2];
		final double [] foot = {a[0] + s * dl[0], a[1] + s * dl[1], a[2] + s * dl[2]};
		final double an = JunctionGeometry.ang(new double [] {q[3], q[4], q[5]}, dl);
		return img.nd(q, foot) <= r.PAIRED_SD && Math.min(an, 180 - an) <= r.PAIRED_DEG;
	}

	/** x is within dist SDs of one of pts **/
	boolean near(final List<double[]> pts, final double [] x, final double dist)
	{
		for (final double [] q : pts)
			if(img.nd(q, x) <= dist)
				return true;
		return false;
	}

	/** sorted by the saliency (index iSal), most salient first; a point within MERGE_SD of one kept is left out **/
	List<double[]> merge(final ArrayList<double[]> all, final int iSal)
	{
		all.sort((a, b) -> Double.compare(b[iSal], a[iSal]));
		final ArrayList<double[]> out = new ArrayList<>();
		for (final double [] q : all)
			if(!near(out, q, r.MERGE_SD))
				out.add(q);
		return out;
	}
}
