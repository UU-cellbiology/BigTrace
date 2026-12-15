package bigtrace.junctions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.imglib2.type.numeric.RealType;
import bigtrace.linefield.MathBox;
import bigtrace.linefield.MovingBoxLineField;
import bigtrace.oneclick.OneClickCore;

/** The multi-filament resolver of one-click tracing ("Findings: multi filament resolver", summary items 1-5), the decision at one
 * junction. OneClickCore finds the junction (the trigger, following the merged ridge to the separation point, the stepper's own way
 * out) and applies the decision (JunctionStepper); this class decides from the trace:
 * <ol>
 * <li>Arms (ArmSearch.tube): line points on a tube of R_TUBE PSF SDs around the trace from the entry to the separation point (distance
 * within TUBE_TOL, line direction within ARM_DEG of the outward normal, saliency at least SAL_FRAC of the trace's), more than BEFORE_SD
 * from the trace before the entry and from the filament traced BACK_LEN SDs backwards from the start; merged within MERGE_SD (most
 * salient kept), at most MAX_ARMS (most salient).</li>
 * <li>Joint assignment (ArmMatching) of the entry E (the entry point, direction back along the heading: the chord over the last 2 SDs)
 * and the arms: pair cost the mean of the two bends onto the chord between two arms, an arm left alone ALONE_DEG; among the pairings
 * within TIE_DEG of the cheapest, the one with E's cheapest pair. With bConnect only pairs connected through the tube
 * (TubeConnectivity).</li>
 * <li>Bridge when E is left alone (not with bConnect): the straightest line point (pair cost from E) in a cone of CONE_DEG and CONE_LEN
 * SDs ahead of the separation point, line direction within CONE_BETA, saliency at least CONE_SAL; never on the line of an arm paired
 * with another (within PAIRED_SD and PAIRED_DEG of it).</li>
 * <li>Trust the stepper: if the margin (second cheapest against the cheapest pairing over E's partners) is below TRUST_DEG and the
 * stepper itself left by another arm, the stepper's arm; a stop is never overridden.</li>
 * </ol>
 * Distances in PSF SDs: the tracing sigma, physical, per axis (psf). Positions physical (input voxels times the voxel size).
 * The image is looked at in fields computed for the region needed (ResolverFields), on the trace's grid. **/
public class FilamentResolver < T extends RealType< T > >
{
	//------------------ arms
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
	/** saliency reference from the trace behind the entry (default false): when A or mu1 fired, the reference points (saliency
	 * reference, connectivity's reference) are the trace points SAL_REF_FROM_SD to SAL_REF_TO_SD SDs of trace before the entry, as B's
	 * trailing brightness reference (FilamentTrigger.REF_FROM_SD, REF_TO_SD), instead of the SAL_REF_POINTS points up to the entry;
	 * the SAL_REF_POINTS points when the trace before the entry is shorter than SAL_REF_FROM_SD + 1 SDs **/
	public boolean SAL_REF_TRAIL = false;
	/** with SAL_REF_TRAIL, the trailing reference for every trigger (B and stalls too), not only when A or mu1 fired (default false;
	 * 2026-12-15, ExM example 004: a stall inside a bright crossing took its reference there and the dim continuation was not connected) **/
	public boolean SAL_REF_TRAIL_ALL = false;
	/** with SAL_REF_TRAIL_ALL, how B and stalls combine the trailing reference with the reference of the SAL_REF_POINTS points up to the
	 * entry (saliency reference and connectivity's reference each): 0 the trailing one, 1 the lower of the two, 2 their mean (2026-12-15,
	 * ExM examples: a stall in a bright crossing needs the trailing one, a stall in a dim stretch the local one) **/
	public int SAL_REF_COMBINE = 0;
	public double SAL_REF_FROM_SD = 4;
	public double SAL_REF_TO_SD = 12;
	/** the stepper left by an arm if its trace beyond the separation point comes within this of it **/
	public double STEPPER_SD = 2;

	//------------------ joint assignment
	public double ALONE_DEG = 45;
	public double TIE_DEG = 10;
	public boolean bTrust = true;
	public double TRUST_DEG = 10;

