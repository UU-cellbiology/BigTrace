package bigtrace.oneclick;

import com.jogamp.opengl.GL3;

import java.awt.Color;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import org.joml.Matrix4fc;

import bdv.viewer.animate.MessageOverlayAnimator;
import bigtrace.BigTrace;
import bigtrace.gui.BCsettings;
import bigtrace.rois.Roi3D;
import bigtrace.scene.VisLineAndPoints;
import bigtrace.scene.VisPointsScaled;
import bvvpg.vistools.Bvv;
import bvvpg.vistools.BvvFunctions;
import bvvpg.vistools.BvvStackSource;
import net.imglib2.RealPoint;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.img.basictypeaccess.array.ByteArray;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.view.Views;
import bigtrace.junctions.JunctionDecision;

/** Debug view of one-click tracing (BigTrace.bOCVisDebugEnabled): the decisions of the junction resolver (OneClickCore.bResolve),
 * shown during live tracing (OneClickTrace.showJunctions).
 * At every decision (showJunction): the entry (white point) with its heading (white line), the stretch from the entry to the separation
 * point (blue line, separation point a blue ring), the arms found on the tube (segments of +-1 SD along their direction: taken green,
 * the stepper's yellow, others grey), the join to the arm taken (magenta) and the masked paths (MASKED, orange points); a message in
 * BVV and a description in the console (describeJunction), then a pause (nJunctionDelayMs).
 * The field the resolver computed over the junction (nJunctionField) is shown as a BVV source, as the semi-auto trace box: inside the
 * tube only (JF_TUBE, the voxels within R_TUBE + TUBE_TOL SDs of the stretch; the arms lie on its surface) the line measure the
 * connectivity thresholds (Sato with the user preset; the saliency without connectivity), 255 = dJFieldMaxRef x its reference (so the
 * connectivity's threshold CONNECT_FRAC 0.2 is at 26); over the whole box (JF_BOX) the saliency, 255 = dJFieldMaxRef x the trace's
 * saliency reference (salRef). The raw data (analysis channel) is hidden while it is shown if the semi-auto trace box hides it
 * (BigTraceData.nTraceBoxView 1).
 * The field is shown with the Fire LUT, display range 0-150 at first (then as the user left it), and stays until the next decision or
 * the end of the trace (endTrace); the lines and points stay until the next decision or the next trace (clearJunction). Switching the
 * debug view off removes all.
 * Updates come from the tracing thread, drawing from the render thread: both are synchronized.
 * BVV sources are added/removed on the event dispatch thread. **/
public class OCVisDebug
{
	final BigTrace<?> bt;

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
	/** thickness of the lines **/
	public float fLineThickness = 3.0f;
	/** pause when a junction decision is shown (ms); 0 = no pause **/
	public int nJunctionDelayMs = 1500;
	/** instead of the pause, wait at every junction decision until the user presses the continue key ("A", BigTraceActions;
	 * continueJunction), the debug view is turned off or the trace is cancelled (prefs BigTrace.bOCDebugWaitKey) **/
	public boolean bJunctionWaitKey = ij.Prefs.get("BigTrace.bOCDebugWaitKey", false);
	/** the tracing thread waits at a junction (bJunctionWaitKey) **/
	private volatile boolean bWaitingKey = false;
	private boolean bContinueKey = false;
	private final Object keyLock = new Object();
	/** zoom in on the junction (stretch and arms) when a decision is shown **/
	public boolean bJunctionZoom = true;
	/** print every decision to the console **/
	public boolean bJunctionConsole = true;

	/** the junction field shown: none, the whole box, inside the tube only **/
	public static final int JF_OFF = 0, JF_BOX = 1, JF_TUBE = 2;
	/** which junction field is shown (read when a trace starts) **/
	public int nJunctionField = JF_TUBE;
	/** the value shown as 255, in units of the measure's reference (the tube: the connectivity's measure, the box: salRef) **/
	public double dJFieldMaxRef = 2.0;

	/** junction field source in BVV, null if not shown (changed on the event dispatch thread) **/
	volatile BvvStackSource<UnsignedByteType> bvvField = null;
	/** brightness/alpha of the junction field, kept between junctions **/
	final BCsettings bcField = new BCsettings();
	/** brightness/alpha of the raw data (analysis channel) before it was hidden **/
	final BCsettings bcRaw = new BCsettings();
	/** the raw data was hidden when the field was shown **/
	boolean bRawHidden = false;

	boolean initialized = false;

	/** text animation duration in ms **/
	long nTextMsgDuration = 5000;

