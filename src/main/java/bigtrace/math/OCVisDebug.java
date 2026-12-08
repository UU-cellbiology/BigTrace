package bigtrace.math;

import com.jogamp.opengl.GL3;

import java.awt.Color;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import org.joml.Matrix4fc;

import bdv.viewer.animate.MessageOverlayAnimator;
import bigtrace.BigTrace;
import bigtrace.BigTraceData;
import bigtrace.gui.BCsettings;
import bigtrace.rois.Roi3D;
import bigtrace.scene.VisCone;
import bigtrace.scene.VisLineAndPoints;
import bigtrace.scene.VisPointsScaled;
import bigtrace.scene.VisPolygonFlat;
import bvvpg.vistools.Bvv;
import bvvpg.vistools.BvvFunctions;
import bvvpg.vistools.BvvStackSource;
import net.imglib2.Interval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.RealPoint;
import net.imglib2.type.numeric.integer.UnsignedByteType;

/** Debug visualization of one-click tracing (BigTrace.bOCVisDebugEnabled).
 * After every step of live one-click tracing, two cones are shown at the new point:
 * - cones.get(CONE_LAST): last direction (last eigenvector / step direction),
 *   opening = directionality constrain: half angle acos(dAngleThreshold), candidates outside it are skipped;
 * - cones.get(CONE_HISTORY): history (momentum) direction, only with stiffness > 0, opening from stiffness:
 *   half angle at which the step score factor cos^p (p = dScorePowStep = 4*stiffness) drops to 1/2.
 * Directions come in physical (scaled) space, positions in voxel coordinates.
 * Junction passages: the elongated line filter map of the junction box is shown as a BVV source 
 * while the passage is traced, the raw data (analysis channel) is hidden (display and alpha range 0-0), 
 * as in the semi-auto trace box mode. After the passage the map is removed and the raw data restored.
 * Gap bridging: polylines.get(POLY_BRIDGE_SEARCH) shows the search direction (heading, up to the search reach),
 * polylines.get(POLY_BRIDGE_JUMP) the jump to the landing point (if found), with a message in BVV. 
 * They are hidden at the next step after a bridge, after a failed one they stay until the next tracing.
 * Branch-first junction passage (JunctionBranchPassage): the junction box saliency is shown instead of the map,
 * polylines.get(POLY_BRANCH_HEADING) is the extrapolated heading (up to the cross-section of the target),
 * polylines.get(POLY_BRANCH_TARGET) the target with its line direction (+-1 SD), 
 * polylines.get(POLY_BRANCH_PATH) the planned passage curve,
 * polygons.get(POLYGON_BRANCH_SECTION) the searched region of the cross-section with the target (or the last searched one),
 * points.get(POINTS_BRANCH_CANDIDATES) the candidates found there, points.get(POINTS_BRANCH_REJECTED) the saliency maxima
 * rejected there (saliency below the threshold or orientation outside the constrain),
 * polylines from POLY_BRANCH_ALT_FIRST (N_BRANCH_ALT of them) the curves planned to the other candidates (not chosen, 
 * they turn more), points.get(POINTS_COAST_END) the end of the map coasting when it is refined. 
 * They stay while the passage is traced.
 * Junction resolution (OneClickCore.bResolve, showJunction): at every decision of the resolver, the entry (white point) with its
 * heading (white line), the stretch from the entry to the separation point (blue line, separation point a blue ring), the arms found
 * on the tube (segments of +-1 SD along their direction: taken green, the stepper's yellow, others grey), the join to the arm taken
 * (magenta) and the masked paths (MASKED, orange points); a message in BVV and a description in the console (printJunction), then
 * a pause (nJunctionDelayMs). They stay until the next decision or the next trace (clearJunction).
 * Updates come from the tracing thread, drawing from the render thread: both are synchronized.
 * BVV sources are added/removed on the event dispatch thread. **/
public class OCVisDebug
{
	final BigTrace<?> bt;
	
	//cones for visualization
	final public List<VisCone> cones = new ArrayList<>();
	
	//lines for visualization
	final public List<VisLineAndPoints> polylines = new ArrayList<>();

	//points for visualization
	final public List<VisPointsScaled> points = new ArrayList<>();
	
	//cross-sections (planes) for visualization
	final public List<VisPolygonFlat> polygons = new ArrayList<>();

	/** index in cones: last direction, opening = directionality constrain **/
	public static final int CONE_LAST = 0;

	/** index in cones: history (momentum) direction, opening from stiffness **/
	public static final int CONE_HISTORY = 1;

	/** number of step cones **/
	static final int N_CONES = 2;
	
	/** index in polylines: gap bridging search direction (heading, up to the search reach) **/
	public static final int POLY_BRIDGE_SEARCH = 0;
	
	/** index in polylines: gap bridging jump (current point to the landing point) **/
	public static final int POLY_BRIDGE_JUMP = 1;
	
	/** index in polylines: branch-first passage, extrapolated heading **/
	public static final int POLY_BRANCH_HEADING = 2;
	
	/** index in polylines: branch-first passage, chosen target and its direction **/
	public static final int POLY_BRANCH_TARGET = 3;
	
	/** index in polylines: branch-first passage, planned curve **/
	public static final int POLY_BRANCH_PATH = 4;
	
	/** first index in polylines: branch-first passage, curves to the other (not chosen) candidates **/
	public static final int POLY_BRANCH_ALT_FIRST = 5;
	
	/** maximum number of shown curves to the other candidates **/
	public static final int N_BRANCH_ALT = 7;
	
