package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import bigtrace.oneclick.OneClickCore;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import bigtrace.oneclick.MultiFilamentCases.Probe;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** For the kink limit: how sharply the trace turns, per step (the line directions of consecutive points, as the directionality
 * constraint dDirectionality sees it) and over windows of trace (the heading, chord over 1 SD, before and after each point,
 * WIN SDs apart), away from both ends of the trace (3 SDs). kinks.csv: one row per trace, the largest turn of each kind and where (SDs from the event).
 * Usage: KinkBench [-family ...] [-out dir] **/
public class KinkBench
{
	static final double SD = MultiFilamentCases.SD;
	static final double [] WIN = {1, 2, 4};

	public static void main(final String [] args) throws Exception
	{
		List<String> families = Arrays.asList("contact", "single", "crossing", "gap");
		String sOut = "kinks";
		for (int i = 0; i < args.length; i++)
		{
			if(args[i].equals("-out"))
				sOut = args[++i];
			else if(args[i].equals("-family"))
				families = Arrays.asList(args[++i].split(","));
		}
		new File(sOut).mkdirs();
		try (PrintWriter w = new PrintWriter(new File(sOut, "kinks.csv")))
		{
			w.println("family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,outcome,err_arc_sd,step_max_deg,step_at_sd,win1_deg,win1_at_sd,win2_deg,win2_at_sd,win4_deg,win4_at_sd");
			for (int ds = 0; ds < MultiFilamentCases.DATA.length; ds++)
				for (final MCase c : MultiFilamentCases.all(ds, families))
				{
					final ArrayImg<FloatType, FloatArray> clean = c.render(0);
					for (final double snr : new double [] {0, 3})
						for (int seed = 1; seed <= (snr > 0 ? 2 : 1); seed++)
						{
							final ArrayImg<FloatType, FloatArray> img = SyntheticCase.withNoise(clean, snr, (long) (snr * 1000 + seed * 17));
							final double [] vox = c.voxel(), psf = c.psf();
							final OneClickCore<FloatType> core = new OneClickCore<>();
							for (int d = 0; d < 3; d++)
							{
								core.sigma[d] = psf[d] / vox[d];
								core.voxelSize[d] = vox[d];
							}
							core.bTrigger = true;
							core.init();
							core.setInput(img);
							for (int k = 0; k < c.probes.size(); k++)
							{
								final Probe p = c.probes.get(k);
								final MultiFilamentBench.Result r = new MultiFilamentBench.Result();
								r.c = c;
								r.p = p;
								final List<double[]> pts = MultiFilamentBench.trace(core, c, p, r);
								if(pts.size() < 4)
									continue;
								MultiFilamentBench.score(c, p, pts, r);
								final int n = pts.size();
								final double [] arc = new double[n];
								for (int i = 1; i < n; i++)
									arc[i] = arc[i - 1] + Math.sqrt(MultiFilamentCases.d2(pts.get(i), pts.get(i - 1)));
								final SyntheticCase.Curve own = c.fils.get(p.fil).c;
								final double [] ev = own.p.get(own.indexAt(p.sEvent));
								int iE = 0;
								for (int i = 1; i < n; i++)
									if(MultiFilamentCases.d2(pts.get(i), ev) < MultiFilamentCases.d2(pts.get(iE), ev))
										iE = i;
								//per step: the angle between consecutive step directions (the chord of each step)
								double sMax = 0, sAt = Double.NaN;
								for (int i = 1; i < n - 1; i++)
								{
									if(arc[i] < 3 * SD || arc[n - 1] - arc[i] < 3 * SD)
										continue;
									final double a = angle(dir(pts.get(i - 1), pts.get(i)), dir(pts.get(i), pts.get(i + 1)));
									if(a > sMax)
									{
										sMax = a;
										sAt = (arc[i] - arc[iE]) / SD;
									}
								}
								final StringBuilder sb = new StringBuilder();
								for (final double wsd : WIN)
								{
									double wMax = 0, wAt = Double.NaN;
									for (int i = 0; i < n; i++)
									{
										if(arc[i] < 3 * SD || arc[n - 1] - arc[i] < 3 * SD)
											continue;
										final double [] tb = chordBack(pts, arc, i, wsd / 2), ta = chordAhead(pts, arc, i, wsd / 2);
										if(tb == null || ta == null)
											continue;
										final double a = angle(tb, ta);
										if(a > wMax)
										{
											wMax = a;
											wAt = (arc[i] - arc[iE]) / SD;
										}
									}
									sb.append(String.format(Locale.US, ",%.1f,%.2f", wMax, wAt));
								}
								w.println(String.format(Locale.US, "%s,%s,%.2f,%.2f,%s,%s,%.0f,%d,%d,%d,%s,%s,%.2f,%.1f,%.2f", c.family, c.config, c.p1, c.p2,
										c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[ds], snr, seed, k, p.fil, p.role, r.outcome, r.errArc, sMax, sAt) + sb);
							}
							core.release();
						}
					System.out.println(MultiFilamentCases.DATA[ds] + " " + c.name());
				}
		}
	}

	/** unit chord of 1 SD ending at the point WIN/2 back from i, and starting WIN/2 ahead **/
	static double [] chordBack(final List<double[]> P, final double [] arc, final int i, final double h)
	{
		int j1 = i;
		while (j1 > 0 && arc[i] - arc[j1] < h * SD)
			j1--;
		int j0 = j1;
		while (j0 > 0 && arc[j1] - arc[j0] < SD)
			j0--;
		if(arc[i] - arc[j0] < (h + 1) * SD - 0.5)
			return null;
		return dir(P.get(j0), P.get(j1));
	}

	static double [] chordAhead(final List<double[]> P, final double [] arc, final int i, final double h)
	{
		final int n = arc.length;
		int j0 = i;
		while (j0 < n - 1 && arc[j0] - arc[i] < h * SD)
			j0++;
		int j1 = j0;
		while (j1 < n - 1 && arc[j1] - arc[j0] < SD)
			j1++;
		if(arc[j1] - arc[i] < (h + 1) * SD - 0.5)
			return null;
		return dir(P.get(j0), P.get(j1));
	}

	static double [] dir(final double [] a, final double [] b)
	{
		final double [] t = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		final double nn = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
		for (int d = 0; d < 3; d++)
			t[d] /= nn;
		return t;
	}

	static double angle(final double [] a, final double [] b)
	{
		return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a[0] * b[0] + a[1] * b[1] + a[2] * b[2]))));
	}
}