	/** turn limit (default 0, off): two of the entry and the arms are never paired when the turn between them, the angle between the
	 * first's direction reversed (into the junction) and the second's (out of it), is above TURN_MAX_DEG **/
	public double TURN_MAX_DEG = 0;
	/** path tie-break (default 0, off; needs bConnect): when the entry's two cheapest allowed partners differ by less than PATH_TIE_DEG
	 * in pair cost, every allowed pair's cost is replaced by its path cost (pathCost: the bends of the cheapest path through the tube
	 * at its two ends) and the joint assignment is made on those **/
	public double PATH_TIE_DEG = 0;
	/** with the path tie-break, the entry's partner from the cheapest joint pairing on path costs (no TIE_DEG preference for the
	 * entry's cheapest pair); default false: decided as without it (ArmMatching.decide(TIE_DEG)) **/
	public boolean PATH_TIE_JOINT = false;
	/** with the path tie-break, a winding penalty added to every path cost: PATH_LEN_DEG x (path length / chord - 1), lengths in SDs
	 * (deg; 0: off; at 90 a path 1.5 times its chord costs 45 deg more, as much as an arm left alone) **/
	public double PATH_LEN_DEG = 0;

	//------------------ connectivity
	/** connectivity (default off): two of the entry and the arms can be paired only when a path joins them through the tube (within
	 * R_TUBE + TUBE_TOL SDs of the stretch) without entering an empty voxel (saliency at most CONNECT_FRAC salRef; 0: exactly zero),
	 * 26-neighbourhood on the trace's grid; the entry joins its arm along the cheapest such path (Dijkstra, cost of a step: its length
	 * in SDs times 1 - s / sMax + PATH_EPS); no bridge: the entry left alone stops (TubeConnectivity) **/
	public boolean bConnect = false;
	public double CONNECT_FRAC = 0;
	public double PATH_EPS = 0.05;
	/** connectivity on the line measure of Sato et al. 1998 with this alpha (gammas 1) instead of the saliency; NaN: the saliency **/
	public double CONNECT_SATO = Double.NaN;
	/** with connectivity, the entry left alone (no partner): 0 stop at the entry; 1 keep the stepper's points; 2 keep them if no arm is
	 * connected to the entry (no arms, or none in the entry's component), else run the stepper again from the entry with the paths
	 * between the paired arms masked (MASK_SD) until it stops or leaves the tube **/
	public int ALONE = 0;
	/** diagnostics (bench only, default false): with connectivity, the path from the entry to every arm into the decision
	 * (JunctionDecision.armPaths); the decision unchanged **/
	public boolean bArmPaths = false;
	public double MASK_SD = 1.5;

	//------------------ separation after a stepper stop
	/** when the stepper stopped before a separation point was found (or the trigger is a stall), the stretch goes on in a straight
	 * line to the point SEP_EXT_SD SDs from the entry along its heading, which becomes the separation point (unless the stop is
	 * already as far from the entry); 0: off, the stretch ends where the stepper stopped **/
	public double SEP_EXT_SD = 0;
	/** the follow to the separation point ends this many SDs of trace after the trigger if no separation point was found by then (the
	 * point reached, or the start of a quiet run under way, is the separation point); 0: off, the follow goes on until the stepper
	 * stops (JunctionStepper.followToSeparation) **/
	public double SEP_MAX_SD = 0;
	/** the follow to the separation point also ends at the next junction: where mu1 or A fires after SEP_NEXT_GAP_SD SDs of trace in which
	 * neither did (B alone may be up all the while, as on a merged pair); the separation point is the start of the quiet run under way,
	 * else the point before (JunctionStepper.followToSeparation); false: off **/
	public boolean SEP_NEXT_JUNCTION = false;
	public double SEP_NEXT_GAP_SD = 2;
	/** when the follow was ended by SEP_MAX_SD and the decision's margin is below SEP_EXTEND_DEG (the arms do not tell the filaments
	 * apart, as inside a long merged stretch), the follow goes on another SEP_MAX_SD SDs and the junction is decided again, at most this
	 * many times; 0: off **/
	public int SEP_EXTEND = 0;
	public double SEP_EXTEND_DEG = 10;

	//------------------ entry
	/** when mu1 is among the signals that fired (the orientation field is distorted there), the entry is taken this many SDs of trace
	 * before the trigger point (its position, heading and the start of the stretch; never before the points already returned or the
	 * last junction); the trace is cut back to it for a join or a stop. While on, JunctionStepper returns points only once the trace is
	 * this far past them. 0: off, the entry is the trigger point (JunctionBench -eback) **/
	public double ENTRY_BACK_SD = 0;
	/** with ENTRY_BACK_SD: only the heading is taken there (the chord over the 2 SDs before that point); the entry, the stretch and the
	 * trace stay at the trigger point, and points are returned at once **/
	public boolean ENTRY_BACK_HEADING = false;
	/** with ENTRY_BACK_SD, go back also when the trigger was B alone (not only with mu1 among the signals); A and stalls unchanged.
	 * On in the user preset (from 2026-12-08: with tubeness B often fires before mu1 at kissing pairs) **/
	public boolean ENTRY_BACK_B = false;
	/** with ENTRY_BACK_SD and ENTRY_BACK_HEADING, the heading of a stall is also taken ENTRY_BACK_SD back (default false: at the stall point);
	 * the step back may cross the points kept from the last decision, not the end of the last join **/
	public boolean ENTRY_BACK_STALL = false;

