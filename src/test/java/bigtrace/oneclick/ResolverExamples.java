package bigtrace.oneclick;

import bigtrace.linefield.SteerableLineFilter;

import java.io.File;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import bigtrace.junctions.JunctionDecision;
import bigtrace.linefield.MovingBoxLineField;
import bigtrace.oneclick.OneClickCore;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import bigtrace.oneclick.MultiFilamentCases.Probe;
import bigtrace.oneclick.MultiFilamentCases.Role;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** Example probes for figures (D0): the filaments, the trace of the tracer as it is and with the resolver, and every decision
 * (entry, separation point, arms, where the trace continued), and the maximum projection of the image along z ("mip", rows y). One JSON
 * file per probe.
 * -dets: the trigger's detector set of the resolved trace (all, or e.g. mu1); the JSON holds "dets".
 * -rtube r: the radius of the tube the arms are found on (SDs; FilamentResolver.R_TUBE); the JSON holds "rtube". The JSON also holds
 * The probes of the image before this one are traced first on the same core, as in the benches (the background estimate comes from the
 * first trace after setInput); -perclick: not (the probe alone, as one click). The JSON also holds the maximum projection along y ("mipxz", rows z), and for every join its points, their saliency relative to the trace's reference
 * and the longest dark stretch (OneClickCore.bJoinDiag, observe-only).
 * Usage: ResolverExamples [-dets set] [-rtube r] [-connect frac] [-perclick] -out dir name:dataset:family:config:p1:p2:variant:snr:seed:probe ... (variant may be empty) **/
public class ResolverExamples
{
	public static void main(final String [] args) throws Exception
	{
		String sOut = "examples";
		for (int i = 0; i < args.length; i++)
		{
			final int iDay = ResolverBench.parseDayOption(args, i);
			if(iDay >= 0)
			{
				i = iDay;
				continue;
			}
			if(args[i].equals("-dets"))
			{
				sDets = args[++i];
				continue;
			}
			if(args[i].equals("-perclick"))
			{
				MultiFilamentBench.bPerClick = true;
				continue;
			}
			if(args[i].equals("-eig"))
			{
				bEig = true;
				continue;
			}
			if(args[i].equals("-alone"))
			{
				nAlone = Integer.parseInt(args[++i]);
				continue;
			}
			if(args[i].equals("-eback") || args[i].equals("-ebackhead"))
			{
				bEBackHead = args[i].equals("-ebackhead");
				dEBack = Double.parseDouble(args[++i]);
				continue;
			}
			if(args[i].equals("-print"))
			{
				bPrint = true;
				continue;
			}
			if(args[i].equals("-mu1pow"))
			{
				MultiFilamentBench.dMu1Pow = Double.parseDouble(args[++i]);
				continue;
			}
			if(args[i].equals("-ebackb"))
			{
				bEBackB = true;
				continue;
			}
			if(args[i].equals("-noebackb"))
			{
				bEBackB = false;
				continue;
			}
			if(args[i].equals("-saliency"))
			{
				MultiFilamentBench.dTubeness = Double.NaN;
				MultiFilamentBench.dMu1Pow = 1.0;
				SteerableLineFilter.bTubenessOneSided = false;
				continue;
			}
			if(args[i].equals("-twosided"))
			{
				SteerableLineFilter.bTubenessOneSided = false;
				continue;
			}
			if(args[i].equals("-preset"))
			{
				bPreset = true;
				continue;
			}
			if(args[i].equals("-sepext"))
			{
				dSepExt = Double.parseDouble(args[++i]);
				continue;
			}
			if(args[i].equals("-masksd"))
			{
				dMaskSD = Double.parseDouble(args[++i]);
				continue;
			}
			if(args[i].equals("-sato"))
			{
				dSato = Double.parseDouble(args[++i]);
				continue;
			}
			if(args[i].equals("-connect"))
			{
				dConnect = Double.parseDouble(args[++i]);
				continue;
			}
			if(args[i].equals("-rtube"))
			{
				dRTube = Double.parseDouble(args[++i]);
				continue;
			}
			if(args[i].equals("-out"))
			{
				sOut = args[++i];
				new File(sOut).mkdirs();
				continue;
			}
			final String [] f = args[i].split(":", -1);
			final int ds = Arrays.asList(MultiFilamentCases.DATA).indexOf(f[1]);
			for (final MCase c : MultiFilamentCases.all(ds, Arrays.asList(f[2])))
			{
				if(!c.config.equals(f[3]) || c.p1 != Double.parseDouble(f[4]) || c.p2 != Double.parseDouble(f[5])
						|| !(c.variant == null ? "" : c.variant).equals(f[6]))
					continue;
				final double snr = Double.parseDouble(f[7]);
				final int seed = Integer.parseInt(f[8]);
				final ArrayImg<FloatType, FloatArray> img = SyntheticCase.withNoise(c.render(0), snr, (long) (snr * 1000 + seed * 17));
				write(new File(sOut, f[0] + ".json"), c, c.probes.get(Integer.parseInt(f[9])), img);
				System.out.println(f[0] + ": " + c.name());
				break;
			}
		}
	}

