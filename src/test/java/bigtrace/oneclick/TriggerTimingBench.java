package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import bigtrace.oneclick.OneClickCore;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import bigtrace.oneclick.MultiFilamentCases.Probe;
import bigtrace.oneclick.SyntheticCase.Curve;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** For "Findings: multi filament resolver" (R4): the three trigger signals along every trace of the R1 test set, to see which
 * one fires first and where, relative to the event (the trace point nearest to the event point on the own filament) and to the
 * other filaments. signals.csv, one row per trace point: arc length from the click and from the event (SDs), distance to the own
 * filament and to the nearest other filament (PSF SDs, per axis), mu1, A, B, and whether the trigger fired.
 * -perclick: the input set again before every probe (as one-click tracing); -tubeness, -onesided: the line measure (MultiFilamentBench).
 * Usage: TriggerTimingBench [-family ...] [-data A,D2] [-snr 0,3] [-out dir] [-perclick] [-tubeness|-onesided] **/
public class TriggerTimingBench
{
	static final double SD = MultiFilamentCases.SD;

	public static void main(final String [] args) throws Exception
	{
		List<String> families = Arrays.asList("crossing", "contact", "parallel", "bundle", "kiss", "gap", "single");
		List<String> datas = Arrays.asList(MultiFilamentCases.DATA);
		double [] snrs = {0, 3};
		String sOut = "timing";
		for (int i = 0; i < args.length; i++)
		{
			switch(args[i])
			{
				case "-family": families = Arrays.asList(args[++i].split(",")); break;
				case "-data": datas = Arrays.asList(args[++i].split(",")); break;
				case "-snr": snrs = Arrays.stream(args[++i].split(",")).mapToDouble(Double::parseDouble).toArray(); break;
				case "-out": sOut = args[++i]; break;
				case "-perclick": MultiFilamentBench.bPerClick = true; break;
				case "-mu1pow": MultiFilamentBench.dMu1Pow = Double.parseDouble(args[++i]); break;
				case "-tubeness": MultiFilamentBench.dTubeness = bigtrace.linefield.SteerableLineFilter.TUBENESS_ALPHA; break;
				case "-onesided": MultiFilamentBench.dTubeness = bigtrace.linefield.SteerableLineFilter.TUBENESS_ALPHA; bigtrace.linefield.SteerableLineFilter.bTubenessOneSided = true; break;
				default: System.out.println("unknown option " + args[i]); return;
			}
		}
		new File(sOut).mkdirs();
		final long tStart = System.currentTimeMillis();
		try (PrintWriter w = new PrintWriter(new File(sOut, "signals.csv")))
		{
			w.println("family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,outcome,err_arc_sd,i,arc_sd,rel_sd,nd_own,nd_other,mu1,A,B,fired");
			for (int ds = 0; ds < MultiFilamentCases.DATA.length; ds++)
			{
				if(!datas.contains(MultiFilamentCases.DATA[ds]))
					continue;
				for (final MCase c : MultiFilamentCases.all(ds, families))
				{
					final ArrayImg<FloatType, FloatArray> clean = c.render(0);
					for (final double snr : snrs)
						for (int seed = 1; seed <= (snr > 0 ? 2 : 1); seed++)
							runImage(c, SyntheticCase.withNoise(clean, snr, (long) (snr * 1000 + seed * 17)), snr, seed, w);
					w.flush();
					System.out.println(MultiFilamentCases.DATA[ds] + " " + c.name());
				}
			}
		}
		System.out.printf(Locale.US, "done, %.0f s%n", (System.currentTimeMillis() - tStart) / 1000.0);
	}

	static void runImage(final MCase c, final ArrayImg<FloatType, FloatArray> img, final double snr, final int seed, final PrintWriter w)
	{
		final double [] vox = c.voxel(), psf = c.psf();
		final OneClickCore<FloatType> core = new OneClickCore<>();
		for (int d = 0; d < 3; d++)
		{
			core.sigma[d] = psf[d] / vox[d];
			core.voxelSize[d] = vox[d];
		}
		core.bTrigger = true;
		core.dTubenessAlpha = MultiFilamentBench.dTubeness;
		core.trigger.MU1_POWER = MultiFilamentBench.dMu1Pow;
		core.init();
		core.setInput(img);
		for (int k = 0; k < c.probes.size(); k++)
		{
			final Probe p = c.probes.get(k);
			final MultiFilamentBench.Result r = new MultiFilamentBench.Result();
			r.c = c;
			r.p = p;
			if(MultiFilamentBench.bPerClick)
				core.setInput(img);
			final List<double[]> pts = MultiFilamentBench.trace(core, c, p, r);
			if(pts.size() < 2)
				continue;
			MultiFilamentBench.score(c, p, pts, r);
			final int n = pts.size();
			final double [] arc = new double[n];
			for (int i = 1; i < n; i++)
				arc[i] = arc[i - 1] + Math.sqrt(MultiFilamentCases.d2(pts.get(i), pts.get(i - 1)));
			//the event on the trace: the trace point nearest to the event point of the own filament
			final Curve own = c.fils.get(p.fil).c;
			final double [] ev = own.p.get(own.indexAt(p.sEvent));
			int iE = 0;
			for (int i = 1; i < n; i++)
				if(MultiFilamentCases.d2(pts.get(i), ev) < MultiFilamentCases.d2(pts.get(iE), ev))
					iE = i;
			final String key = String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,%s,%.2f", c.family, c.config, c.p1, c.p2,
					c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role, r.outcome, r.errArc);
			final StringBuilder sb = new StringBuilder();
			for (int i = 0; i < n; i++)
			{
				final double [] q = pts.get(i);
				final double dOwn = MultiFilamentCases.nd(q, own.p.get(MultiFilamentCases.nearest(own, q)), psf);
				double dOther = Double.NaN;
				for (int f = 0; f < c.fils.size(); f++)
				{
					if(f == p.fil)
						continue;
					final Curve o = c.fils.get(f).c;
					final double d = MultiFilamentCases.nd(q, o.p.get(MultiFilamentCases.nearest(o, q)), psf);
					if(Double.isNaN(dOther) || d < dOther)
						dOther = d;
				}
				final double [] g = r.sig[i];
				sb.append(key).append(String.format(Locale.US, ",%d,%.2f,%.2f,%.2f,%.2f,%.4f,%.4f,%.4f,%d%n", i, arc[i] / SD, (arc[i] - arc[iE]) / SD, dOwn, dOther,
						g[0], g[1], g[2], r.fired[i] ? 1 : 0));
			}
			w.print(sb);
		}
		core.release();
	}
}
