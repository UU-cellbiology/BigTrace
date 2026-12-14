package bigtrace.junctions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.imglib2.Interval;
import net.imglib2.util.LinAlgHelpers;

import bigtrace.oneclick.OneClickCore.Stop;
import bigtrace.linefield.MovingBoxLineField;
import bigtrace.oneclick.OneClickCore;

/** Stepping with junctions resolved (OneClickCore.bResolve): Steger's steps of the core, and when the trigger fires (after
 * dTriggerStartSD) or the trace stalls, a junction: the trace follows the merged ridge to the separation point and on until it
 * leaves the junction, the resolver (FilamentResolver) decides, and the trace keeps the stepper's points, continues on another arm or
 * a bridge (joined from the entry by a curve, or along the path through the tube with connectivity) or stops at the entry. The
 * points are returned one by one (step), so the caller sees one trace. **/
public class JunctionStepper < T extends net.imglib2.type.numeric.RealType< T > >
{
	final OneClickCore< T > core;
	/** the trace of the current direction (since begin) **/
	final DirectionTrace tr = new DirectionTrace();
	/** points of the trace returned by step already (the start counts) **/
	int nEmitted = 0;
	/** the trigger counts from this point of the trace on (the start, or the end of a junction) **/
	int iResume = 0;
	/** the end of the last join (arrive), -1: none **/
	int iJoinEnd = -1;
	/** the trigger is not used within this many SDs of iResume (OneClickCore.dTriggerStartSD, or dTriggerStartJoinSD after a join) **/
	double dHoldSD = 3.0;
	/** the direction ended at a junction **/
	boolean bJunctionStop = false;
	/** the stall at the current end was resolved already **/
	boolean bStallDone = false;
	/** the brightness reference at the last trigger (followToSeparation), for the diagnostics **/
	double refSep = Double.NaN;
	/** points still to be returned by step (input voxels) **/
	final ArrayDeque<double[]> out = new ArrayDeque<>();
	/** the trace has ended and its held points were moved to out (FilamentResolver.ENTRY_BACK_SD) **/
	boolean bEnded = false;

	public JunctionStepper(final OneClickCore< T > core_)
	{
		core = core_;
	}

	/** SD: the tracing sigma, physical, x **/
	double sd()
	{
		return core.sigma[0] * core.voxelSize[0];
	}

	/** a new direction from the core's current point **/
	public void begin()
	{
		tr.clear();
		core.decisions.clear();
		out.clear();
		record();
		nEmitted = 1;
		iResume = 0;
		iJoinEnd = -1;
		dHoldSD = core.dTriggerStartSD;
		bJunctionStop = false;
		bStallDone = false;
		bEnded = false;
		core.resolver.newDirection();
	}

	/** the next point of the trace (input voxels), or null (core.stopReason) **/
	public double [] step()
	{
		final double SD = sd();
		while (true)
		{
			if(!out.isEmpty())
				return out.poll();
			if(bJunctionStop || bEnded)
				return null;
			final double [] q = core.stepPlain();
			if(q == null)
			{
				final boolean bStall = core.stopReason == Stop.NO_LINE_POINT || core.stopReason == Stop.DIRECTION;
				if(bStall && tr.size() >= 2 && nearBorder(tr.grid.get(tr.last())))
				{
					core.stopReason = Stop.BORDER;
					bEnded = flushHeld();
					if(bEnded)
						continue;
					return null;
				}
				if(bStall && !bStallDone && tr.size() >= 2 && core.decisions.size() < core.nMaxJunctions)
				{
					bStallDone = true;
					junction(tr.last(), "stall");
					continue;
				}
				bEnded = flushHeld();
				if(bEnded)
					continue;
				return null;
			}
			bStallDone = false;
			final int i = tr.last();
			if(!tr.why.get(i).isEmpty() && tr.arc.get(i) - tr.arc.get(iResume) >= dHoldSD * SD
					&& core.decisions.size() < core.nMaxJunctions && !nearBorder(tr.grid.get(i)))
			{
				junction(i, tr.why.get(i));
				continue;
			}
			if(core.resolver.ENTRY_BACK_SD > 0 && !core.resolver.ENTRY_BACK_HEADING)
			{
				emitHeld();
				continue;
			}
			nEmitted = tr.size();
			return q;
		}
	}

