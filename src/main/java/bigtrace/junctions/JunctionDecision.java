package bigtrace.junctions;

import java.util.ArrayList;
import java.util.List;

/** The resolver's decision at one junction (FilamentResolver.resolve), with what it was made from and, optionally, diagnostics of
 * the join (OneClickCore.bJoinDiag). Positions physical, distances in PSF SDs. **/
public class JunctionDecision
{
	/** KEEP: the stepper's points stand; ARM: on along another arm; BRIDGE: across a gap to a cone candidate; STOP: at the entry;
	 * MASKED: the stepper again from the entry, the paths between paired arms masked (FilamentResolver.ALONE 2) **/
	public enum Kind { KEEP, ARM, BRIDGE, STOP, MASKED }
	public Kind kind;
	/** trigger point, entry, separation point (indices into the trace of the direction); the trigger's signals ("stall" for a stall) **/
	public int iTrig, iT, iS;
	/** the point whose heading is the entry's (iT unless FilamentResolver.ENTRY_BACK_HEADING) **/
	public int iH;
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
	/** the field over the junction for display (FilamentResolver.bKeepField; null otherwise): its box on the trace's grid (first grid
	 * voxel, size, downsampling factors: grid voxel g covers input voxels g * ds to g * ds + ds - 1), per grid voxel (x fastest) the
	 * saliency, the connectivity's line measure (Sato or the saliency; the saliency without connectivity) and the distance to the
	 * nearest stretch point in SDs; the tube's radius R_TUBE + TUBE_TOL in SDs; the measure's reference (salRef for the saliency),
	 * its name, and the connectivity's threshold as a fraction of the reference (CONNECT_FRAC; NaN without connectivity) **/
	public long [] fieldMin, fieldDims, fieldDs;
	public float [] fieldSal, fieldMeasure, fieldDist;
	public double fieldTubeSD, fieldMeasureRef, fieldConnectFrac = Double.NaN;
	public String fieldMeasureName;
	/** the arm the stepper left by, -1: none **/
	public int stepperArm = -1;
	/** the joint assignment: E's partner (arm index), -1: E alone **/
	public int choice = -1;
	/** best total against the second best over E's partners (deg), infinite if there is one option **/
	public double margin = Double.POSITIVE_INFINITY;
	/** how many times the follow was extended (FilamentResolver.SEP_EXTEND) before this decision **/
	public int sepExtended = 0;
	/** the bridge chosen (cone candidate {x, y, z, dx, dy, dz (along the heading), distance, saliency, alpha, beta}), or null **/
	public double [] bridge;
	/** the stepper's arm was taken because of a near-tie **/
	public boolean trusted;
	/** the separation point lies at the border (OneClickCore.bBorderJunction): kind STOP, the trace stopped at the border **/
	public boolean border;
	/** the joint assignment was made on path costs (FilamentResolver.PATH_TIE_DEG) **/
	public boolean pathTie;
	/** MASKED: the masked stepper stalled inside the tube and the stop became a stall junction (OneClickCore.bMaskedStall) **/
	public boolean maskedStall;
	/** the arm taken (KEEP, ARM), -1 otherwise **/
	public int arm = -1;
	/** where the trace continues (BRIDGE, ARM): position and direction, physical **/
	public double [] target, targetDir;
	/** the margin is below TIE_DEG **/
	public boolean ambiguous;
	/** run time, ms **/
	public double ms;
	/** profile of the decision (ms): the filament behind the click (first decision of a direction only), the field over the junction
	 * (fieldVoxels grid voxels), the saliency reference and the arms, the connectivity, the rest (matching, decision, entry alone); and
	 * in the stepper outside the resolver (following the merged ridge, leaving the junction, applying the decision) **/
	public double msBehind, msField, msArms, msConnect, msRest, msStep;
	/** with FilamentResolver.bArmPaths and connectivity: per arm the cheapest path from the entry through the tube (as dc.path; null
	 * if not connected) and the entry's pair cost with it (deg) **/
	public List<List<double[]>> armPaths;
	public double [] armPairCost;
	/** diagnostics (FilamentResolver.bArmPaths): for every pair i < j of the entry (0) and the arms (k + 1) connected through the tube,
	 * {i, j, pair cost} and the cheapest path from i to j (TubeConnectivity.path, physical, from i's point) **/
	public List<double[]> pairInfo;
	public List<List<double[]>> pairPaths;
	public long fieldVoxels;

	//------------------ connectivity (FilamentResolver.bConnect)

	/** the component of the entry (0) and of each arm (k + 1) in the tube, -1 if it has no non-empty voxel near it **/
	public int [] comp;
	/** the path from the entry to the arm joined (ARM; physical, grid voxels, the entry's voxel left out) **/
	public List<double[]> path;
	/** the entry left alone (FilamentResolver.ALONE): "A" no arms, "B" no arm connected to the entry, "C" connected arms but the
	 * entry left alone by the pairing; "" otherwise **/
	public String alone = "";
	/** MASKED: the points of the paths between the paired arms (physical); the stepper may not come within MASK_SD of them **/
	public List<double[]> mask;
	/** MASKED: the stepper left the tube (and tracing went on), else it stopped inside **/
	public boolean escaped;
	/** the length the stretch was extended by after a stepper stop (FilamentResolver.SEP_EXT_SD; SDs), 0 if not **/
	public double sepExtSD = 0;

	//------------------ diagnostics of a join (ARM, BRIDGE; OneClickCore.bJoinDiag, observe-only)

	/** the join's length (SDs), the longest stretch along it with saliency below SAL_FRAC salRef and the share of its length below
	 * that, its lowest saliency (relative to salRef) **/
	public double joinLenSD = Double.NaN, joinDarkSD = Double.NaN, joinDarkFrac = Double.NaN, joinMinSal = Double.NaN;
	/** the stepper run on until it is 3 SDs farther from the entry than the target, or stalls: its closest approach to the target
	 * (SDs, from the separation point on), the arc it ran beyond the separation point (SDs), and whether it stalled first **/
	public double stepReachSD = Double.NaN, stepArcSD = Double.NaN;
	public boolean stepStalled;
	/** where the stepper run on ended (physical) **/
	public double [] stepEnd;
	/** the joining curve's points (physical) and their saliency relative to salRef **/
	public final List<double[]> joinPts = new ArrayList<>();
	public double [] joinSal;

	//------------------ diagnostics of the separation (OneClickCore.bJoinDiag, observe-only)

	/** the trace points from up to 20 before the trigger to the last one followed (to the separation point and on out of the junction),
	 * as at the decision: {arc from the trigger (SDs), mu1, A, corrected brightness / its reference at the trigger, x, y, z}; the
	 * separation point is the row sepRow **/
	public final List<double[]> sepSig = new ArrayList<>();
	public int sepRow = -1;

	/** every voxel on the tube's shell (distance within TUBE_TOL of R_TUBE) as the arm search tested it: {x, y, z (voxel, physical),
	 * distance (SDs), saliency / salRef, line point (1/0), |cos| of the line direction to the outward normal (NaN without a line point),
	 * near the points of before (1/0, NaN without a line point)}; the 'before' points themselves in shellBefore **/
	public final List<double[]> shellDiag = new ArrayList<>();
	public final List<double[]> shellBefore = new ArrayList<>();
}
