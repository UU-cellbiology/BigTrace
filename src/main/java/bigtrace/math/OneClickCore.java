package bigtrace.math;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;

import net.imglib2.FinalInterval;
import net.imglib2.Interval;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.numeric.RealType;
import net.imglib2.util.LinAlgHelpers;

/** One-click tracing algorithm, without any UI (OneClickTrace builds the ROI from it).
 * <p>
 * Plain stepping by Steger's line points and linking (C. Steger, An unbiased detector of curvilinear structures, 1998;
 * dissertation 1998, 3.1.x and 4.3.2-4.3.3 for 3D):
 * <ul>
 * <li>A voxel gives a line point if the maximum of the second order Taylor polynomial of the smoothed intensity
 * in the plane across the line lies close to it (linePoint). Its line direction is the eigenvector
 * of the smallest absolute eigenvalue of the scale-normalised hessian (MathBox), so that the elongation
 * of the PSF does not tilt it.</li>
 * <li>From the current line point, the neighbours of its voxel around the line direction
 * (NeighborsHashMap, Steger's restricted set) are tested; of the line points ahead the one with the smallest
 * d + beta (distance in the smallest voxel size, angle between the line directions in radians) is the next point.</li>
 * <li>Tracing stops when there is none (stopReason tells which test removed the last candidates).</li>
 * </ul>
 * Units: positions are voxel coordinates of the input (sub-voxel), directions are unit vectors in physical
 * space (calibrated voxel size). The hessian is scale-normalised by the tracing sigma (curve thickness SD)
 * per axis: its anisotropy is taken as the anisotropy of the filament profile (MathBox).
 * <p>
 * The hessian, saliency and directions come from a LineField (MovingBoxLineField: a box that moves with the trace).
 * Downsampling (bDownsample): for thick curves the field is on a block-averaged grid, as in semi-auto tracing
 * (DownsampleGrid: factors max(1, round(sigma / dDownsampleSigma)) per axis, kernels of about dDownsampleSigma
 * grid voxels). The tracing works in the voxels of that grid (working voxels: the line points, the steps,
 * the self-intersection test); the public methods take and return input voxel coordinates, except linePoint
 * (working voxels). Steps are one working voxel long, so a downsampled trace is coarser and faster. **/
public class OneClickCore < T extends RealType< T > >
{
	/** reasons for the end of tracing **/
	public enum Stop { NONE, NO_LINE_POINT, DIRECTION, INTENSITY, MASK, SELF_INTERSECTION, BORDER, JUNCTION }

	/** search of the start point: saliency maximum within +- START_SD sigmas of the click **/
	static final double START_SD = 2.0;

	/** the line point of a voxel (the maximum across the line) may be at most LINE_POINT_TOL voxels away
	 * from it per axis. Steger uses half a voxel (the point lies in the voxel), which in 2D finds a line point
	 * in every pixel the line passes through. In 3D it does not: a line through the corner region of a voxel has
	 * its closest point outside of it (e.g. x offset 0.55 with y, z 0.3), and lines on voxel boundaries give 0.51
	 * from both sides, so the chain broke (harness: 0.5 reached 71% of the synthetic cases, 0.55 74%,
	 * replays 0.6 45%, 1.0 47%; the same wrong-branch events). The estimate is still close to the expansion
	 * point, the linking cost then prefers the nearest. **/
	static final double LINE_POINT_TOL = 1.0;

	/** weight of the angle (radians) against the distance (smallest voxels) in the linking cost **/
	static final double LINK_ANGLE_WEIGHT = 1.0;

	/** the next point is at least LINK_MIN_FORWARD smallest voxels ahead **/
	static final double LINK_MIN_FORWARD = 0.25;

	/** and within the cone of LINK_MIN_STEP_COS around the line direction **/
	static final double LINK_MIN_STEP_COS = 0.5;

	/** a candidate closer than SELF_DIST smallest voxels to a traced point is a self-intersection **/
	static final double SELF_DIST = 0.5;

	//------------------ settings (set before init)

	/** tracing (smoothing) sigma, SD in voxels per axis **/
	public final double [] sigma = new double [] {3.0, 3.0, 3.0};

	/** voxel size per axis (physical units) **/
	public final double [] voxelSize = new double [] {1.0, 1.0, 1.0};

	/** directionality constrain: min |cos| of the angle between the line directions of consecutive points **/
	public double dDirectionality = 0.6;

	/** if not NaN, line points where the input is below it are not used **/
	public double dIntensityThreshold = Double.NaN;

	/** if not null, voxels where it is true are not used (existing ROIs) **/
	public Predicate<long[]> occupied = null;

	/** if not null, the candidates of each step are reported to it (debugging, the harness) **/
	public java.util.function.Consumer<String> log = null;

	/** number of threads for the convolutions **/
	public int nThreads = Runtime.getRuntime().availableProcessors();

	/** trace on a block-averaged (downsampled) grid when sigma is large (see the class description) **/
	public boolean bDownsample = false;

	/** target kernel size (grid voxels) of the downsampling **/
	public double dDownsampleSigma = 3.0;