	/** first index in polylines: branch-first maximally bending paths (bending cone) **/
	public static final int POLY_BEND_FIRST = POLY_BRANCH_ALT_FIRST + N_BRANCH_ALT;
	
	/** maximum number of shown maximally bending paths **/
	public static final int N_BEND_PATHS = 8;
	
	/** number of polylines **/
	static final int N_POLYLINES = POLY_BEND_FIRST + N_BEND_PATHS;
	
	/** visibility of polylines (same indices) **/
	final boolean [] bPolylineVisible = new boolean[N_POLYLINES];
	
	/** index in polygons: branch-first passage, searched region of the cross-section with the target **/
	public static final int POLYGON_BRANCH_SECTION = 0;
	
	/** number of polygons **/
	static final int N_POLYGONS = 1;
	
	/** visibility of polygons (same indices) **/
	final boolean [] bPolygonVisible = new boolean[N_POLYGONS];
	
	/** index in points: branch-first passage, candidates (possible branches) in the cross-section **/
	public static final int POINTS_BRANCH_CANDIDATES = 0;
	
	/** index in points: branch-first passage, rejected saliency maxima in the cross-section **/
	public static final int POINTS_BRANCH_REJECTED = 1;
	
	/** index in points: end point of the map coasting (when refined) **/
	public static final int POINTS_COAST_END = 2;
	
	/** number of point sets **/
	static final int N_POINTS = 3;
	
	/** visibility of point sets (same indices) **/
	final boolean [] bPointsVisible = new boolean[N_POINTS];

	//------------------ junction resolution (showJunction)

	/** junction lines: heading, stretch, join, then the arms **/
	final List<VisLineAndPoints> jLines = new ArrayList<>();
	static final int JL_HEADING = 0, JL_STRETCH = 1, JL_JOIN = 2, JL_ARM_FIRST = 3;
	/** maximum number of arms shown **/
	public static final int N_JUNCTION_ARMS = 12;
	final boolean [] bJLineVisible = new boolean[JL_ARM_FIRST + N_JUNCTION_ARMS];
	/** junction points: entry, separation point, mask **/
	final List<VisPointsScaled> jPoints = new ArrayList<>();
	static final int JP_ENTRY = 0, JP_SEP = 1, JP_MASK = 2;
	final boolean [] bJPointsVisible = new boolean[3];

	/** colours of the junction display **/
	public Color colorJHeading = Color.WHITE;
	public Color colorJStretch = new Color(0x25, 0x7d, 0xe0);
	public Color colorJArmTaken = Color.GREEN;
	public Color colorJArmStepper = Color.YELLOW;
	public Color colorJArmOther = Color.LIGHT_GRAY;
	public Color colorJJoin = Color.MAGENTA;
	public Color colorJMask = Color.ORANGE;
	/** length of the heading line and half length of an arm segment, in SDs (tracing sigma, xy) **/
	public double dJHeadingSD = 3.0, dJArmSD = 1.0;
	/** size of the entry, separation and mask points (in smallest voxel sizes) **/
	public float fJPointSize = 5.0f;
	/** pause when a junction decision is shown (ms); 0 = no pause **/
	public int nJunctionDelayMs = 1500;
	/** zoom in on the junction (stretch and arms) when a decision is shown **/
	public boolean bJunctionZoom = false;
	/** print every decision to the console **/
	public boolean bJunctionConsole = true;

	int nConeSurfaceRender = BigTraceData.SURFACE_SILHOUETTE;

	boolean initialized = false;

	/** color of the last direction cone **/
	public Color colorLast = Color.YELLOW;

	/** color of the history direction cone **/
	public Color colorHistory = Color.CYAN;

	/** color of the gap bridging search direction **/
	public Color colorBridgeSearch = Color.ORANGE;
	
	/** color of the gap bridging jump **/
	public Color colorBridgeJump = Color.GREEN;
	
	/** colors of the branch-first passage: heading, target, planned curve **/
	public Color colorBranchHeading = Color.WHITE;
	public Color colorBranchTarget = Color.RED;
	public Color colorBranchPath = Color.MAGENTA;
	
	/** color of the curves to the other (not chosen) candidates **/
	public Color colorBranchAlt = new Color(140, 60, 140);
	
	/** color of the bending cone and the maximally bending paths **/
	public Color colorBendCone = new Color(120, 220, 120);
	
	/** color of the end point of the map coasting **/
	public Color colorCoastEnd = Color.ORANGE;
	
	/** pause when the branch-first plan is shown (ms); 0 = no pause **/
	public int nBranchPlanDelayMs = 1500;

	/** zoom in on the junction (hessian) box when the branch-first plan is shown, before the pause
	 * (as "zoom in to click", D: centered view animation, screen fraction BigTraceData.dZoomBoxScreenFraction) **/
	public boolean bBranchPlanZoom = true;
	
	/** color, line thickness and render type (Roi3D.OUTLINE, WIRE, SURFACE) of the branch-first cross-section **/
	public Color colorBranchSection = new Color(100, 180, 255);
	public float fSectionThickness = 2.0f;
	public int nSectionRenderType = Roi3D.WIRE;
	
	/** colors and size (in smallest voxel sizes) of the branch-first candidates (filled) and rejected maxima (rings) **/
	public Color colorBranchCandidates = Color.YELLOW;
	public Color colorBranchRejected = Color.GRAY;
	public float fBranchPointSize = 6.0f;
	
	/** thickness of the debug lines **/
	public float fLineThickness = 3.0f;

	/** cone length in units of the largest tracing SD (physical) **/
	public double dConeLengthSD = 3.0;

