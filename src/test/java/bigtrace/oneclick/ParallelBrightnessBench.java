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

/** R7 of "Findings: multi filament resolver": the orientation-corrected brightness (FilamentTrigger.ic) along traces of parallel
 * pairs and of single straight filaments, to see whether an absolute single-filament reference flags a trace that runs on two
 * filaments at once. brightness.csv: one row per trace, the median corrected brightness away from both ends (more than 3 SDs).
 * Usage: ParallelBrightnessBench [-out dir] **/
public class ParallelBrightnessBench
{
	public static void main(final String [] args) throws Exception
	{
		String sOut = "r7";
		for (int i = 0; i < args.length; i++)
			if(args[i].equals("-out"))
				sOut = args[++i];
		new File(sOut).mkdirs();
		try (PrintWriter w = new PrintWriter(new File(sOut, "brightness.csv")))
		{
			w.println("family,config,p1,dataset,snr,seed,probe,outcome,n,ic_median,ic_q25,ic_q75");
			for (int ds = 0; ds < MultiFilamentCases.DATA.length; ds++)
				for (final MCase c : MultiFilamentCases.all(ds, Arrays.asList("parallel", "single")))
				{
					if(c.family.equals("single") && !c.config.startsWith("straight"))
						continue;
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
								final double [] v = new double[n];
								int m = 0;
								for (int i = 0; i < n; i++)
									if(arc[i] > 3 * MultiFilamentCases.SD && arc[n - 1] - arc[i] > 3 * MultiFilamentCases.SD && !Double.isNaN(r.sig[i][3]))
										v[m++] = r.sig[i][3];
								if(m < 3)
									continue;
								final double [] s = Arrays.copyOf(v, m);
								Arrays.sort(s);
								w.println(String.format(Locale.US, "%s,%s,%.2f,%s,%.0f,%d,%d,%s,%d,%.4g,%.4g,%.4g", c.family, c.config, c.p1, MultiFilamentCases.DATA[ds], snr, seed, k,
										r.outcome, m, s[m / 2], s[m / 4], s[3 * m / 4]));
							}
							core.release();
						}
					System.out.println(MultiFilamentCases.DATA[ds] + " " + c.name());
				}
		}
	}
}
