package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import bigtrace.linefield.MathBox;
import bigtrace.oneclick.OneClickCore;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import bigtrace.oneclick.MultiFilamentCases.Probe;
import bigtrace.oneclick.MultiFilamentCases.Role;
import bigtrace.oneclick.SyntheticCase.Curve;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** R4 of "Findings: multi filament resolver": the exits found by FOLLOW (R3: shell of R_SHELL PSF SDs at the separation point)
 * with everything a choice rule could use, so the rules can be compared offline.
 * <ul>
 * <li>probes.csv, one row per probe with a trigger: the entry state at the trigger point (position p0, heading t0 as the chord
 * over the last 2 SDs and t0l over the last 6 SDs, corrected brightness refT), the separation point ps and the heading there, the
 * filament the trace is on at ps, the labelled own exit (if any) and the background.</li>
 * <li>cands.csv, one row per exit: position, outward line direction (away from ps), saliency relative to the trace's,
 * orientation-corrected brightness (I - background) f(d) of the smoothed input, its label (filament, side) and its category:
 * own (the own exit), back (own filament behind the event), other (another filament), noise.</li>
 * </ul>
 * Usage: ExitChoiceBench [-family ...] [-data A,D2] [-snr 0,3] [-out dir] **/
public class ExitChoiceBench
{
	static final double SD = MultiFilamentCases.SD;
	static final double R_SHELL = 5;

	public static void main(final String [] args) throws Exception
	{
		List<String> families = Arrays.asList("crossing", "contact", "bundle", "kiss", "gap", "single");
		List<String> datas = Arrays.asList(MultiFilamentCases.DATA);
		double [] snrs = {0, 3};
		String sOut = "r4";
		for (int i = 0; i < args.length; i++)
		{
			switch(args[i])
			{
				case "-family": families = Arrays.asList(args[++i].split(",")); break;
				case "-data": datas = Arrays.asList(args[++i].split(",")); break;
				case "-snr": snrs = Arrays.stream(args[++i].split(",")).mapToDouble(Double::parseDouble).toArray(); break;
				case "-out": sOut = args[++i]; break;
				default: System.out.println("unknown option " + args[i]); return;
			}
		}
		new File(sOut).mkdirs();
		final long tStart = System.currentTimeMillis();
		try (PrintWriter w = new PrintWriter(new File(sOut, "probes.csv")); PrintWriter wc = new PrintWriter(new File(sOut, "cands.csv")))
		{
			final String key = "family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,outcome";
			w.println(key + ",trig_arc_sd,trig_why,follow_sd,p0x,p0y,p0z,t0x,t0y,t0z,t0lx,t0ly,t0lz,psx,psy,psz,tsx,tsy,tsz,refT,bg,"
					+ "ps_fil,ps_side,n_cand,own_found");
			wc.println(key + ",qx,qy,qz,dx,dy,dz,sal_rel,ic,fil_k,side,cat");
			for (int ds = 0; ds < MultiFilamentCases.DATA.length; ds++)
			{
				if(!datas.contains(MultiFilamentCases.DATA[ds]))
					continue;
				for (final MCase c : MultiFilamentCases.all(ds, families))
				{
					final ArrayImg<FloatType, FloatArray> clean = c.render(0);
					for (final double snr : snrs)
						for (int seed = 1; seed <= (snr > 0 ? 2 : 1); seed++)
						{
							final ArrayImg<FloatType, FloatArray> img = SyntheticCase.withNoise(clean, snr, (long) (snr * 1000 + seed * 17));
							runImage(c, img, snr, seed, w, wc);
						}
					w.flush();
					wc.flush();
					System.out.println(MultiFilamentCases.DATA[ds] + " " + c.name());
				}
			}
		}
		System.out.printf(Locale.US, "done, %.0f s%n", (System.currentTimeMillis() - tStart) / 1000.0);
	}