	/** computes the FilamentTrigger signals at every point of the trace (trigger); it only observes, tracing is unchanged.
	 * Set before init (the field then also smooths the input) **/
	public boolean bTrigger = false;
	public final FilamentTrigger trigger = new FilamentTrigger();

	/** resolves junctions with other filaments (FilamentResolver): when the trigger fires (or the trace stalls) the trace follows the
	 * merged ridge to the separation point and on until it leaves the junction, the resolver decides, and the trace keeps the stepper's
	 * way, continues on another arm or a bridge (joined from the entry by a curve) or stops at the entry. Set before init (implies the
	 * trigger). Off: tracing as before. **/
	public boolean bResolve = false;
	public final FilamentResolver< T > resolver = new FilamentResolver<>(this);
	/** the resolver's decisions in the current direction (since begin) **/
	public final ArrayList<FilamentResolver.Decision> decisions = new ArrayList<>();
	/** at most this many junctions per direction **/
	public int nMaxJunctions = 100;
	/** the trigger is not used within this many SDs (tracing sigma, xy) of the start of a direction or of the end of a junction **/
	public double dTriggerStartSD = 3.0;
	/** the image border: a stall within this many SDs (PSF, per axis) of the border of the input is a stop at the border (BORDER),
	 * not a junction, and the trigger is not used there **/
	public double dBorderSD = 2.0;

	/** diagnostics of the joins (FilamentResolver.Decision.join*, step*), observe-only: the traces are unchanged **/
	public boolean bJoinDiag = false;

	/** how the image is continued beyond its borders (only matters where the box reaches past them):
	 * MODE = a constant background, the mode of the first box of the trace (FINDINGS, finding 8) **/
	public MathBox.OutOfBounds oob = MathBox.OutOfBounds.MODE;

	//------------------ state

	RandomAccessibleInterval< T > input;
	RandomAccess< T > raInput;

	/** the line field (hessian, saliency, directions) the tracing runs on; its grid voxels are the working voxels **/
	LineField field;
	/** the field the core makes itself (init): a box that moves with the trace **/
	MovingBoxLineField< T > boxField;
	/** true after the box of the field was recomputed (cleared by the caller, e.g. to show it) **/
	public boolean bBoxMoved = false;

	/** working (grid) voxel size, physical **/
	final double [] vs = new double[3];
	double dMinVox = 1.0;

	/** current point (working voxels) and line direction (physical, unit, oriented along the tracing) **/
	final double [] pos = new double[3];
	final double [] dir = new double[3];

	/** why the last step returned null **/
	public Stop stopReason = Stop.NONE;

	/** restricted neighbour sets (NeighborsHashMap) indexed by the rounded direction **/
	@SuppressWarnings( { "unchecked", "rawtypes" } )
	final List<int[]> [] neighborsArr = new ArrayList[27];

	/** traced points (working voxels) in a spatial hash (rounded positions) for the self-intersection test **/
	final HashMap<Long, ArrayList<double[]>> traced = new HashMap<>();

	/** neighbour sets filled **/
	boolean bNeighbors = false;

	/** with bResolve, the trace of the current direction (since begin): positions (working voxels) and physical, arc length (physical),
	 * trigger signals {mu1, A, ic, icRef} (NaN on joining curves), trigger reasons ("" not fired) **/
	final ArrayList<double[]> hist = new ArrayList<>();
	final ArrayList<double[]> histPhys = new ArrayList<>();
	final ArrayList<Double> histArc = new ArrayList<>();
	final ArrayList<double[]> histSig = new ArrayList<>();
	final ArrayList<String> histWhy = new ArrayList<>();
	/** points of hist returned by step already (the start counts) **/
	int nEmitted = 0;
	/** the trigger counts from this point of hist on (the start, or the end of a junction) **/
	int iResume = 0;
	/** the direction ended at a junction **/
	boolean bJunctionStop = false;
	/** the stall at the current end was resolved already **/
	boolean bStallDone = false;
	/** points still to be returned by step (input voxels) **/
	final ArrayDeque<double[]> out = new ArrayDeque<>();

	/** result of linePoint **/
	public static class LinePoint
	{
		/** position (working voxels, sub-voxel) **/
		public final double [] x = new double[3];
		/** line direction (physical, unit, sign arbitrary) **/
		public final double [] t = new double[3];
		/** line saliency (normalised hessian) **/
		public double dSal;
	}

	/** sets up the line field for the current settings **/
	public void init()
	{
		release();
		boxField = new MovingBoxLineField<>(sigma, bDownsample, dDownsampleSigma, oob, nThreads);
		if(bTrigger || bResolve)
			boxField.enableSmoothed();
		useField(boxField);
		NeighborsHashMap.fill( neighborsArr );
		bNeighbors = true;
		if(input != null)
			setInput(input);
	}

	/** steps on the field f (e.g. a fixed region) without a box of its own: for the resolver's backward traces and line points **/
	void attach(final LineField f, final RandomAccessibleInterval< T > input_)
	{
		if(!bNeighbors)
		{
			NeighborsHashMap.fill( neighborsArr );
			bNeighbors = true;
		}
		useField(f);
		input = input_;
		raInput = input.randomAccess();
	}