	final MessageOverlayAnimator msgAnim = new MessageOverlayAnimator(nTextMsgDuration);

	public OCVisDebug(final BigTrace<?> bt)
	{
		this.bt = bt;
	}

	/** creates the lines and points (hidden until used) **/
	void init()
	{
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

	/** hides the junction lines and points **/
	synchronized void hideJunction()
	{
		for(int i = 0; i < bJLineVisible.length; i++)
			bJLineVisible[i] = false;
		for(int i = 0; i < bJPointsVisible.length; i++)
			bJPointsVisible[i] = false;
	}

	/** hides the junction display and removes the field (start of a new trace, debug view off) **/
	public void clearJunction()
	{
		hideJunction();
		hideField();
		bt.repaintBVV();
	}

	/**
	 * One decision of the junction resolver: shown in BVV with its field (see the class description), a message in BVV, a description
	 * in the console (bJunctionConsole), then a pause (nJunctionDelayMs) or, with bJunctionWaitKey, a wait for the continue key.
	 * @param dc the decision (positions physical)
	 * @param sLabel which junction, e.g. "junction 12 (direction 2, 1)" (OneClickTrace.label)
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
		//the field over the junction
		if(nJunctionField != JF_OFF)
		{
			final ArrayImg<UnsignedByteType, ByteArray> img = fieldImage(dc, nJunctionField == JF_TUBE, dJFieldMaxRef);
			if(img != null)
			{
				if(bJunctionConsole)
					System.out.println(nJunctionField == JF_TUBE
							? String.format(java.util.Locale.US, "  shown: the tube, %s, 255 = %.1f x its reference%s", dc.fieldMeasureName,
									dJFieldMaxRef, Double.isNaN(dc.fieldConnectFrac) ? "" : String.format(java.util.Locale.US,
											", connectivity's threshold %.2f of it = %.0f", dc.fieldConnectFrac, 255 * dc.fieldConnectFrac / dJFieldMaxRef))
							: String.format(java.util.Locale.US, "  shown: the box, saliency, 255 = %.1f x the trace's saliency", dJFieldMaxRef));
				//released: the decisions of a trace are kept
				dc.fieldSal = null;
				dc.fieldMeasure = null;
				dc.fieldDist = null;
				final long [] minVoxel = new long[3];
				for(int d = 0; d < 3; d++)
					minVoxel[d] = dc.fieldMin[d] * dc.fieldDs[d];
				showField(img, minVoxel, nJunctionField == JF_TUBE ? "junction tube, " + dc.fieldMeasureName : "junction box, saliency");
			}
			else
				hideField();
		}
		showMessage(sLabel + ": " + summary(dc) + (bJunctionWaitKey ? " (press A to continue)" : ""));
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
		if(bJunctionWaitKey)
			waitForKey();
		else
			sleep(nJunctionDelayMs);
	}

	/** the continue key (BigTraceActions, "A"): the tracing thread waiting at a junction goes on **/
	public void continueJunction()
	{
		synchronized(keyLock)
		{
			bContinueKey = true;
			keyLock.notifyAll();
		}
	}

	/** whether the tracing thread waits at a junction for the continue key **/
	public boolean isWaitingKey()
	{
		return bWaitingKey;
	}

	/** waits (calling, tracing thread) until continueJunction, the debug view is turned off or the thread is interrupted **/
	void waitForKey()
	{
		synchronized(keyLock)
		{
			bContinueKey = false;
			bWaitingKey = true;
			try
			{
				while(!bContinueKey && bt.bOCVisDebugEnabled)
					keyLock.wait(200);
			}
			catch(InterruptedException e)
			{
				Thread.currentThread().interrupt();
			}
			finally
			{
				bWaitingKey = false;
			}
		}
	}

	/** the decision in one line, for the BVV message **/
	static String summary(final JunctionDecision dc)
	{
		final StringBuilder sb = new StringBuilder();
		sb.append(dc.kind == JunctionDecision.Kind.STOP ? (dc.border ? "STOP (border)" : "STOP (unresolved)") : dc.kind.toString());
		sb.append(", ").append(dc.why);
		if(!Double.isInfinite(dc.margin))
			sb.append(String.format(java.util.Locale.US, ", margin %.1f\u00B0", dc.margin));
		if(dc.pathTie)
			sb.append(" (path costs)");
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
					dc.escaped ? "left the tube" : dc.maskedStall ? "stalled inside the tube, resolved as a stall" : "stopped inside the tube"));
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

