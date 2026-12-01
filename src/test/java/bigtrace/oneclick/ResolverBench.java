package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import bigtrace.math.FilamentResolver;
import bigtrace.math.OneClickCore;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import bigtrace.oneclick.MultiFilamentCases.Probe;
import bigtrace.oneclick.MultiFilamentCases.Role;
import bigtrace.oneclick.SyntheticCase.Curve;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** D0 of "Findings: one-click tracing on real data": the resolver built into OneClickCore (bResolve) on the R1 test set.
 * Every probe is traced with the resolver on; the first junction's decision is written with the arms labelled against the known
 * filaments as in JunctionBench (own, other, back, noise), for comparison with the bench's decisions (r8.py, trust the stepper),
 * and the whole trace is scored as in MultiFilamentBench.
 * decisions.csv: one row per probe (key as JunctionBench, det "all"). Usage: ResolverBench [-family ...] [-data A,D2] [-snr 0,3] [-out dir] **/
public class ResolverBench
{
	static final double SD = MultiFilamentCases.SD;

	public static void main(final String [] args) throws Exception
	{
		List<String> families = Arrays.asList("crossing", "contact", "bundle", "kiss", "gap", "single");
		List<String> datas = Arrays.asList(MultiFilamentCases.DATA);
		double [] snrs = {0, 3};
		String sOut = "d0";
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
		try (PrintWriter w = new PrintWriter(new File(sOut, "decisions.csv")))
		{
			w.println("family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,det,outcome,stop,points,wrong_sd,ms,n_dec,"
					+ "trig_arc_sd,trig_why,follow_sd,n_arms,arm_cats,stepper_cat,choice_cat,final_cat,kind,margin,trusted,dec_ms,sal_ref");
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
		core.bResolve = true;
		core.init();
		core.setInput(img);
		for (int k = 0; k < c.probes.size(); k++)
		{
			final Probe p = c.probes.get(k);
			if(p.role == Role.PARALLEL)
				continue;
			final MultiFilamentBench.Result r = new MultiFilamentBench.Result();
			r.c = c;
			r.p = p;
			final long t0 = System.nanoTime();
			final List<double[]> pts = MultiFilamentBench.trace(core, c, p, r);
			final double ms = (System.nanoTime() - t0) / 1e6;
			if(pts.size() < 2)
				continue;
			MultiFilamentBench.score(c, p, pts, r);
			final StringBuilder sb = new StringBuilder();
			sb.append(String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,all,%s,%s,%d,%.2f,%.1f,%d", c.family, c.config, c.p1, c.p2,
					c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role, r.outcome, r.stop, pts.size(),
					r.wrongSD, ms, core.decisions.size()));
			if(core.decisions.isEmpty())
				sb.append(",,,,,,,,,,,,,");
			else
			{
				final FilamentResolver.Decision dc = core.decisions.get(0);
				//labels as in JunctionBench
				final Curve own = c.fils.get(p.fil).c;
				final double [] ev = own.p.get(own.indexAt(p.sEvent));
				final double [] sRef = new double[c.fils.size()];
				for (int j = 0; j < c.fils.size(); j++)
				{
					final Curve f = c.fils.get(j).c;
					sRef[j] = j == p.fil ? p.sEvent : f.s.get(MultiFilamentCases.nearest(f, ev));
				}
				if(p.role == Role.SINGLE)
					sRef[p.fil] = own.s.get(MultiFilamentCases.nearest(own, dc.p0));
				final int ownSide = p.sEvent > p.sClick ? 1 : -1;
				final String [] cats = new String[dc.arms.size()];
				for (int j = 0; j < cats.length; j++)
					cats[j] = cat(c, p, dc.arms.get(j), sRef, ownSide);
				final String choice = dc.choice >= 0 ? cats[dc.choice] : dc.bridge != null ? cat(c, p, dc.bridge, sRef, ownSide) : "stop";
				final String fin;
				switch (dc.kind)
				{
					case KEEP: case ARM: fin = cats[dc.arm]; break;
					case BRIDGE: fin = cat(c, p, dc.bridge, sRef, ownSide); break;
					default: fin = "stop";
				}
				sb.append(String.format(Locale.US, ",%.2f,%s,%.2f,%d,%s,%s,%s,%s,%s,%.3f,%d,%.1f,%.5g", dc.arcTrig / SD,
						dc.why, dc.arcFollow / SD, dc.arms.size(), String.join(" ", cats),
						dc.stepperArm >= 0 ? cats[dc.stepperArm] : "", choice, fin, dc.kind, dc.margin, dc.trusted ? 1 : 0, dc.ms, dc.salRef));
			}
			w.println(sb);
		}
		core.release();
	}

	static String cat(final MCase c, final Probe p, final double [] q, final double [] sRef, final int ownSide)
	{
		final int [] lab = ExitSearchBench.label(c, q, sRef);
		if(p.role == Role.BRIDGE ? lab[0] == p.cont : (p.role != Role.END && lab[0] == p.fil && lab[1] == ownSide))
			return "own";
		if(lab[0] < 0)
			return "noise";
		if(lab[0] == p.fil || (p.role == Role.BRIDGE && c.fils.get(lab[0]).ownPath))
			return "back";
		return "other";
	}
}