	/** a junction at the trace point iTrig (the trigger fired there, or "stall": the trace ends there): follows the merged ridge to the
	 * separation point and on until the trace leaves the junction, then applies the resolver's decision (the points to return go to out) **/
	void junction(final int iTrig, final String why)
	{
		final long tJ = System.nanoTime();
		final boolean bStall = why.equals("stall");
		final Stop stallReason = core.stopReason;
		refSep = Double.NaN;
		final int iE = entry(iTrig, why);
		final boolean bHeadOnly = core.resolver.ENTRY_BACK_HEADING;
		final int iT = bHeadOnly ? iTrig : iE;
		int iS;
		Stop stepperStop = bStall ? core.stopReason : null;
		boolean bFollowStopped = false;
		if(bStall)
			iS = tr.last();
		else
		{
			final int [] sep = followToSeparation(iTrig, core.resolver.SEP_MAX_SD);
			iS = sep[0];
			if(sep[1] >= 0)
			{
				stepperStop = Stop.values()[sep[1]];
				bFollowStopped = true;
			}
			if(stepperStop == null)
				stepperStop = leaveJunction(iT, iS);
			bLimitHit = sep[2] > 0;
		}
		JunctionDecision dc = core.resolver.resolve(tr.phys, iTrig, iT, iS, why, bStall || bFollowStopped, iE);
		//SEP_EXTEND: inside a long merged stretch the arms at the limit do not tell the filaments apart; follow on and decide again
		for (int nExt = 1; !bStall && bLimitHit && stepperStop == null && nExt <= core.resolver.SEP_EXTEND
				&& dc.margin < core.resolver.SEP_EXTEND_DEG; nExt++)
		{
			final int [] sep = followToSeparation(iTrig, core.resolver.SEP_MAX_SD * (nExt + 1));
			iS = sep[0];
			if(sep[1] >= 0)
			{
				stepperStop = Stop.values()[sep[1]];
				bFollowStopped = true;
			}
			if(stepperStop == null)
				stepperStop = leaveJunction(iT, iS);
			bLimitHit = sep[2] > 0;
			dc = core.resolver.resolve(tr.phys, iTrig, iT, iS, why, bFollowStopped, iE);
			dc.sepExtended = nExt;
		}
		core.decisions.add(dc);
		if(core.bJoinDiag)
			separationSignals(dc, iTrig, iS);
		if(core.bBorderJunction && dc.pS != null && borderExit(dc.pS, dc.t0))
		{
			//junction at the border: stop at the first point of the stretch within the border band
			dc.kind = JunctionDecision.Kind.STOP;
			dc.border = true;
			int iB = iS;
			for (int i = iT + 1; i <= iS; i++)
				if(nearBorder(tr.grid.get(i)))
				{
					iB = i;
					break;
				}
			truncate(iB + 1);
			bJunctionStop = true;
			core.stopReason = Stop.BORDER;
		}
		else
		switch (dc.kind)
		{
			case KEEP:
				//the stepper's points stand; its stop too (the next step stops again, and the stall is resolved then)
				if(stepperStop != null)
					core.stopReason = stepperStop;
				else if(core.bKeepToShell)
				{
					//only up to the tube's shell, the trigger starts again there as after a join
					final int iShell = shellCrossing(iT, iS);
					if(iShell >= 0)
						truncate(iShell + 1);
				}
				resumeTrigger();
				if(stepperStop == null && core.bKeepToShell)
					dHoldSD = Double.isNaN(core.dTriggerStartJoinSD) ? core.dTriggerStartSD : core.dTriggerStartJoinSD;
				break;
			case STOP:
				truncate(iT + 1);
				bJunctionStop = true;
				core.stopReason = bStall ? stallReason : Stop.JUNCTION;
				break;
			case MASKED:
				truncate(iT + 1);
				maskedStepper(dc);
				break;
			case ARM:
			case BRIDGE:
				if(core.bJoinDiag)
					stepperToTarget(dc, iS, stepperStop);
				truncate(iT + 1);
				if(dc.path != null)
					joinPath(dc.path, dc.target, dc.targetDir);
				else
					join(dc.t0, dc.target, dc.targetDir);
				if(core.bJoinDiag)
					joinSaliency(dc, iT + 1);
				bStallDone = false;
				break;
		}
		for (int i = nEmitted; i < tr.size(); i++)
			out.add(core.field.toInput(tr.grid.get(i)));
		nEmitted = tr.size();
		dc.msStep = (System.nanoTime() - tJ) / 1e6 - dc.ms;
	}

