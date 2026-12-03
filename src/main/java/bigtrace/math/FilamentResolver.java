package bigtrace.math;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.imglib2.type.numeric.RealType;

/** The multi-filament resolver of one-click tracing ("Findings: multi filament resolver", summary items 1-5), the decision at one
 * junction. OneClickCore finds the junction (the trigger, following the merged ridge to the separation point, the stepper's own way
 * out) and applies the decision; this class decides from the trace:
 * <ol>
 * <li>Arms: line points on a tube of R_TUBE PSF SDs around the trace from the entry to the separation point (distance within TUBE_TOL,
 * line direction within ARM_DEG of the outward normal, saliency at least SAL_FRAC of the trace's), more than BEFORE_SD from the trace
 * before the entry and from the filament traced BACK_LEN SDs backwards from the start; merged within MERGE_SD (most salient kept),
 * at most MAX_ARMS (most salient).</li>
 * <li>Joint assignment of the entry E (the entry point, direction back along the heading: the chord over the last 2 SDs) and the arms:
 * pair cost the mean of the two bends onto the chord between two arms, an arm left alone ALONE_DEG; among the pairings within TIE_DEG
 * of the cheapest, the one with E's cheapest pair.</li>
 * <li>Bridge when E is left alone: the straightest line point (pair cost from E) in a cone of CONE_DEG and CONE_LEN SDs ahead of the
 * separation point, line direction within CONE_BETA, saliency at least CONE_SAL; never on the line of an arm paired with another
 * (within PAIRED_SD and PAIRED_DEG of it).</li>
 * <li>Trust the stepper: if the margin (second cheapest against the cheapest pairing over E's partners) is below TRUST_DEG and the
 * stepper itself left by another arm, the stepper's arm; a stop is never overridden.</li>
 * </ol>
 * Distances in PSF SDs: the tracing sigma, physical, per axis (psf). Positions physical (input voxels times the voxel size).
 * The image is looked at in fields computed for the region needed (MovingBoxLineField.fixed), on the trace's grid. **/
public class FilamentResolver < T extends RealType< T > >
{
	public double R_TUBE = 5;
	public double TUBE_TOL = 0.5;
	public double ARM_DEG = 45;
	public double SAL_FRAC = 0.5;
	public double BEFORE_SD = 2;
	public double MERGE_SD = 1.5;
	public double BACK_LEN = 8;
	public int MAX_ARMS = 6;
	/** the median saliency of the trace over this many points before the entry (and the entry) is the reference **/
	public int SAL_REF_POINTS = 10;
	/** the stepper left by an arm if its trace beyond the separation point comes within this of it **/
	public double STEPPER_SD = 2;

	public double ALONE_DEG = 45;
	public double TIE_DEG = 10;
	public boolean bTrust = true;
	public double TRUST_DEG = 10;

	public boolean bBridge = true;
	public double CONE_DEG = 45;
	public double CONE_LEN = 25;
	public double CONE_MIN = 1;
	public double CONE_BETA = 30;
	public double CONE_SAL = 0.5;
	/** cone candidates are merged after a looser selection (as in the bench, JunctionBench.cone), then selected by CONE_BETA, CONE_SAL **/
	public double CONE_BETA_PRE = 60;
	public double CONE_SAL_PRE = 0.3;
	public double PAIRED_SD = 1.5;
	public double PAIRED_DEG = 30;

