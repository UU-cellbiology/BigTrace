package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import bigtrace.junctions.JunctionDecision;
import bigtrace.linefield.SteerableLineFilter;
import ij.IJ;
import ij.ImagePlus;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.img.display.imagej.ImageJFunctions;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.RealType;
import net.imglib2.view.IntervalView;
import net.imglib2.view.Views;

/** Replays one-click traces made in the plugin, headless (real data, D1). With the one-click debug view on, OneClickTrace prints one
 * line per trace to the console ("One-click trace: v=1; image=...; ..."; OneClickTrace.logTrace); this reads those lines from a text
 * file (the console output pasted, other lines ignored), opens the image (TIF through ImageJ, one 3D volume per channel and time point as BigTraceLoad), sets the tracer
 * up as the line says and traces again: the start from the click, direction 1, direction 2 (new traces only; continued traces are
 * skipped). It checks the start, and per direction the number of points, the stop reason and the number of decisions against the line
 * (MATCH / DIFF), prints every decision (OCVisDebug.describeJunction) with -print, and writes one JSON per trace for figures: the line,
 * the trace per direction (physical), the decisions (as ResolverExamples) and maximum projections around the trace.
 * Options change the replay, to compare with the trace as logged: -junctions true|false, -saliency (the tracer before 2026-12-08:
 * saliency, mu1 power 1, two-sided tubeness for the connectivity), -noebackb, -salreftrail true|false (FilamentResolver.SAL_REF_TRAIL), -salreftrailall true|false (SAL_REF_TRAIL_ALL), -salrefcombine 0|1|2 (SAL_REF_COMBINE), -sepmax sd
 * (SEP_MAX_SD), -salfrac f (SAL_FRAC), -turnmax deg (TURN_MAX_DEG), -borderjunction true|false
 * (OneClickCore.bBorderJunction), -holdjoin sd|NaN (OneClickCore.dTriggerStartJoinSD),
 * -keeptoshell true|false (OneClickCore.bKeepToShell), -headjoin true|false (OneClickCore.bHeadAfterJoin), -maskedstall true|false (OneClickCore.bMaskedStall),
 * -ebackstall true|false (FilamentResolver.ENTRY_BACK_STALL),
 * -pathtie deg (FilamentResolver.PATH_TIE_DEG),
 * -pathtiejoint true|false (PATH_TIE_JOINT), -pathlen deg (PATH_LEN_DEG); without them as logged (lines before 2026-12-14 have none: false, 0, 0.5). -diag: the tracer's observe-only diagnostics
 * (OneClickCore.bJoinDiag); the JSON then has the trigger signals along every followed stretch (sepSig: arc from the trigger in SDs,
 * mu1, A, brightness / its reference at the trigger, x, y, z; sepRow: the separation point) and every tube shell voxel with the arm
 * tests (shell: x, y, z, distance, saliency / salRef, line point, |cos| to the normal, near before; before: those points). -field: the
 * resolver's field over every junction (FilamentResolver.bKeepField) in the JSON as field (box, connectivity measure, reference, saliency, distance).
 * Usage: OneClickReplay [-image path] [-junctions true|false] [-saliency] [-noebackb] [-print] [-diag] [-paths] [-field] [-salreftrail true|false] [-salreftrailall true|false] [-salrefcombine 0|1|2] [-sepmax sd] [-salfrac f] [-turnmax deg] [-borderjunction true|false] [-holdjoin sd|NaN] [-keeptoshell true|false] [-pathtie deg] [-pathtiejoint true|false] [-pathlen deg] [-headjoin true|false] [-ebackstall true|false] [-maskedstall true|false] [-sepnext true|false] [-sepextend n] [-out dir] console.txt
 * Self test: OneClickReplay -selftest dir: synthetic stacks saved as TIF, traced as OneClickTrace does with its log lines (logLine)
 * in dir/console.txt, then replayed; every trace must MATCH. **/