	/** the entry: the trigger point, or with FilamentResolver.ENTRY_BACK_SD and mu1 among the signals that fired, the point that many
	 * SDs of trace before it, not before the last point returned or the point the trigger resumed from **/
	int entry(final int iTrig, final String why)
	{
		final double back = core.resolver.ENTRY_BACK_SD;
		final boolean bHead = core.resolver.ENTRY_BACK_HEADING;
		int iE = iTrig;
		final boolean bStallBack = bHead && core.resolver.ENTRY_BACK_STALL && why.equals("stall");
		if(back > 0 && (why.contains("mu1") || (core.resolver.ENTRY_BACK_B && why.equals("B")) || bStallBack))
		{
			//a stall's heading may go back over the points kept from the last decision (a KEEP's stepper points), not over a join's path
			final int iMin = bStallBack ? Math.max(0, iJoinEnd) : bHead ? iResume : Math.max(iResume, nEmitted - 1);
			while (iE > iMin && tr.arc.get(iTrig) - tr.arc.get(iE) < back * sd())
				iE--;
		}
		if(bHead && core.bHeadAfterJoin && iJoinEnd >= 0 && iJoinEnd < iTrig)
		{
			//the heading's chord (2 SDs back from iE) starts at or after the join's end
			final double aMin = tr.arc.get(iJoinEnd) + 2 * sd();
			while (iE < iTrig && tr.arc.get(iE) < aMin)
				iE++;
		}
		return iE;
	}

	/** with FilamentResolver.ENTRY_BACK_SD on: the points at least that far behind the last one go to out (the rest are held so that the
	 * entry can be moved back onto them) **/
	void emitHeld()
	{
		final double hold = core.resolver.ENTRY_BACK_SD * sd();
		final double aLast = tr.arc.get(tr.last());
		while (nEmitted < tr.size() && aLast - tr.arc.get(nEmitted) >= hold)
			out.add(core.field.toInput(tr.grid.get(nEmitted++)));
	}

	/** the held points, all of them, go to out (the trace has ended) **/
	boolean flushHeld()
	{
		if(nEmitted >= tr.size())
			return false;
		while (nEmitted < tr.size())
			out.add(core.field.toInput(tr.grid.get(nEmitted++)));
		return true;
	}

	/** the follow of the current junction was ended by its limit (SEP_MAX_SD) **/
	boolean bLimitHit = false;

