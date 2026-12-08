package bigtrace.oneclick;

import java.util.*;
import bigtrace.measure.CurveSDEstimate;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import net.imglib2.img.array.*;
import net.imglib2.img.basictypeaccess.array.*;
import net.imglib2.type.numeric.real.FloatType;

/** CurveSDEstimate on the single curves of MultiFilamentCases (A: PSF 2, 2, 2; D2: 2, 2, 6; SNR 0 and 3, seed 1), along the true
 * path and along the path traced by OneClickCore (probe 1), started from the PSF times the factor given (e.g. 0.7, 1.5). One CSV row
 * per curve to stdout; the report of the helix (SNR 3, traced) to stderr.
 * Usage: CurveSDBench factor > out.csv **/
public class CurveSDBench
{
	public static void main(final String [] a) throws Exception
	{
		final double guessF = Double.parseDouble(a[0]);
		System.out.println("ds,config,snr,path,n,curved,kept,sx,sy,sz,sxSE,sySE,szSE,constr,sxy,sz_iso,sxySE,sz_isoSE,eig3,ms");
		for (int ds = 0; ds < 2; ds++)
			for (final MCase c : MultiFilamentCases.all(ds, Arrays.asList("single")))
				for (final double snr : new double [] {0, 3})
				{
					final ArrayImg<FloatType, FloatArray> img = SyntheticCase.withNoise(c.render(0), snr, (long) (snr * 1000 + 17));
					final double [] psf = MultiFilamentCases.PSF[ds], vox = MultiFilamentCases.VOX[ds];
					final double [] guess = {psf[0] * guessF, psf[1] * guessF, psf[2] * guessF};
					for (int path = 0; path < 2; path++)
					{
						List<double[]> pts;
						if(path == 0)
							pts = c.fils.get(0).c.p;
						else
						{
							final OneClickCore<FloatType> core = new OneClickCore<>();
							for (int d = 0; d < 3; d++) { core.sigma[d] = psf[d] / vox[d]; core.voxelSize[d] = vox[d]; }
							core.init();
							core.setInput(img);
							final MultiFilamentBench.Result r = new MultiFilamentBench.Result(); r.c = c; r.p = c.probes.get(1);
							pts = MultiFilamentBench.trace(core, c, c.probes.get(1), r);
							core.release();
						}
						final CurveSDEstimate e = new CurveSDEstimate();
						final long t0 = System.nanoTime();
						e.estimate(img, vox, pts, guess);
						final long ms = (System.nanoTime() - t0) / 1000000;
						System.out.printf(Locale.US, "%s,%s,%.0f,%s,%d,%d,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%b,%.3f,%.3f,%.3f,%.3f,%.3g,%d%n",
								MultiFilamentCases.DATA[ds], c.config, snr, path == 0 ? "true" : "traced", e.nPoints, e.nCurved, e.nKept,
								e.sd[0], e.sd[1], e.sd[2], e.sdSE[0], e.sdSE[1], e.sdSE[2], e.bConstrained, e.sdIso[0], e.sdIso[1], e.sdIsoSE[0], e.sdIsoSE[1],
								e.normEig[2], ms);
						if(c.config.equals("helix") && snr == 3 && path == 1)
							System.err.println(e.report(vox));
					}
				}
		System.exit(0);
	}
}