	/** traces on the given field (e.g. one computed for the whole image) instead of the moving box of init;
	 * call after init, and after setInput **/
	public void setField(final LineField field_)
	{
		useField(field_);
	}

	void useField(final LineField field_)
	{
		field = field_;
		final long [] ds = field.downsampling();
		dMinVox = Double.MAX_VALUE;
		for (int d = 0; d < 3; d++)
		{
			vs[d] = voxelSize[d] * ds[d];
			dMinVox = Math.min(dMinVox, vs[d]);
		}
	}

	/** the image to trace (input voxels); a new trace (the background beyond the image is estimated again) **/
	public void setInput(final RandomAccessibleInterval< T > input_)
	{
		input = input_;
		raInput = input.randomAccess();
		if(field == boxField)
			boxField.setInput(input);
	}

	public void release()
	{
		if(boxField != null)
			boxField.release();
	}

	/** the line field the tracing runs on **/
	public LineField getField()
	{
		return field;
	}

	/** the box of the line field (input voxels) **/
	public FinalInterval getBoxInterval()
	{
		return new FinalInterval(field.availableInputInterval());
	}

	/** the input voxel nearest to the working position x, inside of the input **/
	long [] inputVoxel(final double [] x)
	{
		final double [] f = field.toInput(x);
		final long [] out = new long[3];
		for (int d = 0; d < 3; d++)
		{
			out[d] = Math.max(input.min(d), Math.min(input.max(d), Math.round(f[d])));
		}
		return out;
	}

	/** the field is made available around x (working voxels) **/
	void ensureBox(final double [] x)
	{
		if(field.ensure(x))
			bBoxMoved = true;
	}

	/** v (working voxels) is inside of the input **/
	boolean insideInput(final long [] v)
	{
		return field.insideGrid(v);
	}

	//------------------ start

	/** start of a trace near the click (voxels): the saliency maximum within +- START_SD sigmas,
	 * its line point if it is one (otherwise the voxel); its line direction to dirOut (physical, unit).
	 * Null if there is no line-like voxel around. **/
	public double [] findStart(final double [] clickIn, final double [] dirOut)
	{
		final double [] click = field.toGrid(clickIn);
		final Interval work = field.gridInterval();
		final double [] sigW = field.gridSigma();
		ensureBox(click);
		final long [] min = new long[3];
		final long [] max = new long[3];
		for (int d = 0; d < 3; d++)
		{
			final long r = (long) Math.ceil(START_SD * sigW[d]);
			min[d] = Math.max(work.min(d), Math.round(click[d]) - r);
			max[d] = Math.min(work.max(d), Math.round(click[d]) + r);
		}
		final long [] v = new long[3];
		final long [] best = new long[3];
		double dBest = 0;
		for (v[2] = min[2]; v[2] <= max[2]; v[2]++)
			for (v[1] = min[1]; v[1] <= max[1]; v[1]++)
				for (v[0] = min[0]; v[0] <= max[0]; v[0]++)
				{
					final double s = field.saliencyAtVoxel(v);
					if(s > dBest)
					{
						dBest = s;
						System.arraycopy(v, 0, best, 0, 3);
					}
				}
		if(!(dBest > 0))
			return null;
		final double [] out = new double[3];
		for (int d = 0; d < 3; d++)
		{
			out[d] = best[d];
		}
		final double [] lp = nearestLinePointW(out, dirOut);
		if(lp != null)
			return field.toInput(lp);
		final double [] tg = new double[3];
		field.saliencyAndVectorAtVoxel(best, tg);
		System.arraycopy(gridToPhys(tg), 0, dirOut, 0, 3);
		return field.toInput(out);
	}

	/** the line point nearest to x (voxels) among the voxel of x and its 26 neighbours, its line direction
	 * (physical, unit) to dirOut; null if there is none. A start (a click, the end of a trace) is often
	 * not exactly on the line, and stepping goes from line point to line point. **/
	public double [] nearestLinePoint(final double [] x, final double [] dirOut)
	{
		return field.toInput(nearestLinePointW(field.toGrid(x), dirOut));
	}

	/** nearestLinePoint in working voxels **/
	double [] nearestLinePointW(final double [] x, final double [] dirOut)
	{
		ensureBox(x);
		final long [] n = new long[3];
		final LinePoint lp = new LinePoint();
		double [] out = null;
		double dBest = Double.MAX_VALUE;
		for (int k = -1; k <= 1; k++)
			for (int j = -1; j <= 1; j++)
				for (int i = -1; i <= 1; i++)
				{
					n[0] = Math.round(x[0]) + i;
					n[1] = Math.round(x[1]) + j;
					n[2] = Math.round(x[2]) + k;
					if(!insideInput(n) || !linePoint(n, lp))
						continue;
					double dd = 0;
					for (int d = 0; d < 3; d++)
					{
						final double r = (lp.x[d] - x[d]) * vs[d];
						dd += r * r;
					}
					if(dd < dBest)
					{
						dBest = dd;
						out = lp.x.clone();
						System.arraycopy(lp.t, 0, dirOut, 0, 3);
					}
				}
		return out;
	}

	//------------------ tracing

	/** forgets the traced points (self-intersection test) **/
	public void clearTrace()
	{
		traced.clear();
	}