	/** from the trigger point iTrig on (stepping on as needed), the separation point: the first point from which, for 2 SDs, mu1 and
	 * A are quiet and the corrected brightness is below B_MIN times its reference at the trigger; it ends at dMaxSD SDs of trace after
	 * the trigger (0: no limit) and, with SEP_NEXT_JUNCTION, at the next junction. Returns {the separation point, the ordinal of the
	 * stepper's stop if it stopped on the way (-1: it did not), 1 if the limit ended it (else 0)} **/
	int [] followToSeparation(final int iTrig, final double dMaxSD)
	{
		final double SD = sd();
		final FilamentTrigger trigger = core.trigger;
		//the brightness reference at the trigger: the trailing median there, else the median before it
		double refT = tr.sig.get(iTrig)[3];
		if(Double.isNaN(refT))
		{
			final ArrayList<Double> b = new ArrayList<>();
			for (int i = 0; i < iTrig; i++)
				if(!Double.isNaN(tr.sig.get(i)[2]))
					b.add(tr.sig.get(i)[2]);
			b.sort(null);
			refT = b.isEmpty() ? Double.NaN : b.get(b.size() / 2);
		}
		refSep = refT;
		int iS = -1;
		int nStop = -1;
		int k = iTrig + 1;
		int iq = -1;
		int nLimit = 0;
		final boolean bNext = core.resolver.SEP_NEXT_JUNCTION;
		final double gapNext = core.resolver.SEP_NEXT_GAP_SD * SD;
		double aEvent = tr.arc.get(iTrig);
		while (iS < 0)
		{
			//a quiet run from iq counts once the next point (quiet or not) is 2 SDs on (as ExitSearchBench.separation)
			for (; k < tr.size() && iS < 0; k++)
			{
				if(iq >= 0 && tr.arc.get(k) - tr.arc.get(iq) >= 2 * SD)
				{
					iS = iq;
					break;
				}
				//the follow limit (SEP_MAX_SD): the point reached, or the start of the quiet run under way
				if(dMaxSD > 0 && tr.arc.get(k) - tr.arc.get(iTrig) >= dMaxSD * SD)
				{
					iS = iq >= 0 ? iq : k;
					nLimit = 1;
					break;
				}
				final double [] g = tr.sig.get(k);
				//SEP_NEXT_JUNCTION: mu1 or A fires again after a gap without either, the next junction
				final boolean bEvent = g[0] < trigger.MU1_MAX || g[1] > trigger.A_MIN;
				if(bNext && bEvent && tr.arc.get(k) - aEvent >= gapNext)
				{
					iS = iq >= 0 ? iq : k - 1;
					break;
				}
				if(bEvent)
					aEvent = tr.arc.get(k);
				final boolean bQuiet = !(g[0] < trigger.MU1_MAX) && !(g[1] > trigger.A_MIN) && !(g[2] / refT > trigger.B_MIN);
				if(!bQuiet)
					iq = -1;
				else if(iq < 0)
					iq = k;
			}
			if(iS >= 0)
				break;
			if(core.stepPlain() == null)
			{
				nStop = core.stopReason.ordinal();
				iS = iq >= 0 ? iq : tr.last();
			}
		}
		return new int [] {iS, nStop, nLimit};
	}

	/** the stepper's own way out: it steps on until it is farther than R_TUBE + STEPPER_SD + 1 SDs from the stretch iT..iS; its stop
	 * if it stops first, else null **/
	Stop leaveJunction(final int iT, final int iS)
	{
		final FilamentResolver< T > r = core.resolver;
		int nExtra = 0;
		while (nExtra++ < 1000)
		{
			final double [] p = tr.phys.get(tr.last());
			double dMin = Double.POSITIVE_INFINITY;
			for (int i = iT; i <= iS; i++)
				dMin = Math.min(dMin, r.nd(p, tr.phys.get(i)));
			if(dMin > r.R_TUBE + r.STEPPER_SD + 1)
				break;
			if(core.stepPlain() == null)
				return core.stopReason;
		}
		return null;
	}

	/** the first trace point after iS farther than R_TUBE from the stretch iT..iS, or -1 **/
	int shellCrossing(final int iT, final int iS)
	{
		final FilamentResolver< T > r = core.resolver;
		for (int k = iS + 1; k < tr.size(); k++)
		{
			final double [] p = tr.phys.get(k);
			double dMin = Double.POSITIVE_INFINITY;
			for (int i = iT; i <= iS; i++)
				dMin = Math.min(dMin, r.nd(p, tr.phys.get(i)));
			if(dMin > r.R_TUBE)
				return k;
		}
		return -1;
	}