	/** the decision at one junction **/
	public static class Decision
	{
		public enum Kind { KEEP, ARM, BRIDGE, STOP }
		public Kind kind;
		/** trigger point, entry, separation point (indices into the trace of the direction); the trigger's signals ("stall" for a stall) **/
		public int iTrig, iT, iS;
		public String why;
		/** arc length of the trace at the trigger point, and from the entry to the separation point (physical) **/
		public double arcTrig, arcFollow;
		/** points of the trace when deciding (the stepper's points beyond the separation point included) **/
		public int nPts;
		/** entry point and heading (physical, unit); separation point (physical) **/
		public double [] p0, t0, pS;
		/** the median saliency of the trace before the entry **/
		public double salRef;
		/** the stretch of the trace from the entry to the separation point (physical), the axis of the tube the arms are found on **/
		public final List<double[]> stretch = new ArrayList<>();
		/** arms {x, y, z, dx, dy, dz (outward), distance (SDs), saliency}, most salient first **/
		public final List<double[]> arms = new ArrayList<>();
		/** the arm the stepper left by, -1: none **/
		public int stepperArm = -1;
		/** the joint assignment: E's partner (arm index), -1: E alone **/
		public int choice = -1;
		/** best total against the second best over E's partners (deg), infinite if there is one option **/
		public double margin = Double.POSITIVE_INFINITY;
		/** the bridge chosen (cone candidate {x, y, z, dx, dy, dz (along the heading), distance, saliency, alpha, beta}), or null **/
		public double [] bridge;
		/** the stepper's arm was taken because of a near-tie **/
		public boolean trusted;
		/** the arm taken (KEEP, ARM), -1 otherwise **/
		public int arm = -1;
		/** where the trace continues (BRIDGE, ARM): position and direction, physical **/
		public double [] target, targetDir;
		/** the margin is below TIE_DEG **/
		public boolean ambiguous;
		/** run time, ms **/
		public double ms;
		/** diagnostics of a join (ARM, BRIDGE; OneClickCore.bJoinDiag, observe-only): its length (SDs), the longest stretch along it
		 * with saliency below SAL_FRAC salRef and the share of its length below that, its lowest saliency (relative to salRef); the
		 * stepper run on until it is 3 SDs farther from the entry than the target, or stalls: its closest approach to the target
		 * (SDs, from the separation point on), the arc it ran beyond the separation point (SDs), and whether it stalled first **/
		public double joinLenSD = Double.NaN, joinDarkSD = Double.NaN, joinDarkFrac = Double.NaN, joinMinSal = Double.NaN;
		public double stepReachSD = Double.NaN, stepArcSD = Double.NaN;
		public boolean stepStalled;
		/** where the stepper run on ended (physical) **/
		public double [] stepEnd;
		/** the joining curve's points (physical) and their saliency relative to salRef (bJoinDiag) **/
		public final List<double[]> joinPts = new ArrayList<>();
		public double [] joinSal;
	}

	final OneClickCore< T > core;
	/** steps on the resolver's fields (the backward trace from the start); made when first needed **/
	OneClickCore< T > walker = null;
	/** the filament behind the start of the current direction (physical), traced at its first junction **/
	List<double[]> behind = null;

	final double [] psf = new double[3];

	public FilamentResolver(final OneClickCore< T > core_)
	{
		core = core_;
	}

	/** a new trace direction **/
	public void newDirection()
	{
		behind = null;
		units();
	}

	/** the PSF SDs (physical) from the core's settings **/
	void units()
	{
		for (int d = 0; d < 3; d++)
			psf[d] = core.sigma[d] * core.voxelSize[d];
	}