	//------------------ bridge
	/** keep the field over the junction in the decision, for display (OCVisDebug; JunctionDecision.fieldSal) **/
	public boolean bKeepField = false;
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

	/** the setting for users, the best on the synthetic set so far (D0, 2026-12-07; ResolverBench -rtube 7.5 -connect 0.2 -sato 0.5
	 * -alone 2 -masksd 1 -sepext 8 -ebackhead 2.5): a 7.5 SD tube; Sato connectivity (alpha 0.5, above 0.2 of the reference), so no
	 * bridge; the entry left alone keeps the stepper's way, or with connected arms paired among themselves the stepper runs again
	 * with their paths masked (1 SD); after a stepper stop the stretch goes on to 8 SDs from the entry; when mu1 or B alone fired,
	 * the entry heading is taken 2.5 SDs back (B alone from 2026-12-08, ResolverBench -ebackb before). The other values are the
	 * defaults above. **/
	public void setUserPreset()
	{
		R_TUBE = 7.5;
		bConnect = true;
		CONNECT_FRAC = 0.2;
		CONNECT_SATO = 0.5;
		ALONE = 2;
		MASK_SD = 1.0;
		SEP_EXT_SD = 8;
		ENTRY_BACK_SD = 2.5;
		ENTRY_BACK_HEADING = true;
		ENTRY_BACK_B = true;
		//from 2026-12-14 (real data, ExM example 001)
		SAL_REF_TRAIL = true;
		SEP_MAX_SD = 8;
		SAL_FRAC = 0.25;
		//from 2026-12-14 (ExM example 002): a junction at the border with the entry heading out of the image stops there
		core.bBorderJunction = true;
		//from 2026-12-14 (ExM example 002): the trigger is used right after a join (the arm is R_TUBE SDs from the junction)
		core.dTriggerStartJoinSD = 0;
		//from 2026-12-14 (ExM example 002): after a KEEP the stepper's points only up to the tube's shell, the trigger on from there
		core.bKeepToShell = true;
		//from 2026-12-14 (joining bundles, shallow crossings): the follow ends at the next junction instead of after SEP_MAX_SD SDs
		SEP_MAX_SD = 0;
		SEP_NEXT_JUNCTION = true;
		//from 2026-12-15 (ExM examples 002, 003): path tie-break joint at 5 deg with the path length cost 90, heading 2.5 SDs back at a
		//stall, the stepper rerun with the mask at a stall too
		PATH_TIE_DEG = 5;
		PATH_TIE_JOINT = true;
		PATH_LEN_DEG = 90;
		ENTRY_BACK_STALL = true;
		core.bMaskedStall = true;
		//from 2026-12-15 (ExM example 004): B and stalls take the lower of the trailing and the local reference
		SAL_REF_TRAIL_ALL = true;
		SAL_REF_COMBINE = 1;
	}

	final OneClickCore< T > core;
	/** the image as the resolver sees it **/
	final ResolverFields< T > fields;
	final ArmSearch< T > search;
	/** the filament behind the start of the current direction (physical), traced at its first junction **/
	List<double[]> behind = null;

	public FilamentResolver(final OneClickCore< T > core_)
	{
		core = core_;
		fields = new ResolverFields<>(core);
		search = new ArmSearch<>(this);
	}

	/** a new trace direction **/
	public void newDirection()
	{
		behind = null;
		fields.units();
	}

	/** decides at a junction. pts: the trace of the current direction (physical) up to its last point, including the stepper's points
	 * beyond the separation point; iTrig, iT, iS: trigger point, entry, separation point **/
	public JunctionDecision resolve(final List<double[]> pts, final int iTrig, final int iT, final int iS, final String why)
	{
		return resolve(pts, iTrig, iT, iS, why, false);
	}

	/** as above; bStopped: the stepper stopped before a separation point was found (or the trigger is a stall), so the stretch may be
	 * extended (SEP_EXT_SD) **/
	public JunctionDecision resolve(final List<double[]> pts, final int iTrig, final int iT, final int iS, final String why, final boolean bStopped)
	{
		return resolve(pts, iTrig, iT, iS, why, bStopped, iT);
	}