	/** the trigger's detector set of the resolved trace: all, or signals joined by + (mu1, A, B) **/
	static String sDets = "all";

	/** the tube radius of the resolved trace (SDs) **/
	static double dRTube = new OneClickCore<FloatType>().resolver.R_TUBE;
	/** FilamentResolver.ENTRY_BACK_B after the preset (null: as the code, on in the preset only; -ebackb on, -noebackb off); -mu1pow p: FilamentTrigger.MU1_POWER
	 * (MultiFilamentBench.dMu1Pow); -saliency, -twosided as MultiFilamentBench **/
	static Boolean bEBackB = null;

	/** connectivity of the resolved trace (FilamentResolver.CONNECT_FRAC), NaN off **/
	static double dConnect = Double.NaN;
	/** connectivity on the Sato measure with this alpha, NaN: the saliency **/
	static double dSato = Double.NaN;
	/** the entry left alone (FilamentResolver.ALONE, MASK_SD) **/
	static int nAlone = 0;
	static double dMaskSD = 1.5;
	/** the stretch after a stepper stop (-sepext, FilamentResolver.SEP_EXT_SD) **/
	static double dSepExt = 0;
	/** the entry before the trigger point when mu1 fired (-eback, FilamentResolver.ENTRY_BACK_SD) **/
	static double dEBack = 0;
	static boolean bEBackHead = false;
	/** -print: every decision of the resolved trace to the console, as the one-click debug view prints it (OCVisDebug.describeJunction);
	 * -preset: the resolver set by FilamentResolver.setUserPreset (the plugin's setting), after the other options **/
	static boolean bPrint = false, bPreset = false;

	/** -eig: the tube saliency and hessian eigenvalues of the first 3 decisions (tubeSaliency) **/
	static boolean bEig = false;