	/** the decision's field (JunctionDecision.fieldSal) as an image in input voxels, its first voxel at fieldMin x fieldDs: over the
	 * whole box the saliency, 255 = dMaxRef x salRef; or (bTube) inside the tube only the connectivity's measure (fieldMeasure),
	 * 255 = dMaxRef x its reference; null if the decision has none **/
	public static ArrayImg<UnsignedByteType, ByteArray> fieldImage(final JunctionDecision dc, final boolean bTube, final double dMaxRef)
	{
		if(dc.fieldSal == null)
			return null;
		final long [] dims = new long[3];
		for(int d = 0; d < 3; d++)
			dims[d] = dc.fieldDims[d] * dc.fieldDs[d];
		final ArrayImg<UnsignedByteType, ByteArray> img = ArrayImgs.unsignedBytes(dims);
		final byte [] out = img.update(null).getCurrentStorageArray();
		final float [] val = bTube ? dc.fieldMeasure : dc.fieldSal;
		final double ref = bTube ? dc.fieldMeasureRef : dc.salRef;
		final double scale = ref > 0 ? 255.0 / (dMaxRef * ref) : 0.0;
		final int gx = (int) dc.fieldDims[0], gy = (int) dc.fieldDims[1];
		final int nx = (int) dims[0], ny = (int) dims[1], nz = (int) dims[2];
		int i = 0;
		for(int z = 0; z < nz; z++)
			for(int y = 0; y < ny; y++)
				for(int x = 0; x < nx; x++, i++)
				{
					final int g = (int) ((z / dc.fieldDs[2] * gy + y / dc.fieldDs[1]) * gx + x / dc.fieldDs[0]);
					if(bTube && !(dc.fieldDist[g] <= dc.fieldTubeSD))
						continue;
					final double v = val[g] * scale;
					out[i] = (byte) (v >= 255 ? 255 : v > 0 ? (int) Math.round(v) : 0);
				}
		return img;
	}

	/** shows the field (input voxels, placed at minVoxel) in BVV, replacing the previous one; the raw data (analysis channel) is hidden
	 * if the semi-auto trace box hides it **/
	void showField(final ArrayImg<UnsignedByteType, ByteArray> img, final long [] minVoxel, final String sName)
	{
		runOnEDT(() ->
		{
			if(bvvField != null)
			{
				bcField.storeBC(bvvField);
				bvvField.removeFromBdv();
			}
			else if(bt.btData.nTraceBoxView == 1)
			{
				final BvvStackSource<?> raw = getRawSource();
				if(raw != null)
				{
					bcRaw.storeBC(raw);
					raw.setDisplayRange(0.0, 0.0);
					raw.setAlphaRange(0.0, 0.0);
					bRawHidden = true;
				}
			}
			final BvvStackSource<UnsignedByteType> src = BvvFunctions.show(Views.translate(img, minVoxel), sName, Bvv.options().addTo(bt.bvvHandle));
			src.setRenderType(bt.btData.nRenderMethod);
			src.setDisplayRangeBounds(0, 255);
			src.setAlphaRangeBounds(0, 255);
			//the LUT is not part of the stored settings
			src.setLUT( "Fire" );
			if(bcField.bInit)
				bcField.setBC(src);
			else
			{
				src.setDisplayRange(0.0, 150.0);
				src.setAlphaRange(0.0, 255.0);
			}
			bvvField = src;
		});
	}

	/** end of a trace (OneClickTrace.done): the field is removed and the raw data restored, the lines and points stay until the next
	 * trace **/
	public void endTrace()
	{
		hideField();
		bt.repaintBVV();
	}

	/** removes the field from BVV and restores the raw data **/
	void hideField()
	{
		if(bvvField == null)
			return;
		runOnEDT(() ->
		{
			if(bvvField == null)
				return;
			bcField.storeBC(bvvField);
			bvvField.removeFromBdv();
			bvvField = null;
			if(bRawHidden)
			{
				final BvvStackSource<?> raw = getRawSource();
				if(raw != null)
					bcRaw.setBC(raw);
				bRawHidden = false;
			}
		});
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

	/** message in the BVV window **/
	public void showMessage(final String sMessage)
	{
		if(bt.bvvViewer != null)
		{

			msgAnim.add( sMessage );

			//bt.bvvViewer.addOverlayAnimator( new ColorTextOverlayAnimator( "No data loaded", 5000, TextPosition.CENTER, BVBSettings.canvasOverlayColor )  );
			//bt.bvvViewer.showMessage(sMessage);
		}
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
		if(bWeightedOIT || !initialized)
			return;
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