	/** as above; iH: the point whose heading is the entry's (iT, or before it with ENTRY_BACK_HEADING) **/
	public JunctionDecision resolve(final List<double[]> pts, final int iTrig, final int iT, final int iS, final String why, final boolean bStopped,
			final int iH)
	{
		final long tS = System.nanoTime();
		fields.units();
		final double [] arc = JunctionGeometry.arcs(pts);
		final JunctionDecision dc = newDecision(pts, arc, iTrig, iT, iS, why, iH);
		if(behind == null)
			behind = traceBehind(pts, arc);
		long tP = System.nanoTime();
		dc.msBehind = (tP - tS) / 1e6;

		//the junction region: the tube around the stretch and the points of the saliency reference
		final List<double[]> stretch = new ArrayList<>(pts.subList(iT, iS + 1));
		if(bStopped && SEP_EXT_SD > 0)
			extendStretch(dc, stretch);
		for (final double [] q : stretch)
			dc.stretch.add(q.clone());
		final int [] ref = refRange(pts, iT, why);
		final int [] refLoc = {Math.max(0, iT - SAL_REF_POINTS), iT};
		final boolean bComb = SAL_REF_COMBINE > 0 && !amTrigger(why) && (ref[0] != refLoc[0] || ref[1] != refLoc[1]);
		final MovingBoxLineField< T > fj = junctionField(pts, stretch,
				bComb ? new int [] {Math.min(ref[0], refLoc[0]), Math.max(ref[1], refLoc[1])} : ref);
		long tN = System.nanoTime();
		dc.msField = (tN - tP) / 1e6;
		tP = tN;
		if(fj == null)
		{
			dc.kind = JunctionDecision.Kind.STOP;
			dc.ms = (System.nanoTime() - tS) / 1e6;
			return dc;
		}
		dc.fieldVoxels = fj.box.dims[0] * fj.box.dims[1] * fj.box.dims[2];
		dc.salRef = saliencyReference(fj, pts, ref);
		if(bComb)
			dc.salRef = combineRef(dc.salRef, saliencyReference(fj, pts, refLoc));
		findArms(dc, fj, pts, stretch);
		tN = System.nanoTime();
		dc.msArms = (tN - tP) / 1e6;
		tP = tN;

		//joint assignment of the entry (first) and the arms
		final List<double[]> L = new ArrayList<>();
		L.add(new double [] {dc.p0[0], dc.p0[1], dc.p0[2], -dc.t0[0], -dc.t0[1], -dc.t0[2]});
		L.addAll(dc.arms);
		final ArmMatching m = new ArmMatching(L, ALONE_DEG);
		if(TURN_MAX_DEG > 0)
			for (int i = 0; i < L.size(); i++)
				for (int j = i + 1; j < L.size(); j++)
				{
					final double [] a = L.get(i), b = L.get(j);
					if(JunctionGeometry.ang(new double [] {-a[3], -a[4], -a[5]}, new double [] {b[3], b[4], b[5]}) > TURN_MAX_DEG)
						m.allowed[i][j] = false;
				}
		TubeConnectivity< T > cn = null;
		if(bConnect)
		{
			cn = new TubeConnectivity<>(this, fj, stretch, dc.salRef, pts.subList(ref[0], ref[1] + 1),
					bComb ? pts.subList(refLoc[0], refLoc[1] + 1) : null, L);
			dc.comp = cn.comp;
			for (int i = 0; i < L.size(); i++)
				for (int j = i + 1; j < L.size(); j++)
					m.allowed[i][j] &= cn.connected(i, j);
		}
		tN = System.nanoTime();
		dc.msConnect = (tN - tP) / 1e6;
		tP = tN;
		if(bArmPaths && cn != null)
		{
			dc.armPaths = new ArrayList<>();
			dc.armPairCost = new double[dc.arms.size()];
			for (int k = 0; k < dc.arms.size(); k++)
			{
				dc.armPairCost[k] = m.cost[0][k + 1];
				dc.armPaths.add(cn.path(0, k + 1));
			}
			dc.pairInfo = new ArrayList<>();
			dc.pairPaths = new ArrayList<>();
			for (int i = 0; i < L.size(); i++)
				for (int j = i + 1; j < L.size(); j++)
				{
					final List<double[]> pa = cn.path(i, j);
					if(pa == null)
						continue;
					dc.pairInfo.add(new double [] {i, j, m.cost[i][j]});
					dc.pairPaths.add(pa);
				}
		}
		if(bKeepField)
			keepField(dc, fj, stretch, cn);
		if(PATH_TIE_DEG > 0 && cn != null && dc.arms.size() >= 2)
			pathTie(dc, m, cn, L);
		if(!dc.arms.isEmpty())
		{
			m.run();
			dc.choice = m.decide(dc.pathTie && PATH_TIE_JOINT ? 0 : TIE_DEG);
			dc.margin = m.margin();
		}
		dc.ambiguous = dc.margin < TIE_DEG;

		if(dc.choice < 0 && bBridge && !bConnect)
			dc.bridge = bridge(pts, iS, dc, L, m.armPairs());
		decide(dc, m, cn);
		if(cn != null && dc.choice < 0 && dc.kind == JunctionDecision.Kind.STOP && ALONE > 0)
			entryAlone(dc, m, cn);
		tN = System.nanoTime();
		dc.msRest = (tN - tP) / 1e6;
		dc.ms = (tN - tS) / 1e6;
		return dc;
	}