	/** adds a traced point (input voxels) for the self-intersection test **/
	public void addTracePoint(final double [] x)
	{
		addTracePointW(field.toGrid(x));
	}

	void addTracePointW(final double [] x)
	{
		traced.computeIfAbsent( packKey(Math.round(x[0]), Math.round(x[1]), Math.round(x[2])), k -> new ArrayList<>() ).add( x.clone() );
	}

	/** removes one traced point equal to x (working voxels) **/
	void removeTracePointW(final double [] x)
	{
		final ArrayList<double[]> cell = traced.get( packKey(Math.round(x[0]), Math.round(x[1]), Math.round(x[2])) );
		if(cell == null)
			return;
		for (int k = cell.size() - 1; k >= 0; k--)
			if(java.util.Arrays.equals(cell.get(k), x))
			{
				cell.remove(k);
				return;
			}
	}

	/** tracing continues from x (voxels) along the direction direction (physical); x is added to the traced points **/
	public void begin(final double [] x, final double [] direction)
	{
		System.arraycopy(field.toGrid(x), 0, pos, 0, 3);
		System.arraycopy(direction, 0, dir, 0, 3);
		LinAlgHelpers.normalize(dir);
		addTracePointW(pos);
		stopReason = Stop.NONE;
		if(bTrigger || bResolve)
		{
			trigger.reset();
			observeTrigger();
		}
		if(bResolve)
		{
			hist.clear();
			histPhys.clear();
			histArc.clear();
			histSig.clear();
			histWhy.clear();
			decisions.clear();
			out.clear();
			record();
			nEmitted = 1;
			iResume = 0;
			bJunctionStop = false;
			bStallDone = false;
			resolver.newDirection();
		}
	}

	/** the trigger signals at the current point **/
	void observeTrigger()
	{
		ensureBox(pos);
		final double [] sigPhys = new double[3];
		for (int d = 0; d < 3; d++)
			sigPhys[d] = sigma[d] * voxelSize[d];
		trigger.observe(field, pos, vs, sigPhys, dir);
	}

	/** current point (input voxels) **/
	public double [] getPosition()
	{
		return field.toInput(pos);
	}

	/** current line direction (physical, unit) **/
	public double [] getDirection()
	{
		return dir.clone();
	}

	/** the next point of the trace (voxels, also added to the traced points), or null (stopReason). Without bResolve Steger's linking
	 * step (stepPlain); with it, junctions are resolved on the way (junction) and their points returned one by one **/
	public double [] step()
	{
		if(!bResolve)
			return stepPlain();
		final double SD = sigma[0] * voxelSize[0];
		while (true)
		{
			if(!out.isEmpty())
				return out.poll();
			if(bJunctionStop)
				return null;
			final double [] q = stepPlain();
			if(q == null)
			{
				if((stopReason == Stop.NO_LINE_POINT || stopReason == Stop.DIRECTION) && hist.size() >= 2 && nearBorder(hist.get(hist.size() - 1)))
				{
					stopReason = Stop.BORDER;
					return null;
				}
				if((stopReason == Stop.NO_LINE_POINT || stopReason == Stop.DIRECTION) && !bStallDone && hist.size() >= 2
						&& decisions.size() < nMaxJunctions)
				{
					bStallDone = true;
					junction(hist.size() - 1, "stall");
					continue;
				}
				return null;
			}
			bStallDone = false;
			final int i = hist.size() - 1;
			if(!histWhy.get(i).isEmpty() && histArc.get(i) - histArc.get(iResume) >= dTriggerStartSD * SD && decisions.size() < nMaxJunctions
					&& !nearBorder(hist.get(i)))
			{
				junction(i, histWhy.get(i));
				continue;
			}
			nEmitted = hist.size();
			return q;
		}
	}