public class OneClickReplay
{
	static String sImage = null, sOut = null;
	static Boolean bJunctions = null;
	static boolean bSaliency = false, bNoEBackB = false, bPrint = false, bDiag = false, bPaths = false, bField = false;
	static int nSalRefCombine = -1;
	static Boolean bSalRefTrail = null, bSalRefTrailAll = null, bBorderJunction = null, bKeepToShell = null, bHeadJoin = null, bEBackStall = null, bMaskedStall = null, bSepNext = null;
	static int nSepExtend = -1;
	static double dSepMax = Double.NaN, dSalFrac = Double.NaN, dTurnMax = Double.NaN;
	static String sHoldJoin = null;
	static double dPathTie = Double.NaN;
	static Boolean bPathTieJoint = null;
	static double dPathLen = Double.NaN;
	/** margin of the projections around the trace, in tracing sigmas **/
	static final double MIP_MARGIN_SD = 12;

	public static void main(final String [] args) throws Exception
	{
		String sLog = null;
		for (int i = 0; i < args.length; i++)
		{
			switch(args[i])
			{
				case "-image": sImage = args[++i]; break;
				case "-junctions": bJunctions = Boolean.parseBoolean(args[++i]); break;
				case "-saliency": bSaliency = true; break;
				case "-noebackb": bNoEBackB = true; break;
				case "-print": bPrint = true; break;
				case "-diag": bDiag = true; break;
				case "-paths": bPaths = true; break;
				case "-field": bField = true; break;
				case "-salreftrail": bSalRefTrail = Boolean.parseBoolean(args[++i]); break;
				case "-salreftrailall": bSalRefTrailAll = Boolean.parseBoolean(args[++i]); break;
				case "-salrefcombine": nSalRefCombine = Integer.parseInt(args[++i]); break;
				case "-sepmax": dSepMax = Double.parseDouble(args[++i]); break;
				case "-salfrac": dSalFrac = Double.parseDouble(args[++i]); break;
				case "-turnmax": dTurnMax = Double.parseDouble(args[++i]); break;
				case "-borderjunction": bBorderJunction = Boolean.parseBoolean(args[++i]); break;
				case "-holdjoin": sHoldJoin = args[++i]; break;
				case "-keeptoshell": bKeepToShell = Boolean.parseBoolean(args[++i]); break;
				case "-headjoin": bHeadJoin = Boolean.parseBoolean(args[++i]); break;
				case "-maskedstall": bMaskedStall = Boolean.parseBoolean(args[++i]); break;
				case "-sepnext": bSepNext = Boolean.parseBoolean(args[++i]); break;
				case "-sepextend": nSepExtend = Integer.parseInt(args[++i]); break;
				case "-ebackstall": bEBackStall = Boolean.parseBoolean(args[++i]); break;
				case "-pathtie": dPathTie = Double.parseDouble(args[++i]); break;
				case "-pathtiejoint": bPathTieJoint = Boolean.parseBoolean(args[++i]); break;
				case "-pathlen": dPathLen = Double.parseDouble(args[++i]); break;
				case "-out": sOut = args[++i]; break;
				case "-selftest": sLog = selfTest(args[++i]); break;
				default: sLog = args[i];
			}
		}
		if(sLog == null)
		{
			System.out.println("usage: OneClickReplay [-image path] [-junctions true|false] [-saliency] [-noebackb] [-print] [-diag] [-paths] [-field] [-salreftrail true|false] [-salreftrailall true|false] [-salrefcombine 0|1|2] [-sepmax sd] [-salfrac f] [-turnmax deg] [-borderjunction true|false] [-holdjoin sd|NaN] [-keeptoshell true|false] [-pathtie deg] [-pathtiejoint true|false] [-pathlen deg] [-headjoin true|false] [-ebackstall true|false] [-maskedstall true|false] [-sepnext true|false] [-sepextend n] [-out dir] console.txt");
			return;
		}
		if(sOut != null)
			new File(sOut).mkdirs();
		final Map<String, RandomAccessibleInterval<?> [][]> images = new HashMap<>();
		int n = 0, nMatch = 0;
		for (final String line : Files.readAllLines(new File(sLog).toPath()))
		{
			final int k = line.indexOf("One-click trace: ");
			if(k < 0)
				continue;
			final Map<String, String> m = parse(line.substring(k + "One-click trace: ".length()));
			n++;
			if(!"true".equals(m.get("new")))
			{
				System.out.println("trace " + n + ": a continued trace, skipped");
				continue;
			}
			final String path = sImage != null ? sImage : m.get("image");
			RandomAccessibleInterval<?> [][] all = images.get(path);
			if(all == null)
			{
				all = openVolumes(path);
				images.put(path, all);
			}
			if(replay(n, m, all, line.substring(k)))
				nMatch++;
		}
		System.out.printf(Locale.US, "%d traces, %d match the log%n", n, nMatch);
	}