	/** decides at a junction. pts: the trace of the current direction (physical) up to its last point, including the stepper's points
	 * beyond the separation point; iTrig, iT, iS: trigger point, entry, separation point **/
	public Decision resolve(final List<double[]> pts, final int iTrig, final int iT, final int iS, final String why)
	{
		final long tS = System.nanoTime();
		units();
		final double SD = psf[0];
		final Decision dc = new Decision();
		dc.iTrig = iTrig;
		dc.iT = iT;
		dc.iS = iS;
		dc.why = why;
		final int n = pts.size();
		final double [] arc = arcs(pts);
		dc.nPts = n;
		dc.arcTrig = arc[iTrig];
		dc.arcFollow = arc[iS] - arc[iT];
		dc.p0 = pts.get(iT).clone();
		dc.pS = pts.get(iS).clone();
		dc.t0 = heading(pts, arc, iT, 2 * SD);

		//the filament behind the start
		if(behind == null)
		{
			int j = 0;
			while (j < n - 1 && arc[j] < 2 * SD)
				j++;
			final double [] t1 = unit(pts.get(j), pts.get(0));
			final MovingBoxLineField< T > fb = region(pts.get(0), pts.get(0), BACK_LEN + 2);
			behind = new ArrayList<>();
			if(fb != null)
			{
				final List<double[]> bt = outward(fb, pts.get(0), t1, BACK_LEN);
				behind.addAll(bt.subList(1, bt.size()));
			}
		}

		//the junction region: the tube around the stretch and the points of the saliency reference
		final List<double[]> stretch = pts.subList(iT, iS + 1);
		for (final double [] q : stretch)
			dc.stretch.add(q.clone());
		final double [] lo = new double[3], hi = new double[3];
		Arrays.fill(lo, Double.POSITIVE_INFINITY);
		Arrays.fill(hi, Double.NEGATIVE_INFINITY);
		for (final double [] s : stretch)
			for (int d = 0; d < 3; d++)
			{
				lo[d] = Math.min(lo[d], s[d] - (R_TUBE + 1) * psf[d]);
				hi[d] = Math.max(hi[d], s[d] + (R_TUBE + 1) * psf[d]);
			}
		for (int i = Math.max(0, iT - SAL_REF_POINTS); i <= iT; i++)
			for (int d = 0; d < 3; d++)
			{
				lo[d] = Math.min(lo[d], pts.get(i)[d] - core.voxelSize[d]);
				hi[d] = Math.max(hi[d], pts.get(i)[d] + core.voxelSize[d]);
			}
		final MovingBoxLineField< T > fj = region(lo, hi, 0);
		if(fj == null)
		{
			dc.kind = Decision.Kind.STOP;
			return dc;
		}
		//the saliency reference
		final double [] sl = new double[iT - Math.max(0, iT - SAL_REF_POINTS) + 1];
		for (int i = Math.max(0, iT - SAL_REF_POINTS), k = 0; i <= iT; i++, k++)
			sl[k] = fj.saliencyAtVoxel(gridVoxel(pts.get(i)));
		Arrays.sort(sl);
		dc.salRef = sl[sl.length / 2];

		//the arms
		final List<double[]> before = new ArrayList<>(pts.subList(0, iT));
		before.addAll(behind);
		final List<double[]> all = tube(fj, stretch, before, dc.salRef);
		for (int k = 0; k < all.size() && k < MAX_ARMS; k++)
			dc.arms.add(all.get(k));
		//the stepper's own way out
		for (int k = 0; k < dc.arms.size() && dc.stepperArm < 0; k++)
			for (int i = iS; i < n; i++)
				if(nd(pts.get(i), dc.arms.get(k)) <= STEPPER_SD)
				{
					dc.stepperArm = k;
					break;
				}

		//joint assignment
		final List<double[]> L = new ArrayList<>();
		L.add(new double [] {dc.p0[0], dc.p0[1], dc.p0[2], -dc.t0[0], -dc.t0[1], -dc.t0[2]});
		L.addAll(dc.arms);
		final Matching m = new Matching(L);
		final List<int[]> paired = new ArrayList<>();
		if(!dc.arms.isEmpty())
		{
			m.run();
			dc.choice = m.decide(TIE_DEG);
			dc.margin = m.margin();
			for (final int [] pr : m.bestPairs)
				if(pr[0] != 0 && pr[1] >= 0 && pr[1] != 0)
					paired.add(pr);
		}
		dc.ambiguous = dc.margin < TIE_DEG;

		//bridge
		if(dc.choice < 0 && bBridge)
		{
			final List<double[]> path = pts.subList(0, iS + 1);
			final double [] x0 = pts.get(iS);
			final double [] clo = new double[3], chi = new double[3];
			for (int d = 0; d < 3; d++)
			{
				final double a = x0[d], b = x0[d] + CONE_LEN * psf[d] * dc.t0[d];
				clo[d] = Math.min(a, b) - CONE_LEN * psf[d] * 0.75;
				chi[d] = Math.max(a, b) + CONE_LEN * psf[d] * 0.75;
			}
			final MovingBoxLineField< T > fc = region(clo, chi, 0);
			if(fc != null)
			{
				double best = Double.POSITIVE_INFINITY;
				for (final double [] q : cone(fc, x0, dc.t0, path, dc.salRef))
				{
					if(q[9] > CONE_BETA || q[7] < CONE_SAL * dc.salRef)
						continue;
					boolean bOnPaired = false;
					for (final int [] pr : paired)
						for (final int a : pr)
							if(onLine(q, L.get(a)))
								bOnPaired = true;
					if(bOnPaired)
						continue;
					final double c = pairCost(L.get(0), q);
					if(c < best)
					{
						best = c;
						dc.bridge = q;
					}
				}
			}
		}

		//the decision
		if(dc.choice >= 0)
		{
			dc.kind = Decision.Kind.ARM;
			dc.arm = dc.choice;
		}
		else
			dc.kind = dc.bridge != null ? Decision.Kind.BRIDGE : Decision.Kind.STOP;
		if(bTrust && dc.kind != Decision.Kind.STOP && dc.margin < TRUST_DEG && dc.stepperArm >= 0 && dc.arm != dc.stepperArm)
		{
			dc.kind = Decision.Kind.ARM;
			dc.arm = dc.stepperArm;
			dc.trusted = true;
		}
		if(dc.kind == Decision.Kind.ARM && dc.arm == dc.stepperArm)
			dc.kind = Decision.Kind.KEEP;
		if(dc.kind == Decision.Kind.ARM)
		{
			final double [] a = dc.arms.get(dc.arm);
			dc.target = new double [] {a[0], a[1], a[2]};
			dc.targetDir = new double [] {a[3], a[4], a[5]};
		}
		else if(dc.kind == Decision.Kind.BRIDGE)
		{
			dc.target = new double [] {dc.bridge[0], dc.bridge[1], dc.bridge[2]};
			dc.targetDir = new double [] {dc.bridge[3], dc.bridge[4], dc.bridge[5]};
		}
		dc.ms = (System.nanoTime() - tS) / 1e6;
		return dc;
	}