	/** the decision's record of the junction: indices, arcs, entry point and heading, separation point **/
	JunctionDecision newDecision(final List<double[]> pts, final double [] arc, final int iTrig, final int iT, final int iS, final String why,
			final int iH)
	{
		final JunctionDecision dc = new JunctionDecision();
		dc.iTrig = iTrig;
		dc.iT = iT;
		dc.iS = iS;
		dc.why = why;
		dc.nPts = pts.size();
		dc.arcTrig = arc[iTrig];
		dc.arcFollow = arc[iS] - arc[iT];
		dc.p0 = pts.get(iT).clone();
		dc.pS = pts.get(iS).clone();
		dc.t0 = JunctionGeometry.heading(pts, arc, iH, 2 * fields.psf[0]);
		dc.iH = iH;
		return dc;
	}

	/** the stretch after a stepper stop: on from its last point in a straight line, steps of at most 0.5 SD, to the point SEP_EXT_SD SDs
	 * from the entry along the entry heading t0, the new separation point dc.pS; nothing if the stretch already ends that far from the
	 * entry **/
	void extendStretch(final JunctionDecision dc, final List<double[]> stretch)
	{
		final double [] tn = new double[3];
		for (int d = 0; d < 3; d++)
			tn[d] = dc.t0[d] / fields.psf[d];
		final double s = SEP_EXT_SD / Math.sqrt(tn[0] * tn[0] + tn[1] * tn[1] + tn[2] * tn[2]);
		final double [] q = new double[3];
		for (int d = 0; d < 3; d++)
			q[d] = dc.p0[d] + s * dc.t0[d];
		final double [] a = stretch.get(stretch.size() - 1);
		if(nd(a, dc.p0) >= SEP_EXT_SD)
			return;
		final int n = (int) Math.ceil(nd(a, q) / 0.5);
		for (int k = 1; k <= n; k++)
		{
			final double [] x = new double[3];
			for (int d = 0; d < 3; d++)
				x[d] = a[d] + (q[d] - a[d]) * k / n;
			stretch.add(x);
		}
		dc.pS = q.clone();
		dc.sepExtSD = nd(a, q);
	}

	/** the filament behind the start of the direction: traced BACK_LEN SDs backwards from the start (physical, the start left out) **/
	List<double[]> traceBehind(final List<double[]> pts, final double [] arc)
	{
		final double SD = fields.psf[0];
		int j = 0;
		while (j < pts.size() - 1 && arc[j] < 2 * SD)
			j++;
		final double [] t1 = JunctionGeometry.unit(pts.get(j), pts.get(0));
		final MovingBoxLineField< T > fb = fields.region(pts.get(0), pts.get(0), BACK_LEN + 2);
		final List<double[]> out = new ArrayList<>();
		if(fb != null)
		{
			final List<double[]> bt = fields.outward(pts.get(0), t1, BACK_LEN);
			out.addAll(bt.subList(1, bt.size()));
		}
		return out;
	}

	/** the field over the junction: the tube around the stretch (R_TUBE + 1 SDs) and the points of the saliency reference before the
	 * entry iT; null if it is outside of the image **/
	MovingBoxLineField< T > junctionField(final List<double[]> pts, final List<double[]> stretch, final int [] ref)
	{
		final double [] lo = new double[3], hi = new double[3];
		fields.bounds(stretch, R_TUBE + 1, lo, hi);
		for (int i = ref[0]; i <= ref[1]; i++)
			for (int d = 0; d < 3; d++)
			{
				lo[d] = Math.min(lo[d], pts.get(i)[d] - core.voxelSize[d]);
				hi[d] = Math.max(hi[d], pts.get(i)[d] + core.voxelSize[d]);
			}
		return fields.region(lo, hi, 0);
	}