	/** synthetic stacks as TIF (a crossing in A and a contact in D2, SNR 3), every probe traced as OneClickTrace does (resolver on,
	 * user preset), the log lines with some other console lines to dir/console.txt; returns its path **/
	static String selfTest(final String sDir) throws Exception
	{
		new File(sDir).mkdirs();
		final List<String> out = new ArrayList<>();
		out.add("some other console line");
		final String [][] pick = {{"A", "crossing", "cross_xy_45"}, {"D2", "contact", "contact_30"}};
		for (final String [] pk : pick)
		{
			final int ds = java.util.Arrays.asList(MultiFilamentCases.DATA).indexOf(pk[0]);
			MultiFilamentCases.MCase c = null;
			for (final MultiFilamentCases.MCase cc : MultiFilamentCases.all(ds, java.util.Arrays.asList(pk[1])))
				if(cc.name().startsWith(pk[2]) && (c == null))
					c = cc;
			final net.imglib2.img.array.ArrayImg<net.imglib2.type.numeric.real.FloatType, net.imglib2.img.basictypeaccess.array.FloatArray> img =
					SyntheticCase.withNoise(c.render(0), 3, 3017);
			final String tif = new File(sDir, pk[0] + "_" + c.name() + ".tif").getAbsolutePath();
			final ImagePlus imp = ImageJFunctions.wrapFloat(img, c.name()).duplicate();
			imp.setDimensions(1, (int) img.dimension(2), 1);
			IJ.saveAsTiff(imp, tif);
			final double [] vox = c.voxel(), psf = c.psf();
			for (final MultiFilamentCases.Probe p : c.probes)
			{
				final OneClickCore<net.imglib2.type.numeric.real.FloatType> core = new OneClickCore<>();
				for (int d = 0; d < 3; d++)
				{
					core.sigma[d] = psf[d] / vox[d];
					core.voxelSize[d] = vox[d];
				}
				core.bResolve = true;
				core.resolver.setUserPreset();
				core.init();
				final IntervalView<net.imglib2.type.numeric.real.FloatType> input = Views.interval(img, img);
				core.setInput(input);
				core.clearTrace();
				final SyntheticCase.Curve f = c.fils.get(p.fil).c;
				final double [] q0 = f.p.get(f.indexAt(p.sClick));
				final double [] click = {q0[0] / vox[0] + 0.3, q0[1] / vox[1] - 0.4, q0[2] / vox[2] + 0.2};
				final double [] dir = new double[3];
				final double [] start = core.findStart(click, dir);
				final long [] iv = {input.min(0), input.min(1), input.min(2), input.max(0), input.max(1), input.max(2)};
				if(start == null)
				{
					out.add(OneClickTrace.logLine(core, tif, 0, 0, iv, false, true, click, null, null, null, null));
					continue;
				}
				final String [][] res = new String[2][];
				for (int k = 0; k < 2; k++)
				{
					final double [] dk = dir.clone();
					if(k == 1)
						for (int d = 0; d < 3; d++)
							dk[d] = -dk[d];
					core.begin(start, dk);
					int np = 0;
					while (core.step() != null)
						np++;
					res[k] = new String [] {Integer.toString(np), String.valueOf(core.stopReason), Integer.toString(core.decisions.size())};
				}
				out.add("[INFO] " + OneClickTrace.logLine(core, tif, 0, 0, iv, false, true, click, start, dir, res[0], res[1]));
				out.add("One-click junction, direction 1, junction 1: (other console output)");
				core.release();
			}
		}
		final File f = new File(sDir, "console.txt");
		Files.write(f.toPath(), out);
		return f.getPath();
	}