	//------------------ the image

	/** a field over the box from lo to hi (physical) widened by margin SDs, on the trace's grid; null if it is outside of the image **/
	MovingBoxLineField< T > region(final double [] lo, final double [] hi, final double margin)
	{
		final double [] a = new double[3], b = new double[3];
		for (int d = 0; d < 3; d++)
		{
			a[d] = (lo[d] - margin * psf[d]) / core.voxelSize[d];
			b[d] = (hi[d] + margin * psf[d]) / core.voxelSize[d];
		}
		final double [] ga = core.field.toGrid(a), gb = core.field.toGrid(b);
		final long [] gMin = new long[3], gMax = new long[3];
		for (int d = 0; d < 3; d++)
		{
			gMin[d] = (long) Math.floor(ga[d]);
			gMax[d] = (long) Math.ceil(gb[d]);
		}
		final MovingBoxLineField< T > f = MovingBoxLineField.fixed(core.sigma, core.bDownsample, core.dDownsampleSigma, core.oob, core.nThreads,
				core.input, gMin, gMax, core.field.background());
		if(f != null)
		{
			if(walker == null)
				walker = new OneClickCore<>();
			for (int d = 0; d < 3; d++)
			{
				walker.sigma[d] = core.sigma[d];
				walker.voxelSize[d] = core.voxelSize[d];
			}
			walker.dDirectionality = core.dDirectionality;
			walker.attach(f, core.input);
		}
		return f;
	}

	/** physical position of the grid position g **/
	double [] phys(final LineField f, final double [] g)
	{
		final double [] x = f.toInput(g);
		for (int d = 0; d < 3; d++)
			x[d] *= core.voxelSize[d];
		return x;
	}

	/** the grid voxel of the physical position x **/
	long [] gridVoxel(final double [] x)
	{
		final double [] in = new double[3];
		for (int d = 0; d < 3; d++)
			in[d] = Math.round(x[d] / core.voxelSize[d]);
		final double [] g = core.field.toGrid(in);
		return new long [] {Math.round(g[0]), Math.round(g[1]), Math.round(g[2])};
	}

	/** voxel range (grid) of the physical box lo-hi, within the field's box **/
	static void voxelRange(final MovingBoxLineField< ? > f, final double [] lo, final double [] hi, final double [] vs, final long [] vMin, final long [] vMax)
	{
		final double [] a = new double[3], b = new double[3];
		for (int d = 0; d < 3; d++)
		{
			a[d] = lo[d] / vs[d];
			b[d] = hi[d] / vs[d];
		}
		final double [] ga = f.toGrid(a), gb = f.toGrid(b);
		for (int d = 0; d < 3; d++)
		{
			vMin[d] = Math.max(f.box.boxMin[d], (long) Math.floor(ga[d]));
			vMax[d] = Math.min(f.box.boxMin[d] + f.box.dims[d] - 1, (long) Math.ceil(gb[d]));
		}
	}