	static void write(final File file, final MCase c, final Probe p, final ArrayImg<FloatType, FloatArray> img) throws Exception
	{
		final double [] vox = c.voxel(), psf = c.psf();
		final StringBuilder sb = new StringBuilder("{");
		sb.append("\"dets\":\"" + sDets + "\",");
		sb.append(String.format(Locale.US, "\"rtube\":%.2f,", dRTube));
		if(!Double.isNaN(dConnect))
			sb.append(String.format(Locale.US, "\"connect\":%.3f,", dConnect));
		sb.append(String.format(Locale.US, "\"case\":\"%s\",\"dataset\":\"%s\",\"role\":\"%s\",\"fil\":%d,\"cont\":%d,\"psf\":%s,\"dims\":%s,",
				c.name(), MultiFilamentCases.DATA[c.dataset], p.role, p.fil, p.cont, arr(psf), Arrays.toString(c.dims())));
		sb.append("\"vox\":").append(arr(vox)).append(",\"mip\":[");
		final net.imglib2.RandomAccess<FloatType> ra = img.randomAccess();
		for (long y = 0; y < img.dimension(1); y++)
		{
			sb.append(y > 0 ? ",[" : "[");
			for (long x = 0; x < img.dimension(0); x++)
			{
				double mx = Double.NEGATIVE_INFINITY;
				for (long z = 0; z < img.dimension(2); z++)
				{
					ra.setPosition(new long [] {x, y, z});
					mx = Math.max(mx, ra.get().getRealDouble());
				}
				sb.append(x > 0 ? "," : "").append(String.format(Locale.US, "%.2f", mx));
			}
			sb.append("]");
		}
		sb.append("],\"mipxz\":[");
		for (long z = 0; z < img.dimension(2); z++)
		{
			sb.append(z > 0 ? ",[" : "[");
			for (long x = 0; x < img.dimension(0); x++)
			{
				double mx = Double.NEGATIVE_INFINITY;
				for (long y = 0; y < img.dimension(1); y++)
				{
					ra.setPosition(new long [] {x, y, z});
					mx = Math.max(mx, ra.get().getRealDouble());
				}
				sb.append(x > 0 ? "," : "").append(String.format(Locale.US, "%.2f", mx));
			}
			sb.append("]");
		}
		sb.append("],");
		sb.append("\"fils\":[");
		for (int k = 0; k < c.fils.size(); k++)
			sb.append(k > 0 ? "," : "").append(String.format(Locale.US, "{\"ownPath\":%b,\"p\":%s}", c.fils.get(k).ownPath, pts(c.fils.get(k).c.p, 1)));
		sb.append("],");
		for (int mode = 0; mode < 2; mode++)
		{
			final OneClickCore<FloatType> core = new OneClickCore<>();
			for (int d = 0; d < 3; d++)
			{
				core.sigma[d] = psf[d] / vox[d];
				core.voxelSize[d] = vox[d];
			}
			core.bResolve = mode == 1;
			core.dTubenessAlpha = MultiFilamentBench.dTubeness;
			core.resolver.R_TUBE = dRTube;
			core.resolver.bConnect = mode == 1 && !Double.isNaN(dConnect);
			if(core.resolver.bConnect)
				core.resolver.CONNECT_FRAC = dConnect;
			core.resolver.CONNECT_SATO = dSato;
			core.resolver.ALONE = nAlone;
			core.resolver.MASK_SD = dMaskSD;
			core.resolver.SEP_EXT_SD = dSepExt;
			core.resolver.ENTRY_BACK_SD = dEBack;
			core.resolver.ENTRY_BACK_HEADING = bEBackHead;
			if(bPreset)
				core.resolver.setUserPreset();
			if(bEBackB != null)
				core.resolver.ENTRY_BACK_B = bEBackB;
			if(mode == 1)
				ResolverBench.applyDayOptions(core);
			core.trigger.MU1_POWER = MultiFilamentBench.dMu1Pow;
			core.bJoinDiag = mode == 1;
			if(mode == 1 && !sDets.equals("all"))
			{
				final List<String> ds = Arrays.asList(sDets.split("\\+"));
				core.trigger.bMu1 = ds.contains("mu1");
				core.trigger.bA = ds.contains("A");
				core.trigger.bB = ds.contains("B");
			}
			core.init();
			core.setInput(img);
			//as the benches: one core per image, the probes before this one traced first (the background is estimated from the first
			//box of the first trace after setInput); MultiFilamentBench traces every probe, ResolverBench skips PARALLEL ones
			for (int k = 0; !MultiFilamentBench.bPerClick && k < c.probes.indexOf(p); k++)
				if(mode == 0 || c.probes.get(k).role != Role.PARALLEL)
				{
					final MultiFilamentBench.Result r0 = new MultiFilamentBench.Result();
					r0.c = c;
					r0.p = c.probes.get(k);
					MultiFilamentBench.trace(core, c, c.probes.get(k), r0);
				}
			final MultiFilamentBench.Result r = new MultiFilamentBench.Result();
			r.c = c;
			r.p = p;
			final List<double[]> tr = MultiFilamentBench.trace(core, c, p, r);
			MultiFilamentBench.score(c, p, tr, r);
			sb.append(String.format(Locale.US, "\"%s\":{\"outcome\":\"%s\",\"stop\":\"%s\",\"p\":%s", mode == 0 ? "base" : "res", r.outcome, r.stop, pts(tr, 1)));
			if(mode == 1 && bPrint)
				for (int j = 0; j < core.decisions.size(); j++)
					System.out.println(bigtrace.oneclick.OCVisDebug.describeJunction(core.decisions.get(j), "junction " + (j + 1), core.voxelSize,
							core.sigma[0] * core.voxelSize[0]));
			if(mode == 1)
			{
				sb.append(",\"dec\":[");
				for (int j = 0; j < core.decisions.size(); j++)
				{
					final JunctionDecision dc = core.decisions.get(j);
					sb.append(j > 0 ? "," : "").append(String.format(Locale.US,
							"{\"kind\":\"%s\",\"why\":\"%s\",\"p0\":%s,\"t0\":%s,\"pS\":%s,\"stretch\":%s,\"arms\":%s,\"stepper\":%d,\"choice\":%d,\"arm\":%d,\"target\":%s,\"margin\":%.2f}",
							dc.kind, dc.why, arr(dc.p0), arr(dc.t0), arr(dc.pS), pts(dc.stretch, 1), pts(dc.arms, 6), dc.stepperArm, dc.choice, dc.arm,
							dc.target == null ? "null" : arr(dc.target), Double.isInfinite(dc.margin) ? -1 : dc.margin));
					if(dc.comp != null)
					{
						sb.setLength(sb.length() - 1);
						sb.append(",\"comp\":").append(Arrays.toString(dc.comp)).append(",\"path\":").append(dc.path == null ? "null" : pts(dc.path, 1))
								.append(",\"alone\":\"" + dc.alone + "\",\"escaped\":" + dc.escaped + ",\"mask\":").append(dc.mask == null ? "null" : pts(dc.mask, 1)).append("}");
					}
					if(dc.comp != null || (bEig && j < 3))
					{
						sb.setLength(sb.length() - 1);
						sb.append(String.format(Locale.US, ",\"salRef\":%.5g,\"sal\":", dc.salRef)).append(tubeSaliency(core, img, dc, vox, psf)).append("}");
					}
					if(dc.joinSal != null)
					{
						sb.setLength(sb.length() - 1);
						sb.append(String.format(Locale.US, ",\"joinPts\":%s,\"joinSal\":%s,\"joinDark\":%.2f,\"stepReach\":%.2f}",
								pts(dc.joinPts, 1), arr(dc.joinSal), dc.joinDarkSD, dc.stepReachSD));
					}
					if(!dc.sepSig.isEmpty())
					{
						sb.setLength(sb.length() - 1);
						sb.append(",\"sepExt\":").append(String.format(Locale.US, "%.3f", dc.sepExtSD)).append(",\"sepRow\":").append(dc.sepRow).append(",\"sepSig\":").append(pts(dc.sepSig, 7)).append("}");
					}
				}
				sb.append("]");
			}
			sb.append("}").append(mode == 0 ? "," : "");
			core.release();
		}
		sb.append("}");
		try (PrintWriter w = new PrintWriter(file))
		{
			w.println(sb);
		}
	}