	/** "key=value; key=value" **/
	static Map<String, String> parse(final String s)
	{
		final Map<String, String> m = new LinkedHashMap<>();
		for (final String kv : s.split("; "))
		{
			final int e = kv.indexOf('=');
			if(e > 0)
				m.put(kv.substring(0, e).trim(), kv.substring(e + 1).trim());
		}
		return m;
	}

	static double [] vec(final String s)
	{
		final String [] t = s.split(",");
		final double [] v = new double[t.length];
		for (int i = 0; i < t.length; i++)
			v[i] = Double.parseDouble(t[i]);
		return v;
	}

	/** the image as BigTraceLoad.initDataSourcesImageJ gives it to tracing: [channel][time point] 3D volumes (BigTraceLoad.volumesImageJ) **/
	static RandomAccessibleInterval<?> [][] openVolumes(final String path)
	{
		final ImagePlus imp = IJ.openImage(path);
		if(imp == null)
			throw new IllegalArgumentException("cannot open " + path);
		return bigtrace.BigTraceLoad.volumesImageJ(imp);
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	static boolean replay(final int n, final Map<String, String> m, final RandomAccessibleInterval<?> [][] all, final String line) throws Exception
	{
		final int ch = Integer.parseInt(m.get("ch")), t = Integer.parseInt(m.get("t"));
		final double [] iv = vec(m.get("interval"));
		final RandomAccessibleInterval src = all[ch][t];
		final IntervalView input = Views.interval(src, new long [] {(long) iv[0], (long) iv[1], (long) iv[2]},
				new long [] {(long) iv[3], (long) iv[4], (long) iv[5]});
		return run(n, m, input, line);
	}

	static < T extends RealType< T > & NativeType< T > > boolean run(final int n, final Map<String, String> m, final IntervalView<T> input,
			final String line) throws Exception
	{
		final OneClickCore<T> core = new OneClickCore<>();
		final double [] sigma = vec(m.get("sigma")), vox = vec(m.get("voxel"));
		for (int d = 0; d < 3; d++)
		{
			core.sigma[d] = sigma[d];
			core.voxelSize[d] = vox[d];
		}
		core.dDirectionality = Double.parseDouble(m.get("directionality"));
		core.dIntensityThreshold = Double.parseDouble(m.get("istop"));
		final String [] ds = m.get("downsample").split(",");
		core.bDownsample = Boolean.parseBoolean(ds[0]);
		core.dDownsampleSigma = Double.parseDouble(ds[1]);
		core.bResolve = bJunctions != null ? bJunctions : Boolean.parseBoolean(m.get("junctions"));
		if(core.bResolve)
			core.resolver.setUserPreset();
		final String [] tb = m.get("tubeness").split(",");
		core.dTubenessAlpha = Double.parseDouble(tb[0]);
		SteerableLineFilter.bTubenessOneSided = tb[1].equals("onesided");
		core.trigger.MU1_POWER = Double.parseDouble(m.get("mu1pow"));
		core.resolver.ENTRY_BACK_B = Boolean.parseBoolean(m.get("ebackb"));
		//logged from 2026-12-14; lines before: the preset of then (no trailing reference, no follow limit, arm threshold 0.5)
		core.resolver.SAL_REF_TRAIL = m.containsKey("salreftrail") && Boolean.parseBoolean(m.get("salreftrail"));
		core.resolver.SAL_REF_TRAIL_ALL = m.containsKey("salreftrailall") && Boolean.parseBoolean(m.get("salreftrailall"));
		core.resolver.SAL_REF_COMBINE = m.containsKey("salrefcombine") ? Integer.parseInt(m.get("salrefcombine")) : 0;
		core.resolver.SEP_MAX_SD = m.containsKey("sepmax") ? Double.parseDouble(m.get("sepmax")) : 0;
		core.resolver.SAL_FRAC = m.containsKey("salfrac") ? Double.parseDouble(m.get("salfrac")) : 0.5;
		core.resolver.TURN_MAX_DEG = m.containsKey("turnmax") ? Double.parseDouble(m.get("turnmax")) : 0;
		core.bBorderJunction = m.containsKey("borderjunction") && Boolean.parseBoolean(m.get("borderjunction"));
		core.dTriggerStartJoinSD = m.containsKey("holdjoin") ? Double.parseDouble(m.get("holdjoin")) : Double.NaN;
		core.bKeepToShell = m.containsKey("keeptoshell") && Boolean.parseBoolean(m.get("keeptoshell"));
		core.bHeadAfterJoin = m.containsKey("headjoin") && Boolean.parseBoolean(m.get("headjoin"));
		core.bMaskedStall = m.containsKey("maskedstall") && Boolean.parseBoolean(m.get("maskedstall"));
		core.resolver.SEP_NEXT_JUNCTION = m.containsKey("sepnext") && Boolean.parseBoolean(m.get("sepnext"));
		core.resolver.SEP_EXTEND = m.containsKey("sepextend") ? Integer.parseInt(m.get("sepextend")) : 0;
		core.resolver.ENTRY_BACK_STALL = m.containsKey("ebackstall") && Boolean.parseBoolean(m.get("ebackstall"));
		final String [] ptl = m.containsKey("pathtie") ? m.get("pathtie").split(",") : new String [] {"0", "false"};
		core.resolver.PATH_TIE_DEG = Double.parseDouble(ptl[0]);
		core.resolver.PATH_TIE_JOINT = ptl.length > 1 && Boolean.parseBoolean(ptl[1]);
		core.resolver.PATH_LEN_DEG = ptl.length > 2 ? Double.parseDouble(ptl[2]) : 0;
		if(bSaliency)
		{
			core.dTubenessAlpha = Double.NaN;
			SteerableLineFilter.bTubenessOneSided = false;
			core.trigger.MU1_POWER = 1.0;
		}
		if(bNoEBackB)
			core.resolver.ENTRY_BACK_B = false;
		if(bSalRefTrail != null)
			core.resolver.SAL_REF_TRAIL = bSalRefTrail;
		if(bSalRefTrailAll != null)
			core.resolver.SAL_REF_TRAIL_ALL = bSalRefTrailAll;
		if(nSalRefCombine >= 0)
			core.resolver.SAL_REF_COMBINE = nSalRefCombine;
		if(!Double.isNaN(dSepMax))
			core.resolver.SEP_MAX_SD = dSepMax;
		if(!Double.isNaN(dSalFrac))
			core.resolver.SAL_FRAC = dSalFrac;
		if(!Double.isNaN(dTurnMax))
			core.resolver.TURN_MAX_DEG = dTurnMax;
		if(bBorderJunction != null)
			core.bBorderJunction = bBorderJunction;
		if(sHoldJoin != null)
			core.dTriggerStartJoinSD = Double.parseDouble(sHoldJoin);
		if(bKeepToShell != null)
			core.bKeepToShell = bKeepToShell;
		if(bHeadJoin != null)
			core.bHeadAfterJoin = bHeadJoin;
		if(bMaskedStall != null)
			core.bMaskedStall = bMaskedStall;
		if(bSepNext != null)
			core.resolver.SEP_NEXT_JUNCTION = bSepNext;
		if(nSepExtend >= 0)
			core.resolver.SEP_EXTEND = nSepExtend;
		if(bEBackStall != null)
			core.resolver.ENTRY_BACK_STALL = bEBackStall;
		if(!Double.isNaN(dPathTie))
			core.resolver.PATH_TIE_DEG = dPathTie;
		if(bPathTieJoint != null)
			core.resolver.PATH_TIE_JOINT = bPathTieJoint;
		if(!Double.isNaN(dPathLen))
			core.resolver.PATH_LEN_DEG = dPathLen;
		final boolean bAsLogged = bJunctions == null && !bSaliency && !bNoEBackB && bSalRefTrail == null && bSalRefTrailAll == null && nSalRefCombine < 0 && Double.isNaN(dSepMax) && Double.isNaN(dSalFrac) && Double.isNaN(dTurnMax) && bBorderJunction == null && sHoldJoin == null && bKeepToShell == null && Double.isNaN(dPathTie) && bPathTieJoint == null && Double.isNaN(dPathLen) && bHeadJoin == null && bEBackStall == null && bMaskedStall == null && bSepNext == null && nSepExtend < 0;
		if("true".equals(m.get("mask")))
			System.out.println("trace " + n + ": traced with the ROI mask on; replayed without it");
		core.bJoinDiag = bDiag;
		core.resolver.bArmPaths = bPaths;
		core.resolver.bKeepField = bField;
		core.init();
		core.setInput(input);
		core.clearTrace();
		final double [] click = vec(m.get("click"));
		final double [] dir = new double[3];
		final double [] start = core.findStart(click, dir);
		final StringBuilder rep = new StringBuilder(String.format(Locale.US, "trace %d: click %s", n, m.get("click")));
		boolean bMatch = true;
		final List<List<double[]>> P = new ArrayList<>();
		final List<List<JunctionDecision>> D = new ArrayList<>();
		final List<List<double[]>> S = new ArrayList<>();
		final List<String> stops = new ArrayList<>();
		if(start == null || "none".equals(m.get("start")))
		{
			bMatch = start == null && "none".equals(m.get("start"));
			rep.append(start == null ? ", no start" : ", start found").append(" (log: ").append(m.get("start")).append(")");
		}
		else
		{
			final double [] s0 = vec(m.get("start"));
			double ds0 = 0;
			for (int d = 0; d < 3; d++)
				ds0 = Math.max(ds0, Math.abs(start[d] - s0[d]));
			bMatch &= ds0 < 1e-3;
			rep.append(String.format(Locale.US, ", start %s", ds0 < 1e-3 ? "same" : String.format(Locale.US, "differs by %.3f voxels", ds0)));
			for (int k = 0; k < 2; k++)
			{
				final double [] dk = dir.clone();
				if(k == 1)
					for (int d = 0; d < 3; d++)
						dk[d] = -dk[d];
				core.begin(start, dk);
				final List<double[]> pts = new ArrayList<>();
				pts.add(phys(start, vox));
				double [] q;
				while ((q = core.step()) != null)
					pts.add(phys(q, vox));
				P.add(pts);
				S.add(core.traceSignals());
				D.add(new ArrayList<>(core.decisions));
				stops.add(String.valueOf(core.stopReason));
				final String got = (pts.size() - 1) + "," + core.stopReason + "," + core.decisions.size();
				final String logged = m.get("dir" + (k + 1));
				final boolean bSame = got.equals(logged);
				bMatch &= bSame;
				rep.append(String.format(Locale.US, "; direction %d: %d points, %s, %d decisions%s", k + 1, pts.size() - 1, core.stopReason,
						core.decisions.size(), bSame ? "" : " (log: " + logged + ")"));
				if(bPrint)
					for (int j = 0; j < core.decisions.size(); j++)
						System.out.println(OCVisDebug.describeJunction(core.decisions.get(j),
								OneClickTrace.label(j + 1 + (k == 1 ? D.get(0).size() : 0), "direction " + (k + 1), j + 1),
								core.voxelSize, core.sigma[0] * core.voxelSize[0]));
			}
		}
		System.out.println((bAsLogged ? (bMatch ? "MATCH " : "DIFF  ") : "") + rep);
		if(sOut != null)
			write(new File(sOut, String.format(Locale.US, "trace%03d.json", n)), line, input, vox, sigma, start, P, D, S, stops, bAsLogged && bMatch);
		core.release();
		return bMatch;
	}

	static double [] phys(final double [] v, final double [] vox)
	{
		return new double [] {v[0] * vox[0], v[1] * vox[1], v[2] * vox[2]};
	}

	static < T extends RealType< T > > void write(final File file, final String line, final IntervalView<T> input, final double [] vox,
			final double [] sigma, final double [] start, final List<List<double[]>> P, final List<List<JunctionDecision>> D,
			final List<List<double[]>> S, final List<String> stops, final boolean bMatch) throws Exception
	{
		final StringBuilder sb = new StringBuilder("{");
		sb.append("\"log\":\"").append(line.replace("\\", "\\\\").replace("\"", "\\\"")).append("\",");
		sb.append("\"match\":").append(bMatch).append(",\"vox\":").append(ResolverExamples.arr(vox)).append(",\"sigma\":")
			.append(ResolverExamples.arr(sigma)).append(",\"start\":").append(start == null ? "null" : ResolverExamples.arr(phys(start, vox)));
		sb.append(",\"dirs\":[");
		for (int k = 0; k < P.size(); k++)
		{
			sb.append(k > 0 ? "," : "").append("{\"stop\":\"").append(stops.get(k)).append("\",\"p\":").append(ResolverExamples.pts(P.get(k), 1))
				.append(",\"sig\":").append(ResolverExamples.pts(S.get(k), 9)).append(",\"dec\":[");
			for (int j = 0; j < D.get(k).size(); j++)
			{
				final JunctionDecision dc = D.get(k).get(j);
				sb.append(j > 0 ? "," : "").append(String.format(Locale.US,
						"{\"kind\":\"%s\",\"why\":\"%s\",\"p0\":%s,\"t0\":%s,\"pS\":%s,\"stretch\":%s,\"arms\":%s,\"stepper\":%d,\"choice\":%d,"
								+ "\"arm\":%d,\"target\":%s,\"margin\":%.2f,\"alone\":\"%s\",\"comp\":%s,\"path\":%s,\"mask\":%s,\"ms\":%.1f}",
						dc.kind, dc.why, ResolverExamples.arr(dc.p0), ResolverExamples.arr(dc.t0), dc.pS == null ? "null" : ResolverExamples.arr(dc.pS),
						ResolverExamples.pts(dc.stretch, 1), ResolverExamples.pts(dc.arms, 6), dc.stepperArm, dc.choice, dc.arm,
						dc.target == null ? "null" : ResolverExamples.arr(dc.target), Double.isInfinite(dc.margin) ? -1 : dc.margin, dc.alone,
						dc.comp == null ? "null" : java.util.Arrays.toString(dc.comp), dc.path == null ? "null" : ResolverExamples.pts(dc.path, 1),
						dc.mask == null ? "null" : ResolverExamples.pts(dc.mask, 1), dc.ms));
				if(dc.pairInfo != null)
				{
					sb.setLength(sb.length() - 1);
					sb.append(",\"pairs\":[");
					for (int q = 0; q < dc.pairInfo.size(); q++)
					{
						final double [] pi = dc.pairInfo.get(q);
						sb.append(q > 0 ? "," : "").append(String.format(Locale.US, "{\"i\":%d,\"j\":%d,\"cost\":%.3f,\"path\":%s}", (int) pi[0], (int) pi[1],
								pi[2], ResolverExamples.pts(dc.pairPaths.get(q), 1)));
					}
					sb.append("]}");
				}
				if(!dc.sepSig.isEmpty())
				{
					sb.setLength(sb.length() - 1);
					sb.append(String.format(Locale.US, ",\"sepExt\":%.3f,\"sepRow\":%d,\"sepSig\":%s}", dc.sepExtSD, dc.sepRow, ResolverExamples.pts(dc.sepSig, 7)));
				}
				if(!dc.shellDiag.isEmpty())
				{
					sb.setLength(sb.length() - 1);
					sb.append(",\"shell\":").append(ResolverExamples.pts(dc.shellDiag, 8)).append(",\"before\":").append(ResolverExamples.pts(dc.shellBefore, 3))
						.append(String.format(Locale.US, ",\"salRef\":%.4f}", dc.salRef));
				}
				if(dc.fieldMeasure != null)
				{
					//-field: the resolver's field over the junction (box on the trace's grid, the connectivity's measure, its reference and
					//threshold fraction, the distance to the stretch in SDs)
					sb.setLength(sb.length() - 1);
					sb.append(String.format(Locale.US, ",\"field\":{\"min\":%s,\"dims\":%s,\"ds\":%s,\"ref\":%.5g,\"frac\":%.3f,\"tube\":%.3f,\"name\":\"%s\",\"m\":",
							java.util.Arrays.toString(dc.fieldMin), java.util.Arrays.toString(dc.fieldDims), java.util.Arrays.toString(dc.fieldDs),
							dc.fieldMeasureRef, dc.fieldConnectFrac, dc.fieldTubeSD, dc.fieldMeasureName));
					floats(sb, dc.fieldMeasure);
					sb.append(",\"sal\":");
					floats(sb, dc.fieldSal);
					sb.append(",\"dist\":");
					floats(sb, dc.fieldDist);
					sb.append("}}");
				}
			}
			sb.append("]}");
		}
		sb.append("]");
		//maximum projections along z and y around the trace (input voxels)
		final long [] lo = new long[3], hi = new long[3];
		for (int d = 0; d < 3; d++)
		{
			double a = start == null ? 0 : start[d], b = a;
			for (final List<double[]> pts : P)
				for (final double [] p : pts)
				{
					a = Math.min(a, p[d] / vox[d]);
					b = Math.max(b, p[d] / vox[d]);
				}
			lo[d] = Math.max(input.min(d), (long) Math.floor(a - MIP_MARGIN_SD * sigma[d]));
			hi[d] = Math.min(input.max(d), (long) Math.ceil(b + MIP_MARGIN_SD * sigma[d]));
		}
		if(start != null)
		{
			final int nx = (int) (hi[0] - lo[0] + 1), ny = (int) (hi[1] - lo[1] + 1), nz = (int) (hi[2] - lo[2] + 1);
			final double [] mz = new double[nx * ny], my = new double[nx * nz];
			java.util.Arrays.fill(mz, Double.NEGATIVE_INFINITY);
			java.util.Arrays.fill(my, Double.NEGATIVE_INFINITY);
			final RandomAccess<T> ra = input.randomAccess();
			for (long z = lo[2]; z <= hi[2]; z++)
				for (long y = lo[1]; y <= hi[1]; y++)
					for (long x = lo[0]; x <= hi[0]; x++)
					{
						ra.setPosition(new long [] {x, y, z});
						final double v = ra.get().getRealDouble();
						final int ix = (int) (x - lo[0]), iy = (int) (y - lo[1]), iz = (int) (z - lo[2]);
						mz[iy * nx + ix] = Math.max(mz[iy * nx + ix], v);
						my[iz * nx + ix] = Math.max(my[iz * nx + ix], v);
					}
			sb.append(",\"mipMin\":[").append(lo[0]).append(',').append(lo[1]).append(',').append(lo[2]).append("],\"mipDims\":[").append(nx)
				.append(',').append(ny).append(',').append(nz).append("],\"mip\":").append(ResolverExamples.arr(mz)).append(",\"mipxz\":")
				.append(ResolverExamples.arr(my));
		}
		sb.append("}");
		try (PrintWriter w = new PrintWriter(file))
		{
			w.println(sb);
		}
	}
	static void floats(final StringBuilder sb, final float [] a)
	{
		sb.append('[');
		for (int i = 0; i < a.length; i++)
			sb.append(i > 0 ? "," : "").append(String.format(Locale.US, "%.4g", a[i]));
		sb.append(']');
	}
}