	/** arms: line points on the surface of the tube of radius R_TUBE around the stretch, direction within ARM_DEG of the outward normal,
	 * more than BEFORE_SD from the trace before the stretch; merged within MERGE_SD (most salient kept). Each:
	 * {x, y, z, dx, dy, dz (outward), distance, saliency} **/
	List<double[]> tube(final MovingBoxLineField< T > f, final List<double[]> stretch, final List<double[]> before, final double salRef)
	{
		final double [] lo = new double[3], hi = new double[3];
		Arrays.fill(lo, Double.POSITIVE_INFINITY);
		Arrays.fill(hi, Double.NEGATIVE_INFINITY);
		for (final double [] s : stretch)
			for (int d = 0; d < 3; d++)
			{
				lo[d] = Math.min(lo[d], s[d] - (R_TUBE + 1) * psf[d]);
				hi[d] = Math.max(hi[d], s[d] + (R_TUBE + 1) * psf[d]);
			}
		final long [] vMin = new long[3], vMax = new long[3];
		voxelRange(f, lo, hi, core.voxelSize, vMin, vMax);
		final double cosArm = Math.cos(Math.toRadians(ARM_DEG));
		final ArrayList<double[]> all = new ArrayList<>();
		final long [] v = new long[3];
		final double [] vd = new double[3];
		final OneClickCore.LinePoint lp = new OneClickCore.LinePoint();
		for (v[2] = vMin[2]; v[2] <= vMax[2]; v[2]++)
			for (v[1] = vMin[1]; v[1] <= vMax[1]; v[1]++)
				for (v[0] = vMin[0]; v[0] <= vMax[0]; v[0]++)
				{
					for (int d = 0; d < 3; d++)
						vd[d] = v[d];
					final double [] x = phys(f, vd);
					double dn = Double.POSITIVE_INFINITY;
					double [] nearest = null;
					for (final double [] s : stretch)
					{
						final double dd = nd(x, s);
						if(dd < dn)
						{
							dn = dd;
							nearest = s;
						}
					}
					if(Math.abs(dn - R_TUBE) > TUBE_TOL)
						continue;
					final double s0 = f.saliencyAtVoxel(v);
					if(!(s0 >= SAL_FRAC * salRef))
						continue;
					if(!walker.linePoint(v, lp))
						continue;
					final double [] rr = {x[0] - nearest[0], x[1] - nearest[1], x[2] - nearest[2]};
					final double rn = Math.sqrt(rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]);
					final double cs = (lp.t[0] * rr[0] + lp.t[1] * rr[1] + lp.t[2] * rr[2]) / rn;
					if(Math.abs(cs) < cosArm)
						continue;
					final double [] xl = phys(f, lp.x);
					boolean near = false;
					for (final double [] q : before)
						if(nd(q, xl) <= BEFORE_SD)
						{
							near = true;
							break;
						}
					if(near)
						continue;
					final double sg = cs < 0 ? -1 : 1;
					all.add(new double [] {xl[0], xl[1], xl[2], sg * lp.t[0], sg * lp.t[1], sg * lp.t[2], dn, s0});
				}
		return merge(all, 7);
	}

	/** bridge candidates: line points within CONE_MIN..CONE_LEN SDs of x0, within CONE_DEG of t (position), line direction within
	 * CONE_BETA_PRE of t, saliency at least CONE_SAL_PRE salRef, more than BEFORE_SD from the path; merged within MERGE_SD.
	 * Each: {x, y, z, dx, dy, dz (along t), distance (SDs), saliency, alpha, beta} **/
	List<double[]> cone(final MovingBoxLineField< T > f, final double [] x0, final double [] t, final List<double[]> path, final double salRef)
	{
		final double [] lo = new double[3], hi = new double[3];
		for (int d = 0; d < 3; d++)
		{
			final double a = x0[d], b = x0[d] + CONE_LEN * psf[d] * t[d];
			lo[d] = Math.min(a, b) - CONE_LEN * psf[d] * 0.75;
			hi[d] = Math.max(a, b) + CONE_LEN * psf[d] * 0.75;
		}
		final long [] vMin = new long[3], vMax = new long[3];
		voxelRange(f, lo, hi, core.voxelSize, vMin, vMax);
		final double cA = Math.cos(Math.toRadians(CONE_DEG)), cB = Math.cos(Math.toRadians(CONE_BETA_PRE));
		final ArrayList<double[]> all = new ArrayList<>();
		final long [] v = new long[3];
		final double [] vd = new double[3];
		final OneClickCore.LinePoint lp = new OneClickCore.LinePoint();
		for (v[2] = vMin[2]; v[2] <= vMax[2]; v[2]++)
			for (v[1] = vMin[1]; v[1] <= vMax[1]; v[1]++)
				for (v[0] = vMin[0]; v[0] <= vMax[0]; v[0]++)
				{
					for (int d = 0; d < 3; d++)
						vd[d] = v[d];
					final double [] x = phys(f, vd);
					final double dn = nd(x, x0);
					if(dn > CONE_LEN || dn < CONE_MIN)
						continue;
					final double [] rr = {x[0] - x0[0], x[1] - x0[1], x[2] - x0[2]};
					final double rn = Math.sqrt(rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]);
					final double ca = (rr[0] * t[0] + rr[1] * t[1] + rr[2] * t[2]) / rn;
					if(ca < cA)
						continue;
					final double s0 = f.saliencyAtVoxel(v);
					if(!(s0 >= CONE_SAL_PRE * salRef))
						continue;
					if(!walker.linePoint(v, lp))
						continue;
					final double cb = lp.t[0] * t[0] + lp.t[1] * t[1] + lp.t[2] * t[2];
					if(Math.abs(cb) < cB)
						continue;
					final double [] xl = phys(f, lp.x);
					boolean near = false;
					for (final double [] q : path)
						if(nd(q, xl) <= BEFORE_SD)
						{
							near = true;
							break;
						}
					if(near)
						continue;
					final double sg = cb < 0 ? -1 : 1;
					all.add(new double [] {xl[0], xl[1], xl[2], sg * lp.t[0], sg * lp.t[1], sg * lp.t[2], dn, s0, Math.toDegrees(Math.acos(Math.min(1, ca))),
							Math.toDegrees(Math.acos(Math.min(1, Math.abs(cb))))});
				}
		return merge(all, 7);
	}

	/** sorted by the saliency (index iSal), most salient first; a point within MERGE_SD of one kept is left out **/
	List<double[]> merge(final ArrayList<double[]> all, final int iSal)
	{
		all.sort((a, b) -> Double.compare(b[iSal], a[iSal]));
		final ArrayList<double[]> out = new ArrayList<>();
		for (final double [] q : all)
		{
			boolean close = false;
			for (final double [] o : out)
				if(nd(q, o) <= MERGE_SD)
				{
					close = true;
					break;
				}
			if(!close)
				out.add(q);
		}
		return out;
	}

	/** one-click stepping on the field f from q (physical) along d for up to len SDs (physical points, q first) **/
	List<double[]> outward(final MovingBoxLineField< T > f, final double [] q, final double [] d, final double len)
	{
		final double SD = psf[0];
		final List<double[]> out = new ArrayList<>();
		out.add(new double [] {q[0], q[1], q[2]});
		walker.clearTrace();
		walker.begin(new double [] {q[0] / core.voxelSize[0], q[1] / core.voxelSize[1], q[2] / core.voxelSize[2]}, d.clone());
		double a = 0;
		double [] s;
		int steps = 0;
		while ((s = walker.step()) != null && steps++ < 200)
		{
			final double [] x = {s[0] * core.voxelSize[0], s[1] * core.voxelSize[1], s[2] * core.voxelSize[2]};
			a += Math.sqrt(d2(x, out.get(out.size() - 1)));
			out.add(x);
			if(a >= len * SD)
				break;
		}
		return out;
	}

	//------------------ the joint assignment

	/** all pairings of the arms (E first), each arm paired once or left alone (ALONE_DEG), enumerated depth first: the first arm
	 * alone, then with each later arm in turn **/
	class Matching
	{
		final List<double[]> L;
		final int n;
		final double [][] cost;
		/** per partner of E (index + 1; 0: E alone): the best total, and the order in which the partners were first met **/
		final double [] best;
		final List<Integer> order = new ArrayList<>();
		/** the cheapest pairing overall (the first met) **/
		double bestTotal = Double.POSITIVE_INFINITY;
		List<int[]> bestPairs = new ArrayList<>();
		final ArrayList<int[]> stack = new ArrayList<>();

		Matching(final List<double[]> L_)
		{
			L = L_;
			n = L.size();
			cost = new double[n][n];
			for (int i = 0; i < n; i++)
				for (int j = i + 1; j < n; j++)
					cost[i][j] = pairCost(L.get(i), L.get(j));
			best = new double[n + 1];
			Arrays.fill(best, Double.NaN);
		}

		void run()
		{
			final List<Integer> free = new ArrayList<>();
			for (int i = 0; i < n; i++)
				free.add(i);
			rec(free, 0.0, -1);
		}

		void rec(final List<Integer> free, final double t, final int pe)
		{
			if(free.isEmpty())
			{
				final int key = pe + 1;
				if(Double.isNaN(best[key]))
					order.add(key);
				if(Double.isNaN(best[key]) || t < best[key])
					best[key] = t;
				if(t < bestTotal)
				{
					bestTotal = t;
					bestPairs = new ArrayList<>(stack);
				}
				return;
			}
			final int i = free.get(0);
			final List<Integer> rest = free.subList(1, free.size());
			stack.add(new int [] {i, -1});
			rec(new ArrayList<>(rest), t + ALONE_DEG, pe);
			stack.remove(stack.size() - 1);
			for (final int j : rest)
			{
				final List<Integer> r2 = new ArrayList<>(rest);
				r2.remove(Integer.valueOf(j));
				stack.add(new int [] {i, j});
				rec(r2, t + cost[i][j], i == 0 ? j : pe);
				stack.remove(stack.size() - 1);
			}
		}

		/** E's partner (arm index, -1: alone): among the partners whose best total is within tie of the cheapest, the one with E's
		 * cheapest pair, then the cheapest total **/
		int decide(final double tie)
		{
			double b = Double.POSITIVE_INFINITY;
			for (final int k : order)
				b = Math.min(b, best[k]);
			int kBest = -1;
			double c1 = Double.POSITIVE_INFINITY, c2 = Double.POSITIVE_INFINITY;
			for (final int k : order)
			{
				if(!(best[k] <= b + tie))
					continue;
				final double ce = k == 0 ? ALONE_DEG : cost[0][k - 1];
				if(ce < c1 || (ce == c1 && best[k] < c2))
				{
					c1 = ce;
					c2 = best[k];
					kBest = k;
				}
			}
			//key 0: E alone; key k > 0: L index k - 1, arm index k - 2
			return kBest <= 0 ? -1 : kBest - 2;
		}

		double margin()
		{
			final double [] ts = new double[order.size()];
			for (int k = 0; k < ts.length; k++)
				ts[k] = best[order.get(k)];
			Arrays.sort(ts);
			return ts.length > 1 ? ts[1] - ts[0] : Double.POSITIVE_INFINITY;
		}
	}

	/** the mean of the bends of a (its direction reversed) and b onto the chord a -> b (deg); a, b {x, y, z, dx, dy, dz, ...} **/
	static double pairCost(final double [] a, final double [] b)
	{
		final double [] u = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		return 0.5 * (ang(new double [] {-a[3], -a[4], -a[5]}, u) + ang(new double [] {b[3], b[4], b[5]}, u));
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
		final double an = ang(new double [] {q[3], q[4], q[5]}, dl);
		return nd(q, foot) <= PAIRED_SD && Math.min(an, 180 - an) <= PAIRED_DEG;
	}

	//------------------ geometry

	/** distance in PSF SDs **/
	double nd(final double [] a, final double [] b)
	{
		double s = 0;
		for (int d = 0; d < 3; d++)
			s += (a[d] - b[d]) * (a[d] - b[d]) / (psf[d] * psf[d]);
		return Math.sqrt(s);
	}

	static double d2(final double [] a, final double [] b)
	{
		return (a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]);
	}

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
}