	/** MASKED: the stepper from the entry (the current point) with the line points within MASK_SD of the paired paths not used, until
	 * it stops (the end: a junction stop there) or is farther than R_TUBE + STEPPER_SD + 1 SDs from the stretch (it escaped: tracing
	 * goes on, the trigger starts again) **/
	void maskedStepper(final JunctionDecision dc)
	{
		final FilamentResolver< T > r = core.resolver;
		final List<double[]> mask = dc.mask;
		core.junctionMask = x -> {
			final double [] p = core.physOf(x);
			for (final double [] q : mask)
				if(r.nd(p, q) <= r.MASK_SD)
					return true;
			return false;
		};
		core.trigger.reset();
		core.observeTrigger();
		try
		{
			for (int n = 0; n < 5000; n++)
			{
				if(core.stepPlain() == null)
				{
					if(core.bMaskedStall && !dc.why.equals("stall") && tr.size() >= 2
							&& (core.stopReason == Stop.NO_LINE_POINT || core.stopReason == Stop.DIRECTION))
					{
						//the stop inside the tube becomes a stall junction (step(): the next plain step stalls again, unmasked)
						dc.maskedStall = true;
						core.junctionMask = null;
						resumeTrigger();
						bStallDone = false;
						return;
					}
					bJunctionStop = true;
					core.stopReason = Stop.JUNCTION;
					return;
				}
				final double [] p = tr.phys.get(tr.last());
				double dMin = Double.POSITIVE_INFINITY;
				for (final double [] s : dc.stretch)
					dMin = Math.min(dMin, r.nd(p, s));
				if(dMin > r.R_TUBE + r.STEPPER_SD + 1)
				{
					dc.escaped = true;
					break;
				}
			}
		}
		finally
		{
			core.junctionMask = null;
		}
		resumeTrigger();
		bStallDone = false;
	}

	/** the trigger starts again at the current point **/
	void resumeTrigger()
	{
		core.trigger.reset();
		core.observeTrigger();
		iResume = tr.last();
		dHoldSD = core.dTriggerStartSD;
	}

	/** removes the points from index i on from the trace (and the traced points); the last point left is the current one, with its
	 * line direction **/
	void truncate(final int i)
	{
		while (tr.size() > i)
		{
			core.traced.remove(tr.grid.get(tr.last()));
			tr.removeLast();
		}
		System.arraycopy(tr.grid.get(tr.last()), 0, core.pos, 0, 3);
		System.arraycopy(tr.dir.get(tr.last()), 0, core.dir, 0, 3);
	}

	/** joins the current point (heading t0) to target (physical) by a cubic Hermite curve that leaves along t0 and arrives along
	 * targetDir (tangents scaled by the chord length), sampled every smallest working voxel; tracing continues from target along
	 * targetDir **/
	void join(final double [] t0, final double [] target, final double [] targetDir)
	{
		final double [] p0 = tr.phys.get(tr.last());
		final double L = Math.sqrt(JunctionGeometry.d2(p0, target));
		final int nDense = Math.max(10, (int) Math.ceil(20 * L / core.dMinVox));
		double [] prev = p0;
		double acc = 0;
		for (int k = 1; k < nDense; k++)
		{
			final double s = (double) k / nDense;
			final double h00 = 2 * s * s * s - 3 * s * s + 1, h10 = s * s * s - 2 * s * s + s, h01 = -2 * s * s * s + 3 * s * s, h11 = s * s * s - s * s;
			final double [] x = new double[3];
			for (int d = 0; d < 3; d++)
				x[d] = h00 * p0[d] + h10 * L * t0[d] + h01 * target[d] + h11 * L * targetDir[d];
			acc += Math.sqrt(JunctionGeometry.d2(x, prev));
			prev = x;
			if(acc < core.dMinVox || Math.sqrt(JunctionGeometry.d2(x, target)) < 0.5 * core.dMinVox)
				continue;
			acc = 0;
			addJoinPoint(x);
		}
		arrive(target, targetDir);
	}