	/** pause after every step (ms), to watch the tracing step by step; 0 = no pause **/
	public int nStepDelayMs = 0;
	
	/** pause when a junction map is shown (ms), before the passage is traced; 0 = no pause **/
	public int nJunctionMapDelayMs = 1500;
	
	/** pause when gap bridging is shown (ms); 0 = no pause **/
	public int nGapBridgeDelayMs = 1500;
	
	/** gap bridging was shown during the current step (lines are kept until the next one) **/
	boolean bBridgeJustShown = false;

	/** junction map source in BVV, null if not shown (changed on the event dispatch thread) **/
	volatile BvvStackSource<UnsignedByteType> bvvMap = null;
	
	/** the map was shown during the current step (kept for one more step if there is no passage) **/
	boolean bMapJustShown = false;
	
	/** brightness/alpha of the junction map, kept between junctions **/
	final BCsettings bcMap = new BCsettings();
	
	/** brightness/alpha of the raw data (analysis channel) before it was hidden **/
	final BCsettings bcRaw = new BCsettings();
	
	/** text animation duration in ms **/
	long nTextMsgDuration = 5000;
	
	final MessageOverlayAnimator msgAnim = new MessageOverlayAnimator(nTextMsgDuration);

	public OCVisDebug(final BigTrace<?> bt)
	{
		this.bt = bt;
	}

	/** creates the step cones and lines (hidden until used) **/
	void init()
	{
		for(int i = 0; i < N_POLYLINES; i++)
		{
			final VisLineAndPoints line = new VisLineAndPoints();
			line.setThickness(fLineThickness);
			polylines.add(line);
			bPolylineVisible[i] = false;
		}
		polylines.get(POLY_BRIDGE_SEARCH).setLineColor(colorBridgeSearch);
		polylines.get(POLY_BRIDGE_SEARCH).setPointColor(colorBridgeSearch);
		polylines.get(POLY_BRIDGE_JUMP).setLineColor(colorBridgeJump);
		polylines.get(POLY_BRIDGE_JUMP).setPointColor(colorBridgeJump);
		polylines.get(POLY_BRANCH_HEADING).setLineColor(colorBranchHeading);
		polylines.get(POLY_BRANCH_HEADING).setPointColor(colorBranchHeading);
		polylines.get(POLY_BRANCH_TARGET).setLineColor(colorBranchTarget);
		polylines.get(POLY_BRANCH_TARGET).setPointColor(colorBranchTarget);
		polylines.get(POLY_BRANCH_PATH).setLineColor(colorBranchPath);
		polylines.get(POLY_BRANCH_PATH).setPointColor(colorBranchPath);
		for(int i = 0; i < N_BRANCH_ALT; i++)
		{
			polylines.get(POLY_BRANCH_ALT_FIRST + i).setLineColor(colorBranchAlt);
			polylines.get(POLY_BRANCH_ALT_FIRST + i).setPointColor(colorBranchAlt);
		}
		for(int i = 0; i < N_CONES; i++)
		{
			final VisCone cone = new VisCone(bt.btData);
			cone.surfaceRender = nConeSurfaceRender;
			cone.bVisible = false;
			cones.add(cone);
		}
		cones.get(CONE_LAST).setColor(colorLast);
		cones.get(CONE_HISTORY).setColor(colorHistory);
//		cones.get(CONE_BRANCH_BEND).setColor(colorBendCone);
		for(int i = 0; i < N_BEND_PATHS; i++)
		{
			polylines.get(POLY_BEND_FIRST + i).setLineColor(colorBendCone);
			polylines.get(POLY_BEND_FIRST + i).setPointColor(colorBendCone);
		}
		for(int i = 0; i < N_POLYGONS; i++)
		{
			final VisPolygonFlat polygon = new VisPolygonFlat(bt.btData);
			polygon.setRenderType(nSectionRenderType);
			polygon.setThickness(fSectionThickness);
			polygon.setColor(colorBranchSection);
			polygons.add(polygon);
			bPolygonVisible[i] = false;
		}
		for(int i = 0; i < N_POINTS; i++)
		{
			final VisPointsScaled pts = new VisPointsScaled();
			pts.bLastSquared = false;
			pts.setSize(fBranchPointSize);
			pts.setRenderType(Roi3D.WIRE);
			points.add(pts);
			bPointsVisible[i] = false;
		}
		//candidates: filled disks, rejected maxima: rings
		points.get(POINTS_BRANCH_CANDIDATES).setColor(colorBranchCandidates);
		points.get(POINTS_BRANCH_CANDIDATES).setRenderType(Roi3D.SURFACE);
		points.get(POINTS_BRANCH_REJECTED).setColor(colorBranchRejected);
		points.get(POINTS_COAST_END).setColor(colorCoastEnd);
		points.get(POINTS_COAST_END).setRenderType(Roi3D.SURFACE);
		
		
		for(int i = 0; i < bJLineVisible.length; i++)
		{
			final VisLineAndPoints line = new VisLineAndPoints();
			line.setThickness(fLineThickness);
			jLines.add(line);
		}
		for(int i = 0; i < bJPointsVisible.length; i++)
		{
			final VisPointsScaled pts = new VisPointsScaled();
			pts.bLastSquared = false;
			pts.setSize(fJPointSize);
			pts.setRenderType(Roi3D.SURFACE);
			jPoints.add(pts);
		}
		jPoints.get(JP_ENTRY).setColor(colorJHeading);
		jPoints.get(JP_SEP).setColor(colorJStretch);
		jPoints.get(JP_SEP).setRenderType(Roi3D.WIRE);
		jPoints.get(JP_MASK).setColor(colorJMask);
		jPoints.get(JP_MASK).setSize(0.5f * fJPointSize);
		bt.bvvViewer.addOverlayAnimator(msgAnim);
		initialized = true;
	}