	/** the field f over the junction into the decision (JunctionDecision.fieldSal): per grid voxel of its box the saliency, the
	 * connectivity's line measure (cn's: Sato or the saliency; the saliency without connectivity) and the distance to the stretch (SDs) **/
	void keepField(final JunctionDecision dc, final MovingBoxLineField< T > f, final List<double[]> stretch, final TubeConnectivity< T > cn)
	{
		final MathBox box = f.box;
		dc.fieldMin = box.boxMin.clone();
		dc.fieldDims = box.dims.clone();
		dc.fieldDs = f.downsampling().clone();
		dc.fieldTubeSD = R_TUBE + TUBE_TOL;
		dc.fieldMeasureRef = cn != null ? cn.ref : dc.salRef;
		dc.fieldMeasureName = cn == null || Double.isNaN(cn.satoAlpha) ? "saliency" : String.format(java.util.Locale.US, "Sato (alpha %.2g)", cn.satoAlpha);
		dc.fieldConnectFrac = cn != null ? CONNECT_FRAC : Double.NaN;
		final int nx = (int) box.dims[0], ny = (int) box.dims[1], nz = (int) box.dims[2];
		dc.fieldSal = new float[nx * ny * nz];
		dc.fieldMeasure = new float[nx * ny * nz];
		dc.fieldDist = new float[nx * ny * nz];
		final long [] v = new long[3];
		int i = 0;
		for (int z = 0; z < nz; z++)
			for (int y = 0; y < ny; y++)
				for (int x = 0; x < nx; x++, i++)
				{
					v[0] = box.boxMin[0] + x;
					v[1] = box.boxMin[1] + y;
					v[2] = box.boxMin[2] + z;
					dc.fieldSal[i] = (float) f.saliencyAtVoxel(v);
					dc.fieldMeasure[i] = cn != null ? (float) cn.measure(v) : dc.fieldSal[i];
					final double [] p = fields.phys(f, v);
					double dMin = Double.POSITIVE_INFINITY;
					for (final double [] q : stretch)
						dMin = Math.min(dMin, fields.nd(p, q));
					dc.fieldDist[i] = (float) dMin;
				}
	}

	/** PATH_TIE_DEG: if the entry's two cheapest allowed partners are within PATH_TIE_DEG, the costs of all allowed pairs become their
	 * path costs (pairs without a path keep theirs) **/
	void pathTie(final JunctionDecision dc, final ArmMatching m, final TubeConnectivity< T > cn, final List<double[]> L)
	{
		double c1 = Double.POSITIVE_INFINITY, c2 = Double.POSITIVE_INFINITY;
		for (int j = 1; j < L.size(); j++)
		{
			if(!m.allowed[0][j])
				continue;
			final double c = m.cost[0][j];
			if(c < c1)
			{
				c2 = c1;
				c1 = c;
			}
			else if(c < c2)
				c2 = c;
		}
		if(!(c2 - c1 < PATH_TIE_DEG))
			return;
		dc.pathTie = true;
		for (int i = 0; i < L.size(); i++)
			for (int j = i + 1; j < L.size(); j++)
			{
				if(!m.allowed[i][j])
					continue;
				final List<double[]> pa = cn.path(i, j);
				if(pa != null)
					m.cost[i][j] = pathCost(L.get(i), L.get(j), pa);
			}
	}

	/** the path cost of the path from a to b (a, b {x, y, z, dx, dy, dz (outward)}, physical): the path with a and b as its ends,
	 * resampled every 0.25 SDs and smoothed over 1 SD (ends kept); the mean of the angle between a's inward direction and the path's
	 * first 1.5 SDs and the angle between its last 1.5 SDs and b's outward direction (deg; as analysis/oneclick/d0/path_shape.py),
	 * plus the winding penalty PATH_LEN_DEG x (length / chord - 1) **/
	double pathCost(final double [] a, final double [] b, final List<double[]> path)
	{
		final List<double[]> P = new ArrayList<>();
		P.add(new double [] {a[0], a[1], a[2]});
		for (final double [] q : path)
			P.add(q);
		P.add(new double [] {b[0], b[1], b[2]});
		final double [] s = new double[P.size()];
		for (int i = 1; i < P.size(); i++)
			s[i] = s[i - 1] + nd(P.get(i - 1), P.get(i));
		final double step = 0.25, len = s[s.length - 1];
		final List<double[]> Q = new ArrayList<>();
		int k = 0;
		for (double t = 0; ; t += step)
		{
			final double tt = Math.min(t, len);
			while (k < s.length - 2 && s[k + 1] < tt)
				k++;
			final double w = s[k + 1] > s[k] ? (tt - s[k]) / (s[k + 1] - s[k]) : 0;
			final double [] p0 = P.get(k), p1 = P.get(k + 1);
			Q.add(new double [] {p0[0] + w * (p1[0] - p0[0]), p0[1] + w * (p1[1] - p0[1]), p0[2] + w * (p1[2] - p0[2])});
			if(tt >= len)
				break;
		}
		final int n = Q.size();
		final List<double[]> S = new ArrayList<>(Q);
		if(n >= 5)
			for (int i = 2; i < n - 2; i++)
			{
				final double [] m = new double[3];
				for (int j = -2; j <= 2; j++)
					for (int d = 0; d < 3; d++)
						m[d] += Q.get(i + j)[d] / 5;
				S.set(i, m);
			}
		final int i15 = Math.min(n - 1, 6);
		final double [] u0 = new double[3], u1 = new double[3];
		for (int d = 0; d < 3; d++)
		{
			u0[d] = S.get(i15)[d] - S.get(0)[d];
			u1[d] = S.get(n - 1)[d] - S.get(Math.max(0, n - 7))[d];
		}
		final double leave = JunctionGeometry.ang(new double [] {-a[3], -a[4], -a[5]}, u0);
		final double arrive = JunctionGeometry.ang(u1, new double [] {b[3], b[4], b[5]});
		final double chord = nd(P.get(0), P.get(P.size() - 1));
		final double wind = PATH_LEN_DEG > 0 && chord > 0 ? PATH_LEN_DEG * Math.max(0, len / chord - 1) : 0;
		return 0.5 * (leave + arrive) + wind;
	}