	/** joins the current point to target (physical) along path (physical points, the current one left out, ending near the target);
	 * tracing continues from target along targetDir **/
	void joinPath(final List<double[]> path, final double [] target, final double [] targetDir)
	{
		for (final double [] x : path)
			if(Math.sqrt(JunctionGeometry.d2(x, target)) >= 0.5 * core.dMinVox)
				addJoinPoint(x);
		arrive(target, targetDir);
	}

	/** a point of a joining curve (physical, clamped to the grid) is the current point, traced, without trigger signals **/
	void addJoinPoint(final double [] x)
	{
		final Interval g = core.field.gridInterval();
		final double [] gx = core.gridOf(x);
		for (int d = 0; d < 3; d++)
			gx[d] = Math.max(g.min(d), Math.min(g.max(d), gx[d]));
		System.arraycopy(gx, 0, core.pos, 0, 3);
		core.traced.add(core.pos);
		recordPlain();
	}

	/** the end of a join: target (physical) is the current point, heading targetDir; the trigger starts again there **/
	void arrive(final double [] target, final double [] targetDir)
	{
		System.arraycopy(core.gridOf(target), 0, core.pos, 0, 3);
		System.arraycopy(targetDir, 0, core.dir, 0, 3);
		LinAlgHelpers.normalize(core.dir);
		core.traced.add(core.pos);
		core.trigger.reset();
		core.observeTrigger();
		record();
		iResume = tr.last();
		iJoinEnd = iResume;
		dHoldSD = Double.isNaN(core.dTriggerStartJoinSD) ? core.dTriggerStartSD : core.dTriggerStartJoinSD;
	}

	/** the grid position x lies within dBorderSD SDs (PSF, per axis) of the border of the input (axes of one voxel do not count) **/
	boolean nearBorder(final double [] x)
	{
		return nearBorderInput(core.field.toInput(x));
	}

	/** the physical position x lies within dBorderSD SDs of a face of the input and the heading t points out through that face, within
	 * dBorderExitDeg of its outward normal **/
	boolean borderExit(final double [] x, final double [] t)
	{
		final double tn = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
		if(!(tn > 0))
			return false;
		final double c = Math.cos(Math.toRadians(core.dBorderExitDeg));
		for (int d = 0; d < Math.min(3, core.input.numDimensions()); d++)
		{
			if(core.input.dimension(d) <= 1)
				continue;
			final double p = x[d] / core.voxelSize[d], band = core.dBorderSD * core.sigma[d];
			if(p - core.input.min(d) <= band && -t[d] / tn >= c)
				return true;
			if(core.input.max(d) - p <= band && t[d] / tn >= c)
				return true;
		}
		return false;
	}

	/** as nearBorder, for a position in input voxels **/
	boolean nearBorderInput(final double [] p)
	{
		for (int d = 0; d < Math.min(3, core.input.numDimensions()); d++)
			if(core.input.dimension(d) > 1 && Math.min(p[d] - core.input.min(d), core.input.max(d) - p[d]) <= core.dBorderSD * core.sigma[d])
				return true;
		return false;
	}

	/** diagnostics (observe-only): per point of the direction's trace {x, y, z (physical), arc (physical), mu1, A, ic, icRef, fired
	 * (bits: 1 mu1, 2 A, 4 B)}; points joined along a path or a curve carry the signals recorded with them **/
	public java.util.List<double[]> signalRows()
	{
		final java.util.List<double[]> out = new java.util.ArrayList<>();
		for (int i = 0; i < tr.size(); i++)
		{
			final double [] p = tr.phys.get(i), s = tr.sig.get(i);
			final String w = tr.why.get(i);
			int f = 0;
			for (final String r : w.split("\\+"))
				f |= r.equals("mu1") ? 1 : r.equals("A") ? 2 : r.equals("B") ? 4 : 0;
			out.add(new double [] {p[0], p[1], p[2], tr.arc.get(i), s[0], s[1], s[2], s[3], f});
		}
		return out;
	}