	/** hides the step cones and lines (start of a new tracing) **/
	public synchronized void clear()
	{
		for(final VisCone cone : cones)
		{
			cone.bVisible = false;
		}
		hidePolylines();
		for(int i = 0; i < bPolygonVisible.length; i++)
		{
			bPolygonVisible[i] = false;
		}
		for(int i = 0; i < bPointsVisible.length; i++)
		{
			bPointsVisible[i] = false;
		}
		bBridgeJustShown = false;
		hideJunction();
	}
	
	/** hides the junction display **/
	synchronized void hideJunction()
	{
		for(int i = 0; i < bJLineVisible.length; i++)
			bJLineVisible[i] = false;
		for(int i = 0; i < bJPointsVisible.length; i++)
			bJPointsVisible[i] = false;
	}

	/** hides the junction display (start of a new trace) **/
	public void clearJunction()
	{
		hideJunction();
		bt.repaintBVV();
	}

	/**
	 * One decision of the junction resolver: shown in BVV (see the class description), a message in BVV, a description in the console
	 * (bJunctionConsole), then a pause (nJunctionDelayMs).
	 * @param dc the decision (positions physical)
	 * @param sLabel which junction, e.g. "direction 1, junction 2"
	 * @param voxelSize voxel size the physical positions are divided by
	 * @param sdPhys the tracing SD (xy), physical
	 */
	public void showJunction(final JunctionDecision dc, final String sLabel, final double [] voxelSize, final double sdPhys)
	{
		final double [] lo = new double[3], hi = new double[3];
		synchronized(this)
		{
			if(!initialized)
			{
				init();
			}
			hideJunction();
			//entry and heading
			final double [] head = new double[3];
			for(int d = 0; d < 3; d++)
				head[d] = dc.p0[d] + dJHeadingSD * sdPhys * dc.t0[d];
			setJLine(JL_HEADING, colorJHeading, toVoxel(dc.p0, voxelSize), toVoxel(head, voxelSize));
			setJPoints(JP_ENTRY, single(toVoxel(dc.p0, voxelSize)));
			//stretch and separation point
			final ArrayList<double[]> st = new ArrayList<>();
			for(final double [] q : dc.stretch)
				st.add(toVoxel(q, voxelSize));
			if(st.size() < 2 && dc.pS != null)
				st.add(toVoxel(dc.pS, voxelSize));
			setJLine(JL_STRETCH, colorJStretch, st);
			if(dc.pS != null)
				setJPoints(JP_SEP, single(toVoxel(dc.pS, voxelSize)));
			//bounding box of the junction (zoom)
			for(int d = 0; d < 3; d++)
			{
				lo[d] = Double.POSITIVE_INFINITY;
				hi[d] = Double.NEGATIVE_INFINITY;
			}
			for(final double [] q : st)
				grow(lo, hi, q);
			//arms
			for(int k = 0; k < dc.arms.size() && k < N_JUNCTION_ARMS; k++)
			{
				final double [] a = dc.arms.get(k);
				final double [] a1 = new double[3], a2 = new double[3];
				for(int d = 0; d < 3; d++)
				{
					a1[d] = a[d] - dJArmSD * sdPhys * a[3 + d];
					a2[d] = a[d] + dJArmSD * sdPhys * a[3 + d];
				}
				final Color c = k == dc.arm ? colorJArmTaken : k == dc.stepperArm ? colorJArmStepper : colorJArmOther;
				setJLine(JL_ARM_FIRST + k, c, toVoxel(a1, voxelSize), toVoxel(a2, voxelSize));
				grow(lo, hi, toVoxel(a, voxelSize));
			}
			//the join
			if(dc.kind == JunctionDecision.Kind.ARM || dc.kind == JunctionDecision.Kind.BRIDGE)
			{
				final ArrayList<double[]> jn = new ArrayList<>();
				jn.add(toVoxel(dc.p0, voxelSize));
				if(dc.path != null)
					for(final double [] q : dc.path)
						jn.add(toVoxel(q, voxelSize));
				else if(dc.target != null)
					jn.add(toVoxel(dc.target, voxelSize));
				setJLine(JL_JOIN, colorJJoin, jn);
			}
			//masked paths
			if(dc.mask != null && !dc.mask.isEmpty())
			{
				final ArrayList<double[]> mk = new ArrayList<>();
				for(final double [] q : dc.mask)
					mk.add(toVoxel(q, voxelSize));
				setJPoints(JP_MASK, mk);
			}
		}
		if(bJunctionConsole)
			System.out.println(describeJunction(dc, sLabel, voxelSize, sdPhys));
		showMessage(sLabel + ": " + summary(dc));
		bt.repaintBVV();
		if(bJunctionZoom && bt.bvvViewer != null && lo[0] <= hi[0])
		{
			final long [] min = new long[3], max = new long[3];
			for(int d = 0; d < 3; d++)
			{
				final double pad = 2.0 * sdPhys / voxelSize[d];
				min[d] = (long) Math.floor(lo[d] - pad);
				max[d] = (long) Math.ceil(hi[d] + pad);
			}
			bt.bvvViewer.setTransformAnimator(bt.getCenteredViewAnim(new net.imglib2.FinalInterval(min, max), bt.btData.dZoomBoxScreenFraction));
		}
		sleep(nJunctionDelayMs);
	}