	/** the median saliency of the trace at the reference points ref (refRange) **/
	double saliencyReference(final MovingBoxLineField< T > f, final List<double[]> pts, final int [] ref)
	{
		final double [] sl = new double[ref[1] - ref[0] + 1];
		for (int i = ref[0], k = 0; i <= ref[1]; i++, k++)
			sl[k] = f.saliencyAtVoxel(fields.gridVoxel(pts.get(i)));
		Arrays.sort(sl);
		return sl[sl.length / 2];
	}

	/** A or mu1 among the triggers (why) **/
	static boolean amTrigger(final String why)
	{
		if(why == null)
			return false;
		for (final String w : why.split("\\+"))
			if(w.equals("A") || w.equals("mu1"))
				return true;
		return false;
	}

	/** the trailing reference a and the local one b combined (SAL_REF_COMBINE: 1 the lower, 2 the mean; otherwise a) **/
	double combineRef(final double a, final double b)
	{
		return SAL_REF_COMBINE == 1 ? Math.min(a, b) : SAL_REF_COMBINE == 2 ? 0.5 * (a + b) : a;
	}

	/** the reference points of a decision at the entry iT, first and last index: the SAL_REF_POINTS points before the entry and the
	 * entry; with SAL_REF_TRAIL, when A or mu1 fired (why; any trigger with SAL_REF_TRAIL_ALL), the points SAL_REF_FROM_SD to SAL_REF_TO_SD
	 * SDs of trace before the entry **/
	int [] refRange(final List<double[]> pts, final int iT, final String why)
	{
		final int [] def = {Math.max(0, iT - SAL_REF_POINTS), iT};
		if(!SAL_REF_TRAIL || why == null)
			return def;
		if(!amTrigger(why) && !SAL_REF_TRAIL_ALL)
			return def;
		double back = 0;
		int i1 = -1, i0 = -1;
		for (int i = iT; i > 0; i--)
		{
			back += nd(pts.get(i), pts.get(i - 1));
			if(back >= SAL_REF_FROM_SD && i1 < 0)
				i1 = i - 1;
			if(back <= SAL_REF_TO_SD)
				i0 = i - 1;
			else
				break;
		}
		if(i1 < 0 || back < SAL_REF_FROM_SD + 1 || i0 > i1)
			return def;
		return new int [] {i0, i1};
	}

	/** the arms (at most MAX_ARMS, most salient) and the one the stepper left by (its points beyond the separation point come within
	 * STEPPER_SD of it) **/
	void findArms(final JunctionDecision dc, final MovingBoxLineField< T > f, final List<double[]> pts, final List<double[]> stretch)
	{
		final List<double[]> before = new ArrayList<>(pts.subList(0, dc.iT));
		before.addAll(behind);
		if(core.bJoinDiag)
			dc.shellBefore.addAll(before);
		final List<double[]> all = search.tube(f, stretch, before, dc.salRef, core.bJoinDiag ? dc.shellDiag : null);
		for (int k = 0; k < all.size() && k < MAX_ARMS; k++)
			dc.arms.add(all.get(k));
		for (int k = 0; k < dc.arms.size() && dc.stepperArm < 0; k++)
			for (int i = dc.iS; i < pts.size(); i++)
				if(fields.nd(pts.get(i), dc.arms.get(k)) <= STEPPER_SD)
				{
					dc.stepperArm = k;
					break;
				}
	}