	static void runImage(final MCase c, final ArrayImg<FloatType, FloatArray> img, final double snr, final int seed, final PrintWriter w, final PrintWriter wc)
	{
		final double [] vox = c.voxel(), psf = c.psf();
		final double [] sig = {psf[0] / vox[0], psf[1] / vox[1], psf[2] / vox[2]};
		final OneClickCore<FloatType> core = new OneClickCore<>();
		final OneClickCore<FloatType> core2 = new OneClickCore<>();
		for (int d = 0; d < 3; d++)
		{
			core.sigma[d] = core2.sigma[d] = sig[d];
			core.voxelSize[d] = core2.voxelSize[d] = vox[d];
		}
		core.bTrigger = true;
		core.init();
		core.setInput(img);
		core2.init();
		core2.setInput(img);
		final WholeImageField<FloatType> whole = new WholeImageField<>(img, sig, MathBox.OutOfBounds.MODE, 2);
		core2.setField(whole);
		for (int k = 0; k < c.probes.size(); k++)
		{
			final Probe p = c.probes.get(k);
			if(p.role == Role.PARALLEL)
				continue;
			final MultiFilamentBench.Result r = new MultiFilamentBench.Result();
			r.c = c;
			r.p = p;
			final List<double[]> pts = MultiFilamentBench.trace(core, c, p, r);
			if(pts.size() < 2)
				continue;
			MultiFilamentBench.score(c, p, pts, r);
			final String key = String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,%s", c.family, c.config, c.p1, c.p2,
					c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role, r.outcome);
			probe(c, p, pts, r, core2, whole, key, w, wc);
		}
		core.release();
		core2.release();
	}

	static void probe(final MCase c, final Probe p, final List<double[]> pts, final MultiFilamentBench.Result r, final OneClickCore<FloatType> core2,
			final WholeImageField<FloatType> whole, final String key, final PrintWriter w, final PrintWriter wc)
	{
		final double [] psf = c.psf(), vox = c.voxel();
		final int n = pts.size();
		final double [] arc = new double[n];
		for (int i = 1; i < n; i++)
			arc[i] = arc[i - 1] + Math.sqrt(MultiFilamentCases.d2(pts.get(i), pts.get(i - 1)));
		final String [] why = {""};
		final int iT = ExitSearchBench.triggerIndex(r, arc, why);
		if(iT < 0)
			return;
		//labels as in R3
		final Curve own = c.fils.get(p.fil).c;
		final double [] ev = own.p.get(own.indexAt(p.sEvent));
		final double [] sRef = new double[c.fils.size()];
		for (int k = 0; k < c.fils.size(); k++)
		{
			final Curve f = c.fils.get(k).c;
			sRef[k] = k == p.fil ? p.sEvent : f.s.get(MultiFilamentCases.nearest(f, ev));
		}
		if(p.role == Role.SINGLE)
			sRef[p.fil] = own.s.get(MultiFilamentCases.nearest(own, pts.get(iT)));
		final int ownSide = p.sEvent > p.sClick ? 1 : -1;
		//saliency of the trace before the trigger
		final java.util.ArrayList<Double> sl = new java.util.ArrayList<>();
		final double [] vec = new double[3];
		for (int i = Math.max(0, iT - 10); i <= iT; i++)
			sl.add(whole.saliencyAndVectorAtVoxel(ExitSearchBench.voxel(pts.get(i), vox), vec));
		sl.sort(java.util.Comparator.naturalOrder());
		final double salRef = sl.get(sl.size() / 2);
		//entry state
		final double [] p0 = pts.get(iT);
		final double [] t0 = ExitSearchBench.heading(pts, arc, iT);
		final double [] t0l = chord(pts, arc, iT, 6);
		final double refT = ExitSearchBench.entryBrightness(r, iT);
		final double bg = whole.background();
		//separation point and the exits there
		final int iS = ExitSearchBench.separation(r, arc, iT);
		final double [] ps = pts.get(iS);
		final double [] ts = ExitSearchBench.heading(pts, arc, iS);
		final int [] psLab = ExitSearchBench.label(c, ps, sRef);
		final List<double[]> cand = ExitSearchBench.shell(c, whole, core2, ps, null, R_SHELL, false, pts.subList(0, iS + 1), salRef);
		int ownFound = 0;
		final StringBuilder rows = new StringBuilder();
		for (final double [] q : cand)
		{
			final int [] lab = ExitSearchBench.label(c, q, sRef);
			final String cat;
			if(p.role == Role.BRIDGE ? lab[0] == p.cont : (p.role != Role.END && lab[0] == p.fil && lab[1] == ownSide))
				cat = "own";
			else if(lab[0] < 0)
				cat = "noise";
			else if(lab[0] == p.fil || (p.role == Role.BRIDGE && c.fils.get(lab[0]).ownPath))
				cat = "back";
			else
				cat = "other";
			if(cat.equals("own"))
				ownFound = 1;
			//outward line direction (away from ps)
			final double [] d = {q[3], q[4], q[5]};
			if(d[0] * (q[0] - ps[0]) + d[1] * (q[1] - ps[1]) + d[2] * (q[2] - ps[2]) < 0)
				for (int j = 0; j < 3; j++)
					d[j] = -d[j];
			//orientation-corrected brightness, as FilamentTrigger
			final double i0 = whole.smoothedAt(new double [] {q[0] / vox[0], q[1] / vox[1], q[2] / vox[2]}) - bg;
			double f = 0;
			for (int j = 0; j < 3; j++)
				f += d[j] * d[j] / (psf[j] * psf[j]);
			final double ic = i0 * psf[0] * Math.sqrt(f);
			rows.append(key).append(String.format(Locale.US, ",%.3f,%.3f,%.3f,%.4f,%.4f,%.4f,%.3f,%.4g,%d,%d,%s%n", q[0], q[1], q[2], d[0], d[1], d[2],
					q[7] / salRef, ic, lab[0], lab[1], cat));
		}
		wc.print(rows);
		w.println(key + String.format(Locale.US, ",%.2f,%s,%.2f,%s,%s,%s,%s,%s,%.4g,%.4g,%d,%d,%d,%d", arc[iT] / SD, why[0], (arc[iS] - arc[iT]) / SD,
				v3(p0, "%.3f"), v3(t0, "%.4f"), v3(t0l, "%.4f"), v3(ps, "%.3f"), v3(ts, "%.4f"), refT, bg, psLab[0], psLab[1], cand.size(), ownFound));
	}

	/** unit chord over the last len SDs of trace up to point i **/
	static double [] chord(final List<double[]> pts, final double [] arc, final int i, final double len)
	{
		int j = i;
		while (j > 0 && arc[i] - arc[j] < len * SD)
			j--;
		final double [] a = pts.get(j), b = pts.get(i);
		final double [] t = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		final double nn = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
		if(nn > 0)
			for (int d = 0; d < 3; d++)
				t[d] /= nn;
		return t;
	}

	static String v3(final double [] v, final String fmt)
	{
		return String.format(Locale.US, fmt + "," + fmt + "," + fmt, v[0], v[1], v[2]);
	}
}