	/** the decision in one line, for the BVV message **/
	static String summary(final JunctionDecision dc)
	{
		final StringBuilder sb = new StringBuilder();
		sb.append(dc.kind == JunctionDecision.Kind.STOP ? "STOP (unresolved)" : dc.kind.toString());
		sb.append(", ").append(dc.why);
		if(!Double.isInfinite(dc.margin))
			sb.append(String.format(java.util.Locale.US, ", margin %.1f\u00B0", dc.margin));
		if(dc.trusted)
			sb.append(" (stepper kept)");
		sb.append(", ").append(dc.arms.size()).append(dc.arms.size() == 1 ? " arm" : " arms");
		if(!dc.alone.isEmpty())
			sb.append(", alone ").append(dc.alone);
		return sb.toString();
	}

	/** the decision in full, for the console: positions in voxels, distances in SDs (tracing sigma, xy) **/
	public static String describeJunction(final JunctionDecision dc, final String sLabel, final double [] voxelSize, final double sdPhys)
	{
		final java.util.Locale L = java.util.Locale.US;
		final StringBuilder sb = new StringBuilder();
		sb.append("One-click junction, ").append(sLabel).append(": ").append(summary(dc)).append('\n');
		sb.append(String.format(L, "  trigger %s at %.1f SDs of trace; entry %s, heading %s%s%n", dc.why, dc.arcTrig / sdPhys,
				fmt(toVoxel(dc.p0, voxelSize)), fmt(dc.t0), dc.iH != dc.iT ? " (taken " + (dc.iT - dc.iH) + " points back)" : ""));
		sb.append(String.format(L, "  separation point %s, stretch %.1f SDs%s%n", dc.pS == null ? "-" : fmt(toVoxel(dc.pS, voxelSize)),
				dc.arcFollow / sdPhys, dc.sepExtSD > 0 ? String.format(L, " (extended by %.1f SDs after a stepper stop)", dc.sepExtSD) : ""));
		for(int k = 0; k < dc.arms.size(); k++)
		{
			final double [] a = dc.arms.get(k);
			final StringBuilder tags = new StringBuilder();
			if(k == dc.arm)
				tags.append(" taken");
			if(k == dc.choice)
				tags.append(" paired with the entry");
			if(k == dc.stepperArm)
				tags.append(" stepper");
			if(dc.comp != null && k + 1 < dc.comp.length)
				tags.append(dc.comp[k + 1] >= 0 && dc.comp[k + 1] == dc.comp[0] ? " connected" : " not connected");
			sb.append(String.format(L, "  arm %d at %s, direction %s, saliency %.2f%s%n", k, fmt(toVoxel(a, voxelSize)),
					fmt(new double [] {a[3], a[4], a[5]}), a.length > 7 ? a[7] / Math.max(1e-12, dc.salRef) : Double.NaN, tags));
		}
		if(dc.arms.isEmpty())
			sb.append("  no arms\n");
		sb.append(String.format(L, "  entry paired with %s; margin %s%s%s%n", dc.choice >= 0 ? "arm " + dc.choice : "none (alone)",
				Double.isInfinite(dc.margin) ? "-" : String.format(L, "%.1f\u00B0", dc.margin), dc.ambiguous ? " (ambiguous)" : "",
				dc.trusted ? ", stepper's arm kept (near-tie)" : ""));
		if(dc.kind == JunctionDecision.Kind.MASKED)
			sb.append(String.format(L, "  masked paths: %d points; the stepper %s%n", dc.mask == null ? 0 : dc.mask.size(),
					dc.escaped ? "left the tube" : "stopped inside the tube"));
		if(dc.target != null)
			sb.append(String.format(L, "  continues at %s%s%n", fmt(toVoxel(dc.target, voxelSize)),
					dc.path != null ? ", along a path of " + dc.path.size() + " points" : ""));
		sb.append(String.format(L, "  %.0f ms", dc.ms));
		return sb.toString();
	}

	static double [] toVoxel(final double [] phys, final double [] voxelSize)
	{
		return new double [] {phys[0] / voxelSize[0], phys[1] / voxelSize[1], phys[2] / voxelSize[2]};
	}

	static String fmt(final double [] v)
	{
		return String.format(java.util.Locale.US, "(%.1f, %.1f, %.1f)", v[0], v[1], v[2]);
	}

	static ArrayList<double[]> single(final double [] p)
	{
		final ArrayList<double[]> out = new ArrayList<>();
		out.add(p);
		return out;
	}

	static void grow(final double [] lo, final double [] hi, final double [] p)
	{
		for(int d = 0; d < 3; d++)
		{
			lo[d] = Math.min(lo[d], p[d]);
			hi[d] = Math.max(hi[d], p[d]);
		}
	}

	void setJLine(final int nIndex, final Color c, final double [] p1, final double [] p2)
	{
		final ArrayList<double[]> pts = new ArrayList<>();
		pts.add(p1);
		pts.add(p2);
		setJLine(nIndex, c, pts);
	}

	void setJLine(final int nIndex, final Color c, final ArrayList<double[]> pts)
	{
		if(pts.size() < 2)
			return;
		final VisLineAndPoints line = jLines.get(nIndex);
		line.setLineColor(c);
		line.setPointColor(c);
		line.setVertices(toRealPoints(pts));
		bJLineVisible[nIndex] = true;
	}

	void setJPoints(final int nIndex, final ArrayList<double[]> pts)
	{
		jPoints.get(nIndex).setVertices(toRealPoints(pts));
		bJPointsVisible[nIndex] = true;
	}
	