	/** the bridge: the cone candidate (from the separation point iS along the heading) straightest from the entry L[0] that passes
	 * CONE_BETA and CONE_SAL and is not on the line of an arm of the pairs paired; null if none **/
	double [] bridge(final List<double[]> pts, final int iS, final JunctionDecision dc, final List<double[]> L, final List<int[]> paired)
	{
		final double [] x0 = dc.pS;
		final double [] lo = new double[3], hi = new double[3];
		search.coneBounds(x0, dc.t0, lo, hi);
		final MovingBoxLineField< T > fc = fields.region(lo, hi, 0);
		if(fc == null)
			return null;
		double best = Double.POSITIVE_INFINITY;
		double [] out = null;
		for (final double [] q : search.cone(fc, x0, dc.t0, pts.subList(0, iS + 1), dc.salRef))
		{
			if(q[9] > CONE_BETA || q[7] < CONE_SAL * dc.salRef)
				continue;
			boolean bOnPaired = false;
			for (final int [] pr : paired)
				for (final int a : pr)
					if(search.onLine(q, L.get(a)))
						bOnPaired = true;
			if(bOnPaired)
				continue;
			final double c = JunctionGeometry.pairCost(L.get(0), q);
			if(c < best)
			{
				best = c;
				out = q;
			}
		}
		return out;
	}

	/** the decision's kind and target from the assignment (dc.choice), the bridge, trust in the stepper and, with connectivity, the
	 * path to the arm **/
	void decide(final JunctionDecision dc, final ArmMatching m, final TubeConnectivity< T > cn)
	{
		if(dc.choice >= 0)
		{
			dc.kind = JunctionDecision.Kind.ARM;
			dc.arm = dc.choice;
		}
		else
			dc.kind = dc.bridge != null ? JunctionDecision.Kind.BRIDGE : JunctionDecision.Kind.STOP;
		if(bTrust && dc.kind != JunctionDecision.Kind.STOP && dc.margin < TRUST_DEG && dc.stepperArm >= 0 && dc.arm != dc.stepperArm
				&& (cn == null || m.allowed[0][dc.stepperArm + 1]))
		{
			dc.kind = JunctionDecision.Kind.ARM;
			dc.arm = dc.stepperArm;
			dc.trusted = true;
		}
		if(dc.kind == JunctionDecision.Kind.ARM && dc.arm == dc.stepperArm)
			dc.kind = JunctionDecision.Kind.KEEP;
		if(dc.kind == JunctionDecision.Kind.ARM)
		{
			final double [] a = dc.arms.get(dc.arm);
			dc.target = new double [] {a[0], a[1], a[2]};
			dc.targetDir = new double [] {a[3], a[4], a[5]};
			if(cn != null)
			{
				dc.path = cn.path(0, dc.arm + 1);
				if(dc.path == null)
				{
					dc.kind = JunctionDecision.Kind.STOP;
					dc.target = null;
					dc.targetDir = null;
				}
			}
		}
		else if(dc.kind == JunctionDecision.Kind.BRIDGE)
		{
			dc.target = new double [] {dc.bridge[0], dc.bridge[1], dc.bridge[2]};
			dc.targetDir = new double [] {dc.bridge[3], dc.bridge[4], dc.bridge[5]};
		}
	}

	/** the entry left alone with connectivity (ALONE 1, 2): keep the stepper's points (KEEP), or (ALONE 2, arms connected to the entry)
	 * MASKED with the paths between the arms paired by the cheapest pairing **/
	void entryAlone(final JunctionDecision dc, final ArmMatching m, final TubeConnectivity< T > cn)
	{
		boolean bConn = false;
		for (int k = 0; k < dc.arms.size(); k++)
			bConn |= cn.connected(0, k + 1);
		dc.alone = dc.arms.isEmpty() ? "A" : bConn ? "C" : "B";
		dc.arm = dc.stepperArm;
		if(ALONE == 1 || !bConn)
		{
			dc.kind = JunctionDecision.Kind.KEEP;
			return;
		}
		dc.kind = JunctionDecision.Kind.MASKED;
		dc.mask = new ArrayList<>();
		for (final int [] pr : m.armPairs())
		{
			final List<double[]> p = cn.path(pr[0], pr[1]);
			if(p != null)
				dc.mask.addAll(p);
			for (final int a : pr)
				dc.mask.add(dc.arms.get(a - 1));
		}
	}

	//------------------ for the core's diagnostics

	/** distance in PSF SDs **/
	public double nd(final double [] a, final double [] b)
	{
		return fields.nd(a, b);
	}

	/** a field over the box lo-hi (physical) widened by margin SDs (ResolverFields.region) **/
	MovingBoxLineField< T > region(final double [] lo, final double [] hi, final double margin)
	{
		return fields.region(lo, hi, margin);
	}

	/** the grid voxel of the physical position x **/
	long [] gridVoxel(final double [] x)
	{
		return fields.gridVoxel(x);
	}
}