	/** a junction at the trace point iTrig (the trigger fired there, or "stall": the trace ends there): follows the merged ridge to the
	 * separation point (the first point from which, for 2 SDs, mu1 and A are quiet and the corrected brightness is below B_MIN times its
	 * reference at the trigger) and on until the trace leaves the junction, then applies the resolver's decision (the points to return
	 * go to out) **/
	void junction(final int iTrig, final String why)
	{
		final double SD = sigma[0] * voxelSize[0];
		final boolean bStall = why.equals("stall");
		final Stop stallReason = stopReason;
		final int iT = iTrig;
		int iS = -1;
		Stop stepperStop = bStall ? stopReason : null;
		if(bStall)
			iS = hist.size() - 1;
		else
		{
			//the brightness reference at the trigger: the trailing median there, else the median before it
			double refT = histSig.get(iTrig)[3];
			if(Double.isNaN(refT))
			{
				final ArrayList<Double> b = new ArrayList<>();
				for (int i = 0; i < iTrig; i++)
					if(!Double.isNaN(histSig.get(i)[2]))
						b.add(histSig.get(i)[2]);
				b.sort(null);
				refT = b.isEmpty() ? Double.NaN : b.get(b.size() / 2);
			}
			int k = iTrig + 1;
			int iq = -1;
			while (iS < 0)
			{
				//a quiet run from iq counts once the next point (quiet or not) is 2 SDs on (as ExitSearchBench.separation)
				for (; k < hist.size() && iS < 0; k++)
				{
					if(iq >= 0 && histArc.get(k) - histArc.get(iq) >= 2 * SD)
					{
						iS = iq;
						break;
					}
					final double [] g = histSig.get(k);
					final boolean bQuiet = !(g[0] < trigger.MU1_MAX) && !(g[1] > trigger.A_MIN) && !(g[2] / refT > trigger.B_MIN);
					if(!bQuiet)
						iq = -1;
					else if(iq < 0)
						iq = k;
				}
				if(iS >= 0)
					break;
				if(stepPlain() == null)
				{
					stepperStop = stopReason;
					iS = iq >= 0 ? iq : hist.size() - 1;
				}
			}
			//on until the trace leaves the junction: the stepper's own way out
			int nExtra = 0;
			while (stepperStop == null && nExtra++ < 1000)
			{
				final double [] p = histPhys.get(histPhys.size() - 1);
				double dMin = Double.POSITIVE_INFINITY;
				for (int i = iT; i <= iS; i++)
					dMin = Math.min(dMin, resolver.nd(p, histPhys.get(i)));
				if(dMin > resolver.R_TUBE + resolver.STEPPER_SD + 1)
					break;
				if(stepPlain() == null)
					stepperStop = stopReason;
			}
		}
		final FilamentResolver.Decision dc = resolver.resolve(histPhys, iTrig, iT, iS, why);
		decisions.add(dc);
		switch (dc.kind)
		{
			case KEEP:
				//the stepper's points stand; its stop too (the next step stops again, and the stall is resolved then)
				if(stepperStop != null)
					stopReason = stepperStop;
				resumeTrigger();
				break;
			case STOP:
				truncate(iT + 1);
				bJunctionStop = true;
				stopReason = bStall ? stallReason : Stop.JUNCTION;
				break;
			case ARM:
			case BRIDGE:
				if(bJoinDiag)
					stepperToTarget(dc, iS, stepperStop);
				truncate(iT + 1);
				join(dc.t0, dc.target, dc.targetDir);
				if(bJoinDiag)
					joinSaliency(dc, iT + 1);
				bStallDone = false;
				break;
		}
		for (int i = nEmitted; i < hist.size(); i++)
			out.add(field.toInput(hist.get(i)));
		nEmitted = hist.size();
	}

	/** diagnostics (bJoinDiag): the stepper, which has left the junction or stalled, runs on until it is 3 SDs farther from the entry
	 * than the target, or stalls; its closest approach to the target from the separation point iS on. The points are removed again by
	 * the truncation that follows; the stop reason is kept **/
	void stepperToTarget(final FilamentResolver.Decision dc, final int iS, final Stop stepperStop)
	{
		final Stop keep = stopReason;
		final double SD = sigma[0] * voxelSize[0];
		final double dLimit = resolver.nd(dc.p0, dc.target) + 3;
		boolean bStalled = stepperStop != null;
		for (int n = 0; !bStalled && n < 5000; n++)
		{
			if(resolver.nd(dc.p0, histPhys.get(histPhys.size() - 1)) > dLimit)
				break;
			if(stepPlain() == null)
				bStalled = true;
		}
		double dMin = Double.POSITIVE_INFINITY;
		for (int i = iS; i < histPhys.size(); i++)
			dMin = Math.min(dMin, resolver.nd(histPhys.get(i), dc.target));
		dc.stepReachSD = dMin;
		dc.stepArcSD = (histArc.get(histArc.size() - 1) - histArc.get(iS)) / SD;
		dc.stepStalled = bStalled;
		dc.stepEnd = histPhys.get(histPhys.size() - 1).clone();
		stopReason = keep;
	}

	/** diagnostics (bJoinDiag): the saliency along the joining curve (trace points from iFrom on), relative to the decision's
	 * reference, on a field computed once over the curve **/
	void joinSaliency(final FilamentResolver.Decision dc, final int iFrom)
	{
		final double [] lo = new double[3], hi = new double[3];
		Arrays.fill(lo, Double.POSITIVE_INFINITY);
		Arrays.fill(hi, Double.NEGATIVE_INFINITY);
		for (int i = iFrom - 1; i < histPhys.size(); i++)
			for (int d = 0; d < 3; d++)
			{
				lo[d] = Math.min(lo[d], histPhys.get(i)[d]);
				hi[d] = Math.max(hi[d], histPhys.get(i)[d]);
			}
		final MovingBoxLineField< T > f = resolver.region(lo, hi, 1);
		if(f == null)
			return;
		double len = 0, dark = 0, run = 0, maxRun = 0, minS = Double.POSITIVE_INFINITY;
		dc.joinSal = new double[histPhys.size() - iFrom];
		for (int i = iFrom; i < histPhys.size(); i++)
		{
			final double s = f.saliencyAtVoxel(resolver.gridVoxel(histPhys.get(i))) / dc.salRef;
			dc.joinPts.add(histPhys.get(i).clone());
			dc.joinSal[i - iFrom] = s;
			final double ds = resolver.nd(histPhys.get(i), histPhys.get(i - 1));
			len += ds;
			minS = Math.min(minS, s);
			if(s < resolver.SAL_FRAC)
			{
				dark += ds;
				run += ds;
				maxRun = Math.max(maxRun, run);
			}
			else
				run = 0;
		}
		f.release();
		dc.joinLenSD = len;
		dc.joinDarkSD = maxRun;
		dc.joinDarkFrac = len > 0 ? dark / len : Double.NaN;
		dc.joinMinSal = minS;
	}