	/** hides all polylines **/
	void hidePolylines()
	{
		for(int i = 0; i < bPolylineVisible.length; i++)
		{
			bPolylineVisible[i] = false;
		}
	}
	
	/** hides the gap bridging lines **/
	void hideBridgeLines()
	{
		bPolylineVisible[POLY_BRIDGE_SEARCH] = false;
		bPolylineVisible[POLY_BRIDGE_JUMP] = false;
	}
	
	/** hides the branch-first passage lines, cross-section and points **/
	synchronized void hideBranchLines()
	{
		bPolylineVisible[POLY_BRANCH_HEADING] = false;
		bPolylineVisible[POLY_BRANCH_TARGET] = false;
		bPolylineVisible[POLY_BRANCH_PATH] = false;
		bPolygonVisible[POLYGON_BRANCH_SECTION] = false;
		bPointsVisible[POINTS_BRANCH_CANDIDATES] = false;
		bPointsVisible[POINTS_BRANCH_REJECTED] = false;
		bPointsVisible[POINTS_COAST_END] = false;
		for(int i = 0; i < N_BEND_PATHS; i++)
		{
			bPolylineVisible[POLY_BEND_FIRST + i] = false;
		}
		for(int i = 0; i < N_BRANCH_ALT; i++)
		{
			bPolylineVisible[POLY_BRANCH_ALT_FIRST + i] = false;
		}
	}
	
	/** true if a branch-first line (or cross-section, points) is shown **/
	synchronized boolean isBranchShown()
	{
		return bPolylineVisible[POLY_BRANCH_HEADING] || bPolylineVisible[POLY_BRANCH_TARGET] || bPolylineVisible[POLY_BRANCH_PATH]
				|| bPolygonVisible[POLYGON_BRANCH_SECTION] || bPointsVisible[POINTS_BRANCH_CANDIDATES] || bPointsVisible[POINTS_BRANCH_REJECTED]
				|| bPointsVisible[POINTS_COAST_END];
	}
	

	/**
	 * Branch-first junction passage plan, then pause (nBranchPlanDelayMs). All in voxel coordinates.
	 * @param entryVoxel current point (junction entry)
	 * @param headingEndVoxel end of the extrapolated heading (cross-section of the target or the last searched one)
	 * @param curveVoxel planned passage curve; null = no target found
	 * @param targetA target - 1 SD along its direction (null = no target)
	 * @param targetB target + 1 SD along its direction
	 * @param sectionVoxel outline of the searched region in the cross-section of the target 
	 * (or the last searched one); null = none
	 * @param candidatesVoxel candidates (possible branches) in that cross-section
	 * @param rejectedVoxel saliency maxima rejected there (saliency or orientation)
	 * @param altCurvesVoxel curves planned to the other (not chosen) candidates; may be null
	 * @param coastEndVoxel end point of the map coasting (refined passage); null = none
	 * @param boxVoxel the junction (hessian) box, zoomed in on if bBranchPlanZoom; may be null
	 */
	public void showBranchPlan(final double [] entryVoxel, final double [] headingEndVoxel, final ArrayList<double[]> curveVoxel,
			final double [] targetA, final double [] targetB, final ArrayList<double[]> sectionVoxel,
			final ArrayList<double[]> candidatesVoxel, final ArrayList<double[]> rejectedVoxel,
			final ArrayList<ArrayList<double[]>> altCurvesVoxel, final double [] coastEndVoxel, final Interval boxVoxel)
	{
		synchronized(this)
		{
			if(!initialized)
			{
				init();
			}
			setLine(POLY_BRANCH_HEADING, entryVoxel, headingEndVoxel);
			if(curveVoxel != null && targetA != null)
			{
				setLine(POLY_BRANCH_TARGET, targetA, targetB);
				polylines.get(POLY_BRANCH_PATH).setVertices(toRealPoints(curveVoxel));
				bPolylineVisible[POLY_BRANCH_PATH] = true;
			}
			else
			{
				bPolylineVisible[POLY_BRANCH_TARGET] = false;
				bPolylineVisible[POLY_BRANCH_PATH] = false;
			}
			//cross-section
			if(sectionVoxel != null && sectionVoxel.size() >= 3)
			{
				final VisPolygonFlat polygon = polygons.get(POLYGON_BRANCH_SECTION);
				polygon.setRenderType(nSectionRenderType);
				polygon.setVertices(toRealPoints(sectionVoxel));
				bPolygonVisible[POLYGON_BRANCH_SECTION] = true;
			}
			else
			{
				bPolygonVisible[POLYGON_BRANCH_SECTION] = false;
			}
			setPoints(POINTS_BRANCH_CANDIDATES, candidatesVoxel);
			setPoints(POINTS_BRANCH_REJECTED, rejectedVoxel);
			//curves to the other candidates
			for(int i = 0; i < N_BRANCH_ALT; i++)
			{
				final int nInd = POLY_BRANCH_ALT_FIRST + i;
				if(altCurvesVoxel != null && i < altCurvesVoxel.size() && altCurvesVoxel.get(i).size() >= 2)
				{
					polylines.get(nInd).setVertices(toRealPoints(altCurvesVoxel.get(i)));
					bPolylineVisible[nInd] = true;
				}
				else
				{
					bPolylineVisible[nInd] = false;
				}
			}
			//end of the map coasting
			final ArrayList<double[]> coastEnd = new ArrayList<>();
			if(coastEndVoxel != null)
			{
				coastEnd.add(coastEndVoxel);
			}
			setPoints(POINTS_COAST_END, coastEnd);
			//kept for the step of the junction (as the map)
			bMapJustShown = true;
		}
		bt.repaintBVV();
		//zoom in on the junction box (as "zoom in to click")
		if(bBranchPlanZoom && boxVoxel != null && bt.bvvViewer != null)
		{
			bt.bvvViewer.setTransformAnimator(bt.getCenteredViewAnim(boxVoxel, bt.btData.dZoomBoxScreenFraction));
		}
		sleep(nBranchPlanDelayMs);
	}
	