	/** the saliency the resolver saw around a decision: a field computed as the resolver's (MovingBoxLineField.fixed, the trace's
	 * background) over the stretch +- (R_TUBE + 1) SDs; {"min": first voxel, "dims", "v": values, x fastest}; with -eig also "l": the
	 * eigenvalues of the normalised hessian per voxel, largest first (3 per voxel) **/
	static String tubeSaliency(final OneClickCore<FloatType> core, final ArrayImg<FloatType, FloatArray> img, final JunctionDecision dc,
			final double [] vox, final double [] psf)
	{
		final long [] gMin = new long[3], gMax = new long[3];
		Arrays.fill(gMin, Long.MAX_VALUE);
		Arrays.fill(gMax, Long.MIN_VALUE);
		final double r = core.resolver.R_TUBE + 1;
		for (final double [] q : dc.stretch)
			for (int d = 0; d < 3; d++)
			{
				gMin[d] = Math.min(gMin[d], Math.max(img.min(d), (long) Math.floor((q[d] - r * psf[d]) / vox[d])));
				gMax[d] = Math.max(gMax[d], Math.min(img.max(d), (long) Math.ceil((q[d] + r * psf[d]) / vox[d])));
			}
		final MovingBoxLineField<FloatType> f = MovingBoxLineField.fixed(core.sigma, core.bDownsample, core.dDownsampleSigma, core.oob,
				core.nThreads, img, gMin, gMax, core.getField().background());
		final StringBuilder sb = new StringBuilder("{\"min\":" + Arrays.toString(gMin) + ",\"dims\":[");
		for (int d = 0; d < 3; d++)
			sb.append(d > 0 ? "," : "").append(gMax[d] - gMin[d] + 1);
		sb.append("],\"v\":[");
		final StringBuilder sl = new StringBuilder();
		final long [] v = new long[3];
		final double [] h = new double[6], w = new double[3];
		final double [][] V = new double[3][3];
		boolean first = true;
		for (v[2] = gMin[2]; v[2] <= gMax[2]; v[2]++)
			for (v[1] = gMin[1]; v[1] <= gMax[1]; v[1]++)
				for (v[0] = gMin[0]; v[0] <= gMax[0]; v[0]++)
				{
					sb.append(first ? "" : ",").append(String.format(Locale.US, "%.4g", f.saliencyAtVoxel(v)));
					if(bEig)
					{
						f.hessianAtVoxel(v, h);
						bigtrace.linefield.SteerableLineFilter.eigenSym3(h, w, V);
						Arrays.sort(w);
						sl.append(first ? "" : ",").append(String.format(Locale.US, "%.4g,%.4g,%.4g", w[2], w[1], w[0]));
					}
					first = false;
				}
		f.release();
		sb.append("]");
		if(bEig)
			sb.append(",\"l\":[").append(sl).append("]");
		return sb.append("}").toString();
	}

	static String arr(final double [] a)
	{
		final StringBuilder sb = new StringBuilder("[");
		for (int d = 0; d < a.length; d++)
			sb.append(d > 0 ? "," : "").append(String.format(Locale.US, "%.4f", a[d]));
		return sb.append("]").toString();
	}

	/** points (first n coordinates of each) as a JSON array of arrays; n = 1 means 3 **/
	static String pts(final List<double[]> P, final int n)
	{
		final int m = n == 1 ? 3 : n;
		final StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < P.size(); i++)
			sb.append(i > 0 ? "," : "").append(arr(Arrays.copyOf(P.get(i), m)));
		return sb.append("]").toString();
	}
}