	/** the trigger starts again at the current point **/
	void resumeTrigger()
	{
		trigger.reset();
		observeTrigger();
		iResume = hist.size() - 1;
	}

	/** removes the points from index i on from the trace of the direction (and the traced points); the last point left is the current one **/
	void truncate(final int i)
	{
		while (hist.size() > i)
		{
			final int k = hist.size() - 1;
			removeTracePointW(hist.get(k));
			hist.remove(k);
			histPhys.remove(k);
			histArc.remove(k);
			histSig.remove(k);
			histWhy.remove(k);
		}
		System.arraycopy(hist.get(hist.size() - 1), 0, pos, 0, 3);
	}

	/** joins the current point (heading t0) to target (physical) by a cubic Hermite curve that leaves along t0 and arrives along
	 * targetDir (tangents scaled by the chord length), sampled every smallest working voxel; tracing continues from target along
	 * targetDir **/
	void join(final double [] t0, final double [] target, final double [] targetDir)
	{
		final double [] p0 = histPhys.get(histPhys.size() - 1);
		final double L = Math.sqrt(FilamentResolver.d2(p0, target));
		final int nDense = Math.max(10, (int) Math.ceil(20 * L / dMinVox));
		final Interval g = field.gridInterval();
		double [] prev = p0;
		double acc = 0;
		for (int k = 1; k < nDense; k++)
		{
			final double s = (double) k / nDense;
			final double h00 = 2 * s * s * s - 3 * s * s + 1, h10 = s * s * s - 2 * s * s + s, h01 = -2 * s * s * s + 3 * s * s, h11 = s * s * s - s * s;
			final double [] x = new double[3];
			for (int d = 0; d < 3; d++)
				x[d] = h00 * p0[d] + h10 * L * t0[d] + h01 * target[d] + h11 * L * targetDir[d];
			acc += Math.sqrt(FilamentResolver.d2(x, prev));
			prev = x;
			if(acc < dMinVox || Math.sqrt(FilamentResolver.d2(x, target)) < 0.5 * dMinVox)
				continue;
			acc = 0;
			final double [] gx = gridOf(x);
			for (int d = 0; d < 3; d++)
				gx[d] = Math.max(g.min(d), Math.min(g.max(d), gx[d]));
			System.arraycopy(gx, 0, pos, 0, 3);
			addTracePointW(pos);
			recordPlain();
		}
		System.arraycopy(gridOf(target), 0, pos, 0, 3);
		System.arraycopy(targetDir, 0, dir, 0, 3);
		LinAlgHelpers.normalize(dir);
		addTracePointW(pos);
		trigger.reset();
		observeTrigger();
		record();
		iResume = hist.size() - 1;
	}

	/** the grid position of the physical position x **/
	double [] gridOf(final double [] x)
	{
		return field.toGrid(new double [] {x[0] / voxelSize[0], x[1] / voxelSize[1], x[2] / voxelSize[2]});
	}

	/** the grid position x lies within dBorderSD SDs (PSF, per axis) of the border of the input (axes of one voxel do not count) **/
	boolean nearBorder(final double [] x)
	{
		final double [] p = field.toInput(x);
		for (int d = 0; d < Math.min(3, input.numDimensions()); d++)
			if(input.dimension(d) > 1 && Math.min(p[d] - input.min(d), input.max(d) - p[d]) <= dBorderSD * sigma[d])
				return true;
		return false;
	}

	/** the physical position of the grid position x **/
	double [] physOf(final double [] x)
	{
		final double [] p = field.toInput(x);
		for (int d = 0; d < 3; d++)
			p[d] *= voxelSize[d];
		return p;
	}

	/** adds the current point and the trigger's signals to the trace of the direction **/
	void record()
	{
		addHist(new double [] {trigger.mu1, trigger.A, trigger.ic, trigger.icRef}, trigger.fired ? trigger.reason : "");
	}

	/** adds the current point without signals (a joining curve) **/
	void recordPlain()
	{
		addHist(new double [] {Double.NaN, Double.NaN, Double.NaN, Double.NaN}, "");
	}

	void addHist(final double [] sig, final String why)
	{
		final double [] p = physOf(pos);
		histArc.add(histPhys.isEmpty() ? 0.0 : histArc.get(histArc.size() - 1) + Math.sqrt(FilamentResolver.d2(p, histPhys.get(histPhys.size() - 1))));
		hist.add(pos.clone());
		histPhys.add(p);
		histSig.add(sig);
		histWhy.add(why);
	}