	/** point set nIndex: the points (voxel coordinates), visible if there are any **/
	void setPoints(final int nIndex, final ArrayList<double[]> pointsVoxel)
	{
		if(pointsVoxel == null || pointsVoxel.isEmpty())
		{
			bPointsVisible[nIndex] = false;
			return;
		}
		points.get(nIndex).setVertices(toRealPoints(pointsVoxel));
		bPointsVisible[nIndex] = true;
	}
	
	/** double [] positions to RealPoints **/
	static ArrayList<RealPoint> toRealPoints(final ArrayList<double[]> in)
	{
		final ArrayList<RealPoint> out = new ArrayList<>();
		for(final double [] p : in)
		{
			out.add(new RealPoint(p));
		}
		return out;
	}
	
	/**
	 * Gap bridging: search direction and the jump (if found), message in BVV, pause.
	 * @param startVoxel current point (where the gap starts), voxel coordinates
	 * @param searchEndVoxel end of the search along the heading (search reach), voxel coordinates
	 * @param landingVoxel landing point, voxel coordinates; null = gap not bridged
	 */
	public void showGapBridge(final double [] startVoxel, final double [] searchEndVoxel, final double [] landingVoxel)
	{
		synchronized(this)
		{
			if(!initialized)
			{
				init();
			}
			setLine(POLY_BRIDGE_SEARCH, startVoxel, searchEndVoxel);
			if(landingVoxel != null)
			{
				setLine(POLY_BRIDGE_JUMP, startVoxel, landingVoxel);
			}
			else
			{
				bPolylineVisible[POLY_BRIDGE_JUMP] = false;
			}
			bBridgeJustShown = true;
		}
		showMessage(landingVoxel != null ? "gap bridged" : "gap not bridged");
		bt.repaintBVV();
		sleep(nGapBridgeDelayMs);
	}
	
	/** polyline nIndex: a segment between two points (voxel coordinates), made visible **/
	void setLine(final int nIndex, final double [] p1, final double [] p2)
	{
		final ArrayList<RealPoint> points = new ArrayList<>();
		points.add(new RealPoint(p1));
		points.add(new RealPoint(p2));
		polylines.get(nIndex).setVertices(points);
		bPolylineVisible[nIndex] = true;
	}

	/**
	 * Cones for one tracing step.
	 * @param posVoxel new point, voxel coordinates
	 * @param lastDirPhys last direction, physical space, unit
	 * @param dAngleThreshold directionality constrain (cosine)
	 * @param memDirPhys history (momentum) direction, physical space, unit; null = history is off
	 * @param dScorePowStep power of the step direction score (4 * stiffness)
	 * @param sigmaTrace tracing SDs, voxels
	 */
	public synchronized void showStep(final double [] posVoxel, final double [] lastDirPhys, final double dAngleThreshold,
			final double [] memDirPhys, final double dScorePowStep, final double [] sigmaTrace)
	{
		if(!initialized)
		{
			init();
		}
		final double [] posPhys = new double[3];
		double dMaxSD = 0;
		for(int d = 0; d < 3; d++)
		{
			posPhys[d] = posVoxel[d] * bt.btData.globCal[d];
			dMaxSD = Math.max(dMaxSD, sigmaTrace[d] * bt.btData.globCal[d]);
		}
		final double dLength = dConeLengthSD * dMaxSD;
		
		//gap bridging lines: kept for the step of the bridge, hidden after
		if(bBridgeJustShown)
		{
			bBridgeJustShown = false;
		}
		else
		{
			hideBridgeLines();
		}

		//last direction: directionality constrain
		final double dHalfLast = Math.acos(Math.min(1.0, Math.max(0.0, dAngleThreshold)));
		updateCone(CONE_LAST, posPhys, lastDirPhys, dLength, dHalfLast, colorLast);

		//history direction: angle where cos^p = 1/2
		if(memDirPhys != null && dScorePowStep > 0)
		{
			final double dHalfHistory = Math.acos(Math.pow(0.5, 1.0 / dScorePowStep));
			updateCone(CONE_HISTORY, posPhys, memDirPhys, dLength, dHalfHistory, colorHistory);
		}
		else
		{
			cones.get(CONE_HISTORY).bVisible = false;
		}
	}

	/** updates cone nIndex: apex at posPhys, axis along dirPhys (unit) of length dLength,
	 * half opening angle dHalfAngle (radians) **/
	void updateCone(final int nIndex, final double [] posPhys, final double [] dirPhys, final double dLength, final double dHalfAngle, final Color color)
	{
		final double [] axis = new double[3];
		for(int d = 0; d < 3; d++)
		{
			axis[d] = dirPhys[d] * dLength;
		}
		final VisCone cone = cones.get(nIndex);
		cone.setColor(color);
		//VisCone takes the full opening angle
		cone.setVertices(axis, posPhys, 2.0 * dHalfAngle);
		cone.bVisible = true;
	}

	/** Shows the junction map (full resolution voxel coordinates, 0-255) in BVV, 
	 * replacing the previous one. The first time the raw data (analysis channel) is hidden **/
	public void showJunctionMap(final RandomAccessibleInterval<UnsignedByteType> map)
	{
		showJunctionMap(map, "junction map");
	}
	