	/** adds the current point and the trigger's signals to the trace **/
	public void record()
	{
		final FilamentTrigger t = core.trigger;
		tr.add(core.pos, core.physOf(core.pos), new double [] {t.mu1, t.A, t.ic, t.icRef}, t.fired ? t.reason : "", core.dir);
	}

	/** adds the current point without signals (a joining curve) **/
	void recordPlain()
	{
		tr.add(core.pos, core.physOf(core.pos), new double [] {Double.NaN, Double.NaN, Double.NaN, Double.NaN}, "", core.dir);
	}

	//------------------ diagnostics (OneClickCore.bJoinDiag), observe-only

	/** the signals from up to 20 points before the trigger to the last point followed (JunctionDecision.sepSig) **/
	void separationSignals(final JunctionDecision dc, final int iTrig, final int iS)
	{
		final double SD = sd();
		final double ref = refSep;
		for (int i = Math.max(0, iTrig - 20); i < tr.size(); i++)
		{
			final double [] g = tr.sig.get(i), p = tr.phys.get(i);
			if(i == iS)
				dc.sepRow = dc.sepSig.size();
			dc.sepSig.add(new double [] {(tr.arc.get(i) - tr.arc.get(iTrig)) / SD, g[0], g[1], g[2] / ref, p[0], p[1], p[2]});
		}
	}

	/** the stepper, which has left the junction or stalled, runs on until it is 3 SDs farther from the entry than the target, or
	 * stalls; its closest approach to the target from the separation point iS on. The points are removed again by the truncation that
	 * follows; the stop reason is kept **/
	void stepperToTarget(final JunctionDecision dc, final int iS, final Stop stepperStop)
	{
		final FilamentResolver< T > r = core.resolver;
		final Stop keep = core.stopReason;
		final double dLimit = r.nd(dc.p0, dc.target) + 3;
		boolean bStalled = stepperStop != null;
		for (int n = 0; !bStalled && n < 5000; n++)
		{
			if(r.nd(dc.p0, tr.phys.get(tr.last())) > dLimit)
				break;
			if(core.stepPlain() == null)
				bStalled = true;
		}
		double dMin = Double.POSITIVE_INFINITY;
		for (int i = iS; i < tr.size(); i++)
			dMin = Math.min(dMin, r.nd(tr.phys.get(i), dc.target));
		dc.stepReachSD = dMin;
		dc.stepArcSD = (tr.arc.get(tr.last()) - tr.arc.get(iS)) / sd();
		dc.stepStalled = bStalled;
		dc.stepEnd = tr.phys.get(tr.last()).clone();
		core.stopReason = keep;
	}

	/** the saliency along the joining curve (trace points from iFrom on), relative to the decision's reference, on a field computed
	 * once over the curve **/
	void joinSaliency(final JunctionDecision dc, final int iFrom)
	{
		final FilamentResolver< T > r = core.resolver;
		final double [] lo = new double[3], hi = new double[3];
		Arrays.fill(lo, Double.POSITIVE_INFINITY);
		Arrays.fill(hi, Double.NEGATIVE_INFINITY);
		for (int i = iFrom - 1; i < tr.size(); i++)
			for (int d = 0; d < 3; d++)
			{
				lo[d] = Math.min(lo[d], tr.phys.get(i)[d]);
				hi[d] = Math.max(hi[d], tr.phys.get(i)[d]);
			}
		final MovingBoxLineField< T > f = r.region(lo, hi, 1);
		if(f == null)
			return;
		double len = 0, dark = 0, run = 0, maxRun = 0, minS = Double.POSITIVE_INFINITY;
		dc.joinSal = new double[tr.size() - iFrom];
		for (int i = iFrom; i < tr.size(); i++)
		{
			final double s = f.saliencyAtVoxel(r.gridVoxel(tr.phys.get(i))) / dc.salRef;
			dc.joinPts.add(tr.phys.get(i).clone());
			dc.joinSal[i - iFrom] = s;
			final double ds = r.nd(tr.phys.get(i), tr.phys.get(i - 1));
			len += ds;
			minS = Math.min(minS, s);
			if(s < r.SAL_FRAC)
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
}
