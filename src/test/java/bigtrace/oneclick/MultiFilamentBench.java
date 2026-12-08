package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import bigtrace.oneclick.OneClickCore;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import bigtrace.oneclick.MultiFilamentCases.Probe;
import bigtrace.oneclick.MultiFilamentCases.Role;
import bigtrace.oneclick.SyntheticCase.Curve;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** Headless harness for one-click tracing among several filaments (OneClickCore as configured by the caller's defaults),
 * on the test set of MultiFilamentCases (M2-M6 of "Findings: Tracer multiple filaments", T1 single curves as controls).
 * <p>
 * Every probe is traced from its click towards its event (one direction) and scored by its role:
 * <ul>
 * <li>PASS: through (ends on its own filament within 5 PSF SDs of the far end), turned (ends on another filament),
 * stopped (ends on its own filament earlier), overshoot (reached the far end and ran on past it, off any filament, for at most
 * 2 SDs of arc, the tolerance of END; added 2026-12-07, before that scored off), off;</li>
 * <li>END: end (ends within 2 SDs of its own end), turned (ends on the other filament more than 2 SDs from the contact),
 * early (stops on its own filament more than 2 SDs before its end), off;</li>
 * <li>BRIDGE: crossed (ends on the continuation, more than 2 SDs past its start), stopped (ends at the gap: on the own path
 * or the start of the continuation), decoy (ends on another filament), off;</li>
 * <li>PARALLEL: own (at least 90% of the trace points on its own filament), midline (at least 50% between the two), mixed;</li>
 * <li>SINGLE: complete (at least 90% of the filament from the click to its end within 1 SD), incomplete.</li>
 * </ul>
 * "On a filament" = within 1.5 PSF SDs (distance scaled per axis). Also per trace: the arc length off the own filament(s)
 * (wrong trace, in SDs), the stop reason, the end position (END, SINGLE) and the run time.
 * <p>
 * Usage: MultiFilamentBench [-family crossing,contact,parallel,bundle,kiss,gap,single] [-data A,D2] [-snr 0,3] [-seeds 2]
 * [-puncta] [-trigger] [-quick] [-perclick] [-out dir]
 * -perclick: the input is set again before every probe, as one-click tracing does on every click (OneClickTrace.runTracing), so
 * the background estimate comes from the probe's own first box; without it, from the first probe of the image.
 * <ul>
 * <li>defaults: all families, A and D2, noise-free and SNR 3 (seeds 1, 2), continuous filaments;</li>
 * <li>-puncta: also every filament as puncta 3 PSF SDs apart;</li>
 * <li>-quick: A, noise-free only;</li>
 * <li>-trigger: computes the FilamentTrigger at every step and scores it (caught, lead, calls in traces.csv);</li>
 * <li>-out dir: writes traces.csv (one row per trace) and summary.txt.</li>
 * </ul> **/
public class MultiFilamentBench
{
	static final int MAX_STEPS = 3000;
	static final double ON = 1.5;
	static final double SD = MultiFilamentCases.SD;

	public static class Result
	{
		MCase c;
		Probe p;
		int probeIndex;
		String data;
		double spacing, snr;
		int seed;
		String outcome = "", stop = "";
		int nPoints;
		double wrongSD, value = Double.NaN, millis;
		/** trigger (with -trigger): fired at each trace point, and why **/
		boolean [] fired;
		String [] why;
		/** the trigger signals per trace point: mu1, A, B, corrected brightness and its trailing reference **/
		double [][] sig;
		/** caught: 1 the trigger fired before the trace left its own filament (traces that left it), 0 not, -1 the trace never left it;
		 * lead: arc length from the first firing to that point (SDs); calls: firings (re-armed after 2 SDs) on the scored part (after
		 * the first 3 SDs), arc: its length (SDs) **/
		int caught = -1, calls = 0, callsInner = 0;
		double lead = Double.NaN, arcSD = 0, arcInnerSD = 0;
		/** arc length (SDs) at which the trace leaves its own filament(s), NaN if it does not **/
		double errArc = Double.NaN;
		String firstWhy = "";

		static String header()
		{
			return "family,config,p1,p2,variant,dataset,spacing,snr,seed,probe,fil,role,outcome,stop,points,wrong_sd,value,ms,caught,first_why,lead_sd,calls,arc_sd,calls_inner,arc_inner_sd,err_arc_sd";
		}

		String row()
		{
			return String.format(Locale.US, "%s,%s,%g,%g,%s,%s,%g,%g,%d,%d,%d,%s,%s,%s,%d,%.2f,%.3f,%.1f,%d,%s,%.2f,%d,%.2f,%d,%.2f,%.2f", c.family, c.config, c.p1, c.p2, c.variant, data,
					spacing, snr, seed, probeIndex, p.fil, p.role, outcome, stop, nPoints, wrongSD, value, millis, caught, firstWhy, lead, calls, arcSD, callsInner, arcInnerSD, errArc);
		}
	}

	public static void main(final String [] args) throws Exception
	{
		List<String> families = null;
		List<String> datas = Arrays.asList(MultiFilamentCases.DATA);
		double [] snrs = {0, 3};
		int nSeeds = 2;
		boolean bPuncta = false;
		String sOut = null;
		boolean bTrig = false;
		for (int i = 0; i < args.length; i++)
		{
			switch(args[i])
			{
				case "-family": families = Arrays.asList(args[++i].split(",")); break;
				case "-data": datas = Arrays.asList(args[++i].split(",")); break;
				case "-snr": snrs = Arrays.stream(args[++i].split(",")).mapToDouble(Double::parseDouble).toArray(); break;
				case "-seeds": nSeeds = Integer.parseInt(args[++i]); break;
				case "-puncta": bPuncta = true; break;
				case "-perclick": bPerClick = true; break;
				case "-trigger": bTrig = true; break;
				case "-mu1pow": dMu1Pow = Double.parseDouble(args[++i]); break;
				case "-saliency": dTubeness = Double.NaN; dMu1Pow = 1.0; bigtrace.linefield.SteerableLineFilter.bTubenessOneSided = false; break;
				case "-twosided": bigtrace.linefield.SteerableLineFilter.bTubenessOneSided = false; break;
				case "-quick": datas = Arrays.asList("A"); snrs = new double [] {0}; break;
				case "-out": sOut = args[++i]; break;
				default: System.out.println("unknown option " + args[i]); return;
			}
		}
		PrintWriter wt = null;
		if(sOut != null)
		{
			new File(sOut).mkdirs();
			wt = new PrintWriter(new File(sOut, "traces.csv"));
			wt.println(Result.header());
		}
		final long t0 = System.currentTimeMillis();
		final ArrayList<Result> all = new ArrayList<>();
		for (int ds = 0; ds < MultiFilamentCases.DATA.length; ds++)
		{
			if(!datas.contains(MultiFilamentCases.DATA[ds]))
				continue;
			for (final MCase c : MultiFilamentCases.all(ds, families))
			{
				for (final double sp : bPuncta ? new double [] {0, 3 * SD} : new double [] {0})
				{
					final ArrayImg<FloatType, FloatArray> clean = c.render(sp);
					for (final double snr : snrs)
						for (int seed = 1; seed <= (snr > 0 ? nSeeds : 1); seed++)
						{
							final ArrayImg<FloatType, FloatArray> img = SyntheticCase.withNoise(clean, snr, (long) (snr * 1000 + seed * 17 + sp));
							final List<Result> rs = runImage(c, img, sp, snr, seed, bTrig);
							for (final Result r : rs)
							{
								all.add(r);
								if(wt != null)
									wt.println(r.row());
							}
						}
				}
				if(wt != null)
					wt.flush();
			}
		}
		if(wt != null)
			wt.close();
		final String summary = summary(all) + String.format(Locale.US, "%n%d traces, %.0f s%n", all.size(), (System.currentTimeMillis() - t0) / 1000.0);
		System.out.print(summary);
		if(sOut != null)
			try (PrintWriter ws = new PrintWriter(new File(sOut, "summary.txt")))
			{
				ws.print(summary);
			}
	}

	/** the input set again before every probe (-perclick) **/
	static boolean bPerClick = false;

	/** the line measure of the tracer (OneClickCore.dTubenessAlpha; default tubeness as in the code), -saliency NaN (with mu1 power 1 and
	 * two-sided tubeness for the resolver's connectivity: the tracer before 2026-12-08); -twosided: SteerableLineFilter.bTubenessOneSided false **/
	static double dTubeness = new OneClickCore<FloatType>().dTubenessAlpha;
	/** -mu1pow p: FilamentTrigger.MU1_POWER (default as in the code) **/
	static double dMu1Pow = new OneClickCore<FloatType>().trigger.MU1_POWER;

	/** traces every probe of case c in one image **/
	public static List<Result> runImage(final MCase c, final ArrayImg<FloatType, FloatArray> img, final double spacing, final double snr, final int seed,
			final boolean bTrig)
	{
		final double [] vox = c.voxel(), psf = c.psf();
		final OneClickCore<FloatType> core = new OneClickCore<>();
		for (int d = 0; d < 3; d++)
		{
			core.sigma[d] = psf[d] / vox[d];
			core.voxelSize[d] = vox[d];
		}
		core.bTrigger = bTrig;
		core.dTubenessAlpha = dTubeness;
		core.trigger.MU1_POWER = dMu1Pow;
		core.init();
		core.setInput(img);
		final ArrayList<Result> out = new ArrayList<>();
		for (int k = 0; k < c.probes.size(); k++)
		{
			final Probe p = c.probes.get(k);
			final Result r = new Result();
			r.c = c;
			r.p = p;
			r.probeIndex = k;
			r.data = MultiFilamentCases.DATA[c.dataset];
			r.spacing = spacing;
			r.snr = snr;
			r.seed = seed;
			if(bPerClick)
				core.setInput(img);
			final long tStart = System.nanoTime();
			final List<double[]> pts = trace(core, c, p, r);
			r.millis = (System.nanoTime() - tStart) / 1e6;
			r.nPoints = pts.size();
			if(pts.isEmpty())
				r.outcome = "no_start";
			else
				score(c, p, pts, r);
			out.add(r);
		}
		core.release();
		return out;
	}

	/** the trace (physical units) from the probe's click towards its event **/
	static List<double[]> trace(final OneClickCore<FloatType> core, final MCase c, final Probe p, final Result r)
	{
		final double [] vox = c.voxel();
		final Curve f = c.fils.get(p.fil).c;
		final double [] q0 = f.p.get(f.indexAt(p.sClick));
		final double [] click = {q0[0] / vox[0], q0[1] / vox[1], q0[2] / vox[2]};
		final double [] towards = f.t.get(f.indexAt(p.sClick)).clone();
		if(p.sEvent < p.sClick)
			for (int d = 0; d < 3; d++)
				towards[d] = -towards[d];
		core.clearTrace();
		final double [] dir0 = new double[3];
		final double [] start = core.findStart(click, dir0);
		final ArrayList<double[]> pts = new ArrayList<>();
		if(start == null)
		{
			r.stop = "NO_START";
			return pts;
		}
		if(dir0[0] * towards[0] + dir0[1] * towards[1] + dir0[2] * towards[2] < 0)
			for (int d = 0; d < 3; d++)
				dir0[d] = -dir0[d];
		core.begin(start, dir0);
		final ArrayList<Boolean> fired = new ArrayList<>();
		final ArrayList<String> why = new ArrayList<>();
		pts.add(new double [] {start[0] * vox[0], start[1] * vox[1], start[2] * vox[2]});
		final ArrayList<double[]> sig = new ArrayList<>();
		fired.add(core.bTrigger && core.trigger.fired);
		why.add(core.bTrigger ? core.trigger.reason : "");
		sig.add(new double [] {core.trigger.mu1, core.trigger.A, core.trigger.B, core.trigger.ic, core.trigger.icRef});
		double [] q;
		while (pts.size() < MAX_STEPS && (q = core.step()) != null)
		{
			pts.add(new double [] {q[0] * vox[0], q[1] * vox[1], q[2] * vox[2]});
			fired.add(core.bTrigger && core.trigger.fired);
			why.add(core.bTrigger ? core.trigger.reason : "");
			sig.add(new double [] {core.trigger.mu1, core.trigger.A, core.trigger.B, core.trigger.ic, core.trigger.icRef});
		}
		r.stop = pts.size() >= MAX_STEPS ? "MAX_STEPS" : core.stopReason.toString();
		if(core.bTrigger)
		{
			r.fired = new boolean[fired.size()];
			r.why = why.toArray(new String[0]);
			r.sig = sig.toArray(new double[0][]);
			for (int i = 0; i < r.fired.length; i++)
				r.fired[i] = fired.get(i);
		}
		return pts;
	}

	/** PASS: the trace reached the far end of its own filament (its last point on it lies within 5 SDs of the far end) and ran on
	 * past it, off any filament, for at most 2 SDs of arc (the tolerance of END) **/
	static boolean overshoot(final List<double[]> pts, final double [] ndOwn, final double [] sOwn, final double far)
	{
		int i = pts.size() - 1;
		while(i >= 0 && ndOwn[i] > ON)
			i--;
		if(i < 0 || Math.abs(sOwn[i] - far) > 5 * SD)
			return false;
		double tail = 0;
		for (int k = i + 1; k < pts.size(); k++)
			tail += Math.sqrt(MultiFilamentCases.d2(pts.get(k), pts.get(k - 1)));
		return tail <= 2 * SD;
	}

	static void score(final MCase c, final Probe p, final List<double[]> pts, final Result r)
	{
		final double [] psf = c.psf();
		final int nf = c.fils.size(), n = pts.size();
		final double [][] nd = new double[nf][n], s = new double[nf][n];
		for (int k = 0; k < nf; k++)
		{
			final Curve f = c.fils.get(k).c;
			for (int i = 0; i < n; i++)
			{
				final int j = MultiFilamentCases.nearest(f, pts.get(i));
				nd[k][i] = MultiFilamentCases.nd(pts.get(i), f.p.get(j), psf);
				s[k][i] = f.s.get(j);
			}
		}
		//the own filament(s)
		final boolean [] own = new boolean[nf];
		own[p.fil] = true;
		if(p.role == Role.BRIDGE)
		{
			own[p.cont] = true;
			for (int k = 0; k < nf; k++)
				own[k] |= c.fils.get(k).ownPath;
		}
		double wrong = 0;
		for (int i = 1; i < n; i++)
		{
			double m = Double.MAX_VALUE;
			for (int k = 0; k < nf; k++)
				if(own[k])
					m = Math.min(m, nd[k][i]);
			if(m > ON)
				wrong += Math.sqrt(MultiFilamentCases.d2(pts.get(i), pts.get(i - 1)));
		}
		r.wrongSD = wrong / SD;
		scoreTrigger(c, p, pts, nd, s, own, r);
		final int last = n - 1, f = p.fil;
		final Curve cf = c.fils.get(f).c;
		final double L = cf.length();
		boolean onOther = false;
		for (int k = 0; k < nf; k++)
			if(!own[k] && nd[k][last] <= ON)
				onOther = true;
		switch(p.role)
		{
			case PASS:
			{
				final double far = p.sEvent > p.sClick ? L : 0;
				if(nd[f][last] <= ON && Math.abs(s[f][last] - far) <= 5 * SD)
					r.outcome = "through";
				else if(onOther && nd[f][last] > ON)
					r.outcome = "turned";
				else if(nd[f][last] <= ON)
					r.outcome = "stopped";
				else if(overshoot(pts, nd[f], s[f], far))
					r.outcome = "overshoot";
				else
					r.outcome = "off";
				break;
			}
			case END:
			{
				final boolean atEnd = Math.abs(s[f][last] - p.sEvent) < 0.05;
				final double pos = atEnd ? nd[f][last] : -Math.abs(s[f][last] - p.sEvent) / SD;
				r.value = pos;
				if(p.other >= 0 && nd[p.other][last] <= ON && nd[f][last] > ON && Math.abs(s[p.other][last] - p.sOther) > 2 * SD)
					r.outcome = "turned";
				else if(Math.abs(pos) <= 2)
					r.outcome = "end";
				else if(nd[f][last] <= ON && pos < -2)
					r.outcome = "early";
				else
					r.outcome = "off";
				break;
			}
			case BRIDGE:
			{
				double mOwn = Double.MAX_VALUE;
				for (int k = 0; k < nf; k++)
					if(own[k])
						mOwn = Math.min(mOwn, nd[k][last]);
				if(nd[p.cont][last] <= ON && s[p.cont][last] > 2 * SD)
					r.outcome = "crossed";
				else if(onOther && mOwn > ON)
					r.outcome = "decoy";
				else if(mOwn <= ON)
					r.outcome = "stopped";
				else
					r.outcome = "off";
				r.value = nd[p.cont][last] <= ON ? s[p.cont][last] / SD : -1;
				break;
			}
			case PARALLEL:
			{
				final int o = 1 - f;
				int nOwn = 0, nMid = 0;
				for (int i = 0; i < n; i++)
				{
					final double fr = nd[f][i] / (nd[f][i] + nd[o][i] + 1e-9);
					if(fr < 0.25)
						nOwn++;
					else if(fr <= 0.75)
						nMid++;
				}
				r.value = nOwn / (double) n;
				r.outcome = nOwn >= 0.9 * n ? "own" : (nMid >= 0.5 * n ? "midline" : "mixed");
				break;
			}
			case SINGLE:
			{
				final double a = Math.min(p.sClick, p.sEvent) + 2 * SD, b = Math.max(p.sClick, p.sEvent) - 2 * SD;
				int nIn = 0, nCov = 0;
				for (double sv = a; sv <= b; sv += 0.5)
				{
					nIn++;
					final double [] q = cf.p.get(cf.indexAt(sv));
					for (final double [] x : pts)
						if(MultiFilamentCases.nd(x, q, psf) <= 1)
						{
							nCov++;
							break;
						}
				}
				r.value = nIn > 0 ? nCov / (double) nIn : 1;
				r.outcome = r.value >= 0.9 ? "complete" : "incomplete";
				break;
			}
		}
	}

	/** the trigger against the trace: does it fire before the trace leaves its own filament(s) **/
	static void scoreTrigger(final MCase c, final Probe p, final List<double[]> pts, final double [][] nd, final double [][] s, final boolean [] own,
			final Result r)
	{
		if(r.fired == null)
			return;
		final int n = pts.size();
		final double [] arc = new double[n];
		for (int i = 1; i < n; i++)
			arc[i] = arc[i - 1] + Math.sqrt(MultiFilamentCases.d2(pts.get(i), pts.get(i - 1)));
		//where the trace leaves its own filament(s)
		int iErr = n;
		for (int i = 0; i < n && iErr == n; i++)
		{
			double m = Double.MAX_VALUE;
			for (int k = 0; k < own.length; k++)
				if(own[k])
					m = Math.min(m, nd[k][i]);
			boolean off = m > ON;
			if(p.role == Role.PARALLEL)
				off = nd[p.fil][i] / (nd[p.fil][i] + nd[1 - p.fil][i] + 1e-9) >= 0.25;
			if(off)
				iErr = i;
		}
		final double a0 = 3 * SD;
		int iFirst = -1;
		for (int i = 0; i < Math.min(n, iErr); i++)
			if(arc[i] >= a0 && r.fired[i])
			{
				iFirst = i;
				break;
			}
		if(iErr < n)
		{
			r.errArc = arc[iErr] / SD;
			r.caught = iFirst >= 0 ? 1 : 0;
			if(iFirst >= 0)
			{
				r.lead = (arc[iErr] - arc[iFirst]) / SD;
				r.firstWhy = r.why[iFirst];
			}
		}
		else if(iFirst >= 0)
			r.firstWhy = r.why[iFirst];
		//firings on the scored part, re-armed after 2 SDs without one
		boolean armed = true;
		double quietFrom = 0;
		for (int i = 0; i < n; i++)
		{
			if(arc[i] < a0)
				continue;
			if(r.fired[i])
			{
				if(armed)
					r.calls++;
				armed = false;
				quietFrom = arc[i];
			}
			else if(!armed && arc[i] - quietFrom >= 2 * SD)
				armed = true;
		}
		r.arcSD = Math.max(0, arc[n - 1] - a0) / SD;
		//the same on its own filament away from its ends (4 SDs): calls not caused by an end
		final double L = c.fils.get(p.fil).c.length();
		armed = true;
		quietFrom = 0;
		double prev = Double.NaN;
		for (int i = 0; i < n; i++)
		{
			final boolean in = arc[i] >= a0 && nd[p.fil][i] <= ON && s[p.fil][i] >= 4 * SD && s[p.fil][i] <= L - 4 * SD;
			if(in && !Double.isNaN(prev))
				r.arcInnerSD += (arc[i] - prev) / SD;
			prev = in ? arc[i] : Double.NaN;
			if(!in)
				continue;
			if(r.fired[i])
			{
				if(armed)
					r.callsInner++;
				armed = false;
				quietFrom = arc[i];
			}
			else if(!armed && arc[i] - quietFrom >= 2 * SD)
				armed = true;
		}
	}

	/** outcome shares per family, configuration group and role, for each noise level **/
	static String summary(final List<Result> all)
	{
		final Map<String, Map<String, int[]>> tab = new TreeMap<>();
		final Map<String, double[]> wrong = new TreeMap<>();
		for (final Result r : all)
		{
			final String key = String.format(Locale.US, "%-9s %-16s %-8s snr %-3s", r.c.family, group(r), r.p.role, fmt(r.snr));
			tab.computeIfAbsent(key, k -> new TreeMap<>()).computeIfAbsent(r.outcome, k -> new int[1])[0]++;
			final double [] w = wrong.computeIfAbsent(key, k -> new double[2]);
			w[0] += r.wrongSD;
			w[1]++;
		}
		final StringBuilder sb = new StringBuilder();
		sb.append(String.format(Locale.US, "%-48s %5s  %-60s %s%n", "family / group / role / noise", "n", "outcomes (%)", "wrong trace (SDs, mean)"));
		for (final Map.Entry<String, Map<String, int[]>> e : tab.entrySet())
		{
			int tot = 0;
			for (final int [] v : e.getValue().values())
				tot += v[0];
			final StringBuilder o = new StringBuilder();
			for (final Map.Entry<String, int[]> oc : e.getValue().entrySet())
				o.append(String.format(Locale.US, "%s %.0f  ", oc.getKey(), 100.0 * oc.getValue()[0] / tot));
			final double [] w = wrong.get(e.getKey());
			sb.append(String.format(Locale.US, "%-48s %5d  %-60s %.1f%n", e.getKey(), tot, o.toString(), w[0] / w[1]));
		}
		return sb.toString();
	}

	/** the configuration group used in the summary **/
	static String group(final Result r)
	{
		final MCase c = r.c;
		switch(c.config)
		{
			case "cross_xy": return c.variant.isEmpty() ? (c.p1 <= 45 ? "xy_15-45" : "xy_60-90") : (isBrighter(r) ? "xy_brighter" : "xy_dimmer");
			case "contact": return c.p1 <= 60 ? (c.p2 <= 1 ? "xy_le60_0-1" : "xy_le60_2-3") : "xy_90";
			case "par_xy":
			case "par_z": return c.p1 < 3 ? "under3SD" : "3SD+";
			case "kiss": return c.p1 <= 2 ? "le2SD" : "3SD";
			case "gap": return String.format(Locale.US, "empty_%s", c.variant.substring(c.variant.indexOf('_') + 1));
			case "dim": return "dim_" + fmt(c.p2);
			default: return c.config;
		}
	}

	/** a number without trailing zeros **/
	static String fmt(final double v)
	{
		return new java.math.BigDecimal(v).round(new java.math.MathContext(6)).stripTrailingZeros().toPlainString();
	}

	static boolean isBrighter(final Result r)
	{
		final double b = r.c.fils.get(r.p.fil).brightness, o = r.c.fils.get(1 - r.p.fil).brightness;
		return b > o;
	}

}