	/** as showJunctionMap(map), with the name of the BVV source **/
	public void showJunctionMap(final RandomAccessibleInterval<UnsignedByteType> map, final String sName)
	{
		runOnEDT(() -> 
		{
			if(bvvMap != null)
			{
				bcMap.storeBC(bvvMap);
				bvvMap.removeFromBdv();
			}
			else
			{
				final BvvStackSource<?> raw = getRawSource();
				if(raw != null)
				{
					bcRaw.storeBC(raw);
					raw.setDisplayRange(0.0, 0.0);
					raw.setAlphaRange(0.0, 0.0);
				}
			}
			final BvvStackSource<UnsignedByteType> src = BvvFunctions.show(map, sName, Bvv.options().addTo(bt.bvvHandle));
			src.setRenderType(bt.btData.nRenderMethod);
			src.setLUT( "Fire" );
			src.setDisplayRangeBounds(0, 255);
			src.setAlphaRangeBounds(0, 255);
			if(bcMap.bInit)
			{
				bcMap.setBC(src);
			}
			else
			{
				src.setDisplayRange(0.0, 255.0);
				src.setAlphaRange(0.0, 255.0);
			}
			bvvMap = src;
		});
		bMapJustShown = true;
		bt.repaintBVV();
		sleep(nJunctionMapDelayMs);
	}
	
	/** message in the BVV window (e.g. "passage rejected") **/
	public void showMessage(final String sMessage)
	{
		if(bt.bvvViewer != null)
		{

			msgAnim.add( sMessage );

			//bt.bvvViewer.addOverlayAnimator( new ColorTextOverlayAnimator( "No data loaded", 5000, TextPosition.CENTER, BVBSettings.canvasOverlayColor )  );
			//bt.bvvViewer.showMessage(sMessage);
		}
	}
	
	/** called every tracing step with junction handling: during a passage the map stays,
	 * after it (or one step after a junction without passage) it is removed **/
	public void junctionMapStep(final boolean bInPassage)
	{
		if(bvvMap == null && !isBranchShown())
			return;
		if(bInPassage || bMapJustShown)
		{
			bMapJustShown = false;
			return;
		}
		hideJunctionMap();
	}
	
	/** removes the junction map from BVV and restores the raw data (and the branch-first lines) **/
	public void hideJunctionMap()
	{
		bMapJustShown = false;
		hideBranchLines();
		runOnEDT(() ->
		{
			if(bvvMap == null)
				return;
			bcMap.storeBC(bvvMap);
			bvvMap.removeFromBdv();
			bvvMap = null;
			final BvvStackSource<?> raw = getRawSource();
			if(raw != null)
			{
				bcRaw.setBC(raw);
			}
		});
		bt.repaintBVV();
	}
	
	/** BVV source of the analysis (traced) channel **/
	BvvStackSource<?> getRawSource()
	{
		final int nCh = bt.btData.nChAnalysis;
		if(nCh < 0 || nCh >= bt.bvv_sources.size())
			return null;
		return bt.bvv_sources.get(nCh);
	}
	
	/** runs r on the event dispatch thread and waits for it **/
	static void runOnEDT(final Runnable r)
	{
		if(SwingUtilities.isEventDispatchThread())
		{
			r.run();
			return;
		}
		try
		{
			SwingUtilities.invokeAndWait(r);
		}
		catch ( InterruptedException e )
		{
			Thread.currentThread().interrupt();
		}
		catch ( InvocationTargetException e )
		{
			e.printStackTrace();
		}
	}

	/** pause of the tracing thread after a step (nStepDelayMs) **/
	public void stepDelay()
	{
		sleep(nStepDelayMs);
	}
	
	/** pause of the calling (tracing) thread, nothing if nMs is 0 **/
	static void sleep(final int nMs)
	{
		if(nMs > 0)
		{
			try
			{
				Thread.sleep(nMs);
			}
			catch ( InterruptedException ignore )
			{
			}
		}
	}

	public synchronized void draw(final GL3 gl, final Matrix4fc pvm,  Matrix4fc vm, final int [] screen_size, final boolean bWeightedOIT)
	{
		for(final VisCone cone : cones)
		{
			if(cone.isTransparent() == bWeightedOIT)
			{
				cone.draw( gl, pvm, vm, bt.btData, bWeightedOIT );
			}
		}
		

		if(!bWeightedOIT)
		{
			for(int i = 0; i < polygons.size(); i++)
			{
				if(i >= bPolygonVisible.length || bPolygonVisible[i])
				{
					polygons.get(i).draw( gl, pvm, bt.btData, bWeightedOIT );
				}
			}
			
			for(int i = 0; i < points.size(); i++)
			{
				if(i >= bPointsVisible.length || bPointsVisible[i])
				{
					points.get(i).draw( gl, pvm, screen_size, bt.btData, bWeightedOIT );
				}
			}
			
			for(int i = 0; i < polylines.size(); i++)
			{
				if(i >= bPolylineVisible.length || bPolylineVisible[i])
				{
					polylines.get(i).draw( gl, pvm, screen_size, bt.btData, bWeightedOIT );
				}
			}
			for(int i = 0; i < jPoints.size(); i++)
			{
				if(bJPointsVisible[i])
				{
					jPoints.get(i).draw( gl, pvm, screen_size, bt.btData, bWeightedOIT );
				}
			}
			for(int i = 0; i < jLines.size(); i++)
			{
				if(bJLineVisible[i])
				{
					jLines.get(i).draw( gl, pvm, screen_size, bt.btData, bWeightedOIT );
				}
			}
		}
	}
}