	/** Steger's linking step from the current point: the next point (voxels, also added to the traced points),
	 * or null (stopReason) **/
	double [] stepPlain()
	{
		ensureBox(pos);
		final long [] gc = new long[3];
		for (int d = 0; d < 3; d++)
		{
			gc[d] = Math.round(pos[d]);
		}
		//Steger's set of neighbours around the line direction
		final double [] tg = physToGrid(dir);
		int nIndex = 0;
		for (int d = 0; d < 3; d++)
		{
			nIndex = nIndex * 3 + ((int) Math.round(tg[d]) + 1);
		}
		final List<int[]> set = neighborsArr[nIndex];
		if(set == null)
		{
			stopReason = Stop.NO_LINE_POINT;
			return null;
		}
		final long [] n = new long[3];
		final LinePoint lp = new LinePoint();
		final LinePoint best = new LinePoint();
		double dBestCost = Double.MAX_VALUE;
		//the most specific reason why the candidates were rejected
		Stop reason = Stop.NO_LINE_POINT;
		boolean bAnyInside = false;
		for (final int [] o : set)
		{
			for (int d = 0; d < 3; d++)
			{
				n[d] = gc[d] + o[d];
			}
			if(!insideInput(n))
				continue;
			bAnyInside = true;
			if(!(field.saliencyAtVoxel(n) > 0))
			{
				report(n, null, "saliency");
				continue;
			}
			if(!linePoint(n, lp))
			{
				report(n, log == null ? null : lp, "not a line point");
				continue;
			}
			final double dCos = Math.abs(LinAlgHelpers.dot(lp.t, dir));
			if(dCos < dDirectionality)
			{
				report(n, lp, "direction");
				reason = later(reason, Stop.DIRECTION);
				continue;
			}
			double dForward = 0;
			double dDist = 0;
			for (int d = 0; d < 3; d++)
			{
				final double s = (lp.x[d] - pos[d]) * vs[d];
				dForward += s * dir[d];
				dDist += s * s;
			}
			dDist = Math.sqrt(dDist);
			if(dForward < LINK_MIN_FORWARD * dMinVox || dForward < LINK_MIN_STEP_COS * dDist)
			{
				report(n, lp, "not ahead");
				continue;
			}
			//the input voxel of the line point (the threshold and the mask are in input voxels)
			final long [] nr = inputVoxel(lp.x);
			if(!Double.isNaN(dIntensityThreshold) && raInput.setPositionAndGet(nr).getRealDouble() < dIntensityThreshold)
			{
				reason = later(reason, Stop.INTENSITY);
				continue;
			}
			if(occupied != null && occupied.test(nr))
			{
				reason = later(reason, Stop.MASK);
				continue;
			}
			if(isTraced(lp.x))
			{
				reason = later(reason, Stop.SELF_INTERSECTION);
				continue;
			}
			final double dCost = dDist / dMinVox + LINK_ANGLE_WEIGHT * Math.acos(Math.min(1.0, dCos));
			if(log != null)
			{
				report(n, lp, String.format("cost %.2f", dCost));
			}
			if(dCost < dBestCost)
			{
				dBestCost = dCost;
				System.arraycopy(lp.x, 0, best.x, 0, 3);
				System.arraycopy(lp.t, 0, best.t, 0, 3);
				best.dSal = lp.dSal;
			}
		}
		if(dBestCost == Double.MAX_VALUE)
		{
			stopReason = bAnyInside ? reason : Stop.BORDER;
			return null;
		}
		if(LinAlgHelpers.dot(best.t, dir) < 0)
		{
			LinAlgHelpers.scale(best.t, -1.0, best.t);
		}
		System.arraycopy(best.x, 0, pos, 0, 3);
		System.arraycopy(best.t, 0, dir, 0, 3);
		addTracePointW(pos);
		if(bTrigger || bResolve)
			observeTrigger();
		if(bResolve)
			record();
		return field.toInput(pos);
	}

	void report(final long [] n, final LinePoint lp, final String sWhat)
	{
		if(log == null)
			return;
		if(lp == null)
			log.accept(String.format("  (%d,%d,%d) %s", n[0], n[1], n[2], sWhat));
		else
			log.accept(String.format("  (%d,%d,%d) x (%.2f,%.2f,%.2f) t (%.2f,%.2f,%.2f) sal %.3g: %s", n[0], n[1], n[2],
					lp.x[0], lp.x[1], lp.x[2], lp.t[0], lp.t[1], lp.t[2], lp.dSal, sWhat));
	}

	/** of two rejection reasons the one of the later test (the candidate got further) **/
	static Stop later(final Stop a, final Stop b)
	{
		return b.ordinal() > a.ordinal() ? b : a;
	}

	/** Steger's line point test of the voxel n (in the box; working voxels, lp.x too): the line direction is the eigenvector of the
	 * smallest absolute eigenvalue of the normalised hessian (both other eigenvalues negative: a bright line);
	 * the maximum of the second order Taylor polynomial (normalised hessian and gradient, converted to voxel units)
	 * in the plane through n perpendicular to it must lie within LINE_POINT_TOL voxels of n per axis.
	 * The plane is perpendicular in voxel units, so its point on the line is the one closest to the voxel centre
	 * in the units of the test (in physical units, with anisotropic voxels the point of a steep line moves along
	 * the line and out of the voxel: with z voxels 3 times larger a helix climbing at 45 degrees stopped after 2 steps).
	 * The result goes to lp. **/
	public boolean linePoint(final long [] n, final LinePoint lp)
	{
		final double [] h = new double[6];
		final double [] g = new double[3];
		if(!field.hessianAtVoxel(n, h) || !field.gradientAtVoxel(n, g))
			return false;
		final double [] tn = new double[3];
		lp.dSal = SteerableLineFilter.saliency(h, tn);
		for (int d = 0; d < 3; d++)
		{
			lp.x[d] = Double.NaN;
		}
		if(!(lp.dSal > 0))
			return false;
		field.normToGridDir(tn, tn);
		System.arraycopy(gridToPhys(tn), 0, lp.t, 0, 3);
		//to voxel units
		final double [] sc = field.gridSigma();
		h[0] /= sc[0] * sc[0];
		h[1] /= sc[0] * sc[1];
		h[2] /= sc[0] * sc[2];
		h[3] /= sc[1] * sc[1];
		h[4] /= sc[1] * sc[2];
		h[5] /= sc[2] * sc[2];
		for (int d = 0; d < 3; d++)
		{
			g[d] /= sc[d];
		}
		final double [] u = new double[3];
		final double [] v = new double[3];
		crossSectionBasis(tn, u, v);
		final double [] hu = new double[3];
		final double [] hv = new double[3];
		hessianTimes(h, u, hu);
		hessianTimes(h, v, hv);
		final double a11 = LinAlgHelpers.dot(u, hu);
		final double a12 = LinAlgHelpers.dot(u, hv);
		final double a22 = LinAlgHelpers.dot(v, hv);
		final double b1 = LinAlgHelpers.dot(u, g);
		final double b2 = LinAlgHelpers.dot(v, g);
		final double det = a11 * a22 - a12 * a12;
		if(!(det > 0) || a11 + a22 >= 0)
			return false;
		final double ca = (a12 * b2 - a22 * b1) / det;
		final double cb = (a12 * b1 - a11 * b2) / det;
		boolean bInside = true;
		for (int d = 0; d < 3; d++)
		{
			final double dOff = ca * u[d] + cb * v[d];
			if(Math.abs(dOff) > LINE_POINT_TOL)
				bInside = false;
			lp.x[d] = n[d] + dOff;
		}
		return bInside;
	}

	boolean isTraced(final double [] x)
	{
		final long [] c = new long[3];
		for (int d = 0; d < 3; d++)
		{
			c[d] = Math.round(x[d]);
		}
		final double dLim2 = (SELF_DIST * dMinVox) * (SELF_DIST * dMinVox);
		//(SELF_DIST is at most half of a voxel: neighbouring hash cells are enough)
		for (long dz = -1; dz <= 1; dz++)
			for (long dy = -1; dy <= 1; dy++)
				for (long dx = -1; dx <= 1; dx++)
				{
					final ArrayList<double[]> cell = traced.get( packKey(c[0] + dx, c[1] + dy, c[2] + dz) );
					if(cell == null)
						continue;
					for (final double [] p : cell)
					{
						double dd = 0;
						for (int d = 0; d < 3; d++)
						{
							final double r = (p[d] - x[d]) * vs[d];
							dd += r * r;
						}
						if(dd < dLim2)
							return true;
					}
				}
		return false;
	}

	/** packs 3 coordinates (each within +-2^20) into one long **/
	static long packKey(final long x, final long y, final long z)
	{
		final long nOff = 1L << 20;
		final long nMask = (1L << 21) - 1;
		return (((x + nOff) & nMask) << 42) | (((y + nOff) & nMask) << 21) | ((z + nOff) & nMask);
	}

	//------------------ units

	/** direction in working voxel units -> unit direction in physical space **/
	public double [] gridToPhys(final double [] v)
	{
		final double [] out = new double[3];
		for (int d = 0; d < 3; d++)
		{
			out[d] = v[d] * vs[d];
		}
		LinAlgHelpers.normalize(out);
		return out;
	}

	/** direction in physical space -> unit direction in working voxel units **/
	public double [] physToGrid(final double [] v)
	{
		final double [] out = new double[3];
		for (int d = 0; d < 3; d++)
		{
			out[d] = v[d] / vs[d];
		}
		LinAlgHelpers.normalize(out);
		return out;
	}

	static void hessianTimes(final double [] h, final double [] x, final double [] out)
	{
		out[0] = h[0] * x[0] + h[1] * x[1] + h[2] * x[2];
		out[1] = h[1] * x[0] + h[3] * x[1] + h[4] * x[2];
		out[2] = h[2] * x[0] + h[4] * x[1] + h[5] * x[2];
	}

	/** two unit vectors u, v perpendicular to the unit vector t and to each other **/
	static void crossSectionBasis(final double [] t, final double [] u, final double [] v)
	{
		//the axis least aligned with t
		int nAxis = 0;
		for (int d = 1; d < 3; d++)
		{
			if(Math.abs(t[d]) < Math.abs(t[nAxis]))
				nAxis = d;
		}
		final double [] a = new double[3];
		a[nAxis] = 1.0;
		LinAlgHelpers.cross(t, a, u);
		LinAlgHelpers.normalize(u);
		LinAlgHelpers.cross(t, u, v);
		LinAlgHelpers.normalize(v);
	}
}
