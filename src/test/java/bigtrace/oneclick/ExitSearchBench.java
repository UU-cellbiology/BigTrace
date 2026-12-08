package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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

/** R3 of "Findings: multi filament resolver": where the trigger (FilamentTrigger) fires on a trace of the R1 test set,
 * how two strategies find the exits.
 * <ul>
 * <li>Half shell (HALF): line points on a half shell of radius R PSF SDs ahead of the heading at the trigger point
 * (distance scaled per axis; saliency at least SAL_FRAC of the trace's, line direction within 45 deg of radial),
 * merged within 1.5 SDs; from each, a back-trace (one-click stepping) towards the trigger point, up to R + 4 SDs:
 * it connects if it comes within 1 SD of the trace before the trigger point. As one-click tracing before the remake.</li>
 * <li>Follow (FOLLOW): the trace goes on (as it is) to the separation point, the first point after the trigger from which the
 * trigger stays quiet for 2 SDs (or the end of the trace); exits = line points on a full shell of radius R around it,
 * away from the path traced so far (more than 2 SDs).</li>
 * </ul>
 * Every exit is labelled by the filament it lies on (within 1.5 SDs) and the side of the event on it; the own exit is the own
 * filament beyond the event in the direction of travel (BRIDGE: the continuation; END: none).
 * Usage: ExitSearchBench [-family ...] [-data A,D2] [-snr 0,3] [-out dir] **/
public class ExitSearchBench
{
	static final double SD = MultiFilamentCases.SD;
	static final double ON = 1.5;
	static final double SAL_FRAC = 0.5;
	static final double [] R_HALF = {3, 6, 9};
	static final double [] R_FOLLOW = {3, 5};

	public static void main(final String [] args) throws Exception
	{
		List<String> families = Arrays.asList("crossing", "contact", "bundle", "kiss", "gap", "single");
		List<String> datas = Arrays.asList(MultiFilamentCases.DATA);
		double [] snrs = {0, 3};
		String sOut = "r3";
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
		final long t0 = System.currentTimeMillis();
		try (PrintWriter w = new PrintWriter(new File(sOut, "exits.csv")); PrintWriter wc = new PrintWriter(new File(sOut, "candidates.csv")))
		{
			final String key = "family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,outcome";
			w.println(key + ",trig_arc_sd,trig_why,caught,strategy,radius,follow_sd,n_cand,own_found,own_connect,n_other_arms,other_connect,n_noise,noise_connect,ms");
			wc.println(key + ",strategy,radius,fil_k,side,nd,sal_rel,connect");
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
		System.out.printf(Locale.US, "done, %.0f s%n", (System.currentTimeMillis() - t0) / 1000.0);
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
			final String key = String.format(Locale.US, "%s,%s,%g,%g,%s,%s,%g,%d,%d,%d,%s,%s", c.family, c.config, c.p1, c.p2, c.variant,
					MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role, r.outcome);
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
		//the trigger point: the first firing after 3 SDs, else the stall at the end
		int iT = -1;
		for (int i = 0; i < n; i++)
			if(arc[i] >= 3 * SD && r.fired[i])
			{
				iT = i;
				break;
			}
		String why = iT >= 0 ? r.why[iT] : "";
		if(iT < 0 && (r.stop.equals("NO_LINE_POINT") || r.stop.equals("DIRECTION")))
		{
			iT = n - 1;
			why = "stall";
		}
		if(iT < 0)
		{
			w.println(key + String.format(Locale.US, ",NaN,none,%d,none,0,NaN,0,0,0,0,0,0,0,0", r.caught));
			return;
		}
		//reference points on each filament: the point nearest to the own event
		final Curve own = c.fils.get(p.fil).c;
		final double [] ev = own.p.get(own.indexAt(p.sEvent));
		final double [] sRef = new double[c.fils.size()];
		for (int k = 0; k < c.fils.size(); k++)
		{
			final Curve f = c.fils.get(k).c;
			sRef[k] = k == p.fil ? p.sEvent : f.s.get(MultiFilamentCases.nearest(f, ev));
		}
		final int ownSide = p.sEvent > p.sClick ? 1 : -1;
		//an isolated filament: the exit is the own filament beyond the trigger point
		if(p.role == Role.SINGLE)
			sRef[p.fil] = own.s.get(MultiFilamentCases.nearest(own, pts.get(iT)));
		//saliency of the trace (median over the last 10 points before the trigger, whole-image field)
		final ArrayList<Double> sl = new ArrayList<>();
		final double [] vec = new double[3];
		for (int i = Math.max(0, iT - 10); i <= iT; i++)
			sl.add(whole.saliencyAndVectorAtVoxel(voxel(pts.get(i), vox), vec));
		sl.sort(Comparator.naturalOrder());
		final double salRef = sl.get(sl.size() / 2);
		final List<double[]> hist = pts.subList(0, iT + 1);
		final double [] p0 = pts.get(iT);
		final double [] t0 = heading(pts, arc, iT);
		//HALF
		for (final double R : R_HALF)
		{
			final long tS = System.nanoTime();
			final List<double[]> cand = shell(c, whole, core2, p0, t0, R, true, null, salRef);
			final Tally tl = new Tally();
			for (final double [] q : cand)
			{
				final int [] lab = label(c, q, sRef);
				final int con = backTrace(core2, c, q, p0, hist, R) ? 1 : 0;
				tl.add(c, p, lab, ownSide, con);
				wc.println(key + String.format(Locale.US, ",half,%g,%d,%d,%.2f,%.3f,%d", R, lab[0], lab[1], q[6], q[7] / salRef, con));
			}
			w.println(key + String.format(Locale.US, ",%.2f,%s,%d,half,%g,NaN,%s,%.1f", arc[iT] / SD, why, r.caught, R, tl.row(), (System.nanoTime() - tS) / 1e6));
		}
		//FOLLOW
		final int iS = separation(r, arc, iT);
		final double [] ps = pts.get(iS);
		final List<double[]> past = pts.subList(0, iS + 1);
		for (final double R : R_FOLLOW)
		{
			final long tS = System.nanoTime();
			final List<double[]> cand = shell(c, whole, core2, ps, null, R, false, past, salRef);
			final Tally tl = new Tally();
			for (final double [] q : cand)
			{
				final int [] lab = label(c, q, sRef);
				tl.add(c, p, lab, ownSide, -1);
				wc.println(key + String.format(Locale.US, ",follow,%g,%d,%d,%.2f,%.3f,-1", R, lab[0], lab[1], q[6], q[7] / salRef));
			}
			w.println(key + String.format(Locale.US, ",%.2f,%s,%d,follow,%g,%.2f,%s,%.1f", arc[iT] / SD, why, r.caught, R, (arc[iS] - arc[iT]) / SD, tl.row(),
					(System.nanoTime() - tS) / 1e6));
		}
	}

	/** FOLLOW: the separation point, the first point after the trigger point iT from which, for 2 SDs, mu1 and A are quiet and the
	 * brightness is back below B_MIN times the reference frozen at the trigger (the entry state); else the last point **/
	static int separation(final MultiFilamentBench.Result r, final double [] arc, final int iT)
	{
		final int n = arc.length;
		return separation(r, arc, iT, entryBrightness(r, iT), n);
	}

	/** the corrected brightness reference at the trigger point (trailing median), else the median before it **/
	static double entryBrightness(final MultiFilamentBench.Result r, final int iT)
	{
		double refT = r.sig[iT][4];
		if(Double.isNaN(refT))
		{
			final ArrayList<Double> b = new ArrayList<>();
			for (int i = 0; i < iT; i++)
				if(!Double.isNaN(r.sig[i][3]))
					b.add(r.sig[i][3]);
			b.sort(Comparator.naturalOrder());
			refT = b.isEmpty() ? Double.NaN : b.get(b.size() / 2);
		}
		return refT;
	}

	static int separation(final MultiFilamentBench.Result r, final double [] arc, final int iT, final double refT, final int n)
	{
		final boolean [] quiet = new boolean[n];
		for (int i = 0; i < n; i++)
		{
			final double [] g = r.sig[i];
			quiet[i] = !(g[0] < 0.94) && !(g[1] > 0.20) && !(g[3] / refT > 1.25);
		}
		for (int i = iT + 1; i < n; i++)
		{
			if(!quiet[i])
				continue;
			int j = i;
			while (j < n && quiet[j] && arc[j] - arc[i] < 2 * SD)
				j++;
			if(j >= n || arc[j] - arc[i] >= 2 * SD)
				return i;
			i = j;
		}
		return n - 1;
	}

	/** the trigger point: the first firing after 3 SDs, else the stall at the end (-1: none); why[0] gets the reason **/
	static int triggerIndex(final MultiFilamentBench.Result r, final double [] arc, final String [] why)
	{
		final int n = arc.length;
		for (int i = 0; i < n; i++)
			if(arc[i] >= 3 * SD && r.fired[i])
			{
				why[0] = r.why[i];
				return i;
			}
		if(r.stop.equals("NO_LINE_POINT") || r.stop.equals("DIRECTION"))
		{
			why[0] = "stall";
			return n - 1;
		}
		return -1;
	}

	/** counts of the exits found **/
	static class Tally
	{
		int nCand, ownFound, ownConnect = -1, nNoise, noiseConnect, otherConnect;
		final ArrayList<String> otherArms = new ArrayList<>();

		void add(final MCase c, final Probe p, final int [] lab, final int ownSide, final int con)
		{
			nCand++;
			final boolean bOwn = p.role == Role.BRIDGE ? lab[0] == p.cont : (p.role != Role.END && lab[0] == p.fil && lab[1] == ownSide);
			if(bOwn)
			{
				ownFound = 1;
				if(con >= 0)
					ownConnect = Math.max(ownConnect, con);
			}
			else if(lab[0] < 0)
			{
				nNoise++;
				if(con > 0)
					noiseConnect++;
			}
			else if(lab[0] != p.fil && !(p.role == Role.BRIDGE && c.fils.get(lab[0]).ownPath))
			{
				final String a = lab[0] + ":" + lab[1];
				if(!otherArms.contains(a))
					otherArms.add(a);
				if(con > 0)
					otherConnect++;
			}
		}

		String row()
		{
			return String.format(Locale.US, "%d,%d,%d,%d,%d,%d,%d", nCand, ownFound, ownConnect, otherArms.size(), otherConnect, nNoise, noiseConnect);
		}
	}

	/** line points on a shell of radius R (PSF SDs, scaled per axis) around x0 (physical): ahead of t (half) or away from the path
	 * (more than 2 SDs from it); saliency >= SAL_FRAC salRef, line direction within 45 deg of radial; merged within 1.5 SDs keeping the
	 * most salient. Each: {x, y, z (physical), tx, ty, tz, distance from x0 (SDs), saliency} **/
	static List<double[]> shell(final MCase c, final WholeImageField<FloatType> whole, final OneClickCore<FloatType> core2, final double [] x0,
			final double [] t, final double R, final boolean half, final List<double[]> path, final double salRef)
	{
		final double [] psf = c.psf(), vox = c.voxel();
		final long [] dims = c.dims();
		final long [] lo = new long[3], hi = new long[3];
		for (int d = 0; d < 3; d++)
		{
			lo[d] = Math.max(0, (long) Math.floor((x0[d] - (R + 1) * psf[d]) / vox[d]));
			hi[d] = Math.min(dims[d] - 1, (long) Math.ceil((x0[d] + (R + 1) * psf[d]) / vox[d]));
		}
		final ArrayList<double[]> all = new ArrayList<>();
		final long [] v = new long[3];
		final OneClickCore.LinePoint lp = new OneClickCore.LinePoint();
		for (v[2] = lo[2]; v[2] <= hi[2]; v[2]++)
			for (v[1] = lo[1]; v[1] <= hi[1]; v[1]++)
				for (v[0] = lo[0]; v[0] <= hi[0]; v[0]++)
				{
					final double [] x = {v[0] * vox[0], v[1] * vox[1], v[2] * vox[2]};
					final double dn = MultiFilamentCases.nd(x, x0, psf);
					if(Math.abs(dn - R) > 0.5)
						continue;
					final double [] r = {x[0] - x0[0], x[1] - x0[1], x[2] - x0[2]};
					if(half && r[0] * t[0] + r[1] * t[1] + r[2] * t[2] <= 0)
						continue;
					final double s = whole.saliencyAtVoxel(v);
					if(!(s >= SAL_FRAC * salRef))
						continue;
					if(!core2.linePoint(v, lp))
						continue;
					final double rn = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
					if(Math.abs(lp.t[0] * r[0] + lp.t[1] * r[1] + lp.t[2] * r[2]) / rn < Math.cos(Math.toRadians(45)))
						continue;
					final double [] xl = {lp.x[0] * vox[0], lp.x[1] * vox[1], lp.x[2] * vox[2]};
					if(path != null)
					{
						boolean near = false;
						for (final double [] q : path)
							if(MultiFilamentCases.nd(q, xl, psf) <= 2)
							{
								near = true;
								break;
							}
						if(near)
							continue;
					}
					all.add(new double [] {xl[0], xl[1], xl[2], lp.t[0], lp.t[1], lp.t[2], dn, s});
				}
		all.sort((a, b) -> Double.compare(b[7], a[7]));
		final ArrayList<double[]> out = new ArrayList<>();
		for (final double [] q : all)
		{
			boolean close = false;
			for (final double [] o : out)
				if(MultiFilamentCases.nd(q, o, psf) <= 1.5)
				{
					close = true;
					break;
				}
			if(!close)
				out.add(q);
		}
		return out;
	}

	/** {filament index or -1, side of the reference point on it (+1 / -1)} **/
	static int [] label(final MCase c, final double [] q, final double [] sRef)
	{
		int best = -1;
		double dBest = ON;
		double sBest = 0;
		for (int k = 0; k < c.fils.size(); k++)
		{
			final Curve f = c.fils.get(k).c;
			final int j = MultiFilamentCases.nearest(f, q);
			final double d = MultiFilamentCases.nd(q, f.p.get(j), c.psf());
			if(d <= dBest)
			{
				dBest = d;
				best = k;
				sBest = f.s.get(j);
			}
		}
		return new int [] {best, best < 0 ? 0 : (sBest >= sRef[best] ? 1 : -1)};
	}

	/** one-click stepping from the line point q towards x0, up to R + 4 SDs: true if it comes within 1 SD of the trace (hist) **/
	static boolean backTrace(final OneClickCore<FloatType> core2, final MCase c, final double [] q, final double [] x0, final List<double[]> hist,
			final double R)
	{
		final double [] psf = c.psf(), vox = c.voxel();
		final double [] d0 = {q[3], q[4], q[5]};
		if(d0[0] * (x0[0] - q[0]) + d0[1] * (x0[1] - q[1]) + d0[2] * (x0[2] - q[2]) < 0)
			for (int d = 0; d < 3; d++)
				d0[d] = -d0[d];
		core2.clearTrace();
		core2.begin(new double [] {q[0] / vox[0], q[1] / vox[1], q[2] / vox[2]}, d0);
		double a = 0;
		double [] prev = {q[0], q[1], q[2]};
		double [] s;
		int steps = 0;
		while ((s = core2.step()) != null && steps++ < 400)
		{
			final double [] x = {s[0] * vox[0], s[1] * vox[1], s[2] * vox[2]};
			a += Math.sqrt(MultiFilamentCases.d2(x, prev));
			prev = x;
			for (int i = hist.size() - 1; i >= 0; i--)
				if(MultiFilamentCases.nd(hist.get(i), x, psf) <= 1)
					return true;
			if(a > (R + 4) * SD)
				break;
		}
		return false;
	}

	/** heading at point i: the chord over the last 2 SDs of trace **/
	static double [] heading(final List<double[]> pts, final double [] arc, final int i)
	{
		int j = i;
		while (j > 0 && arc[i] - arc[j] < 2 * SD)
			j--;
		final double [] a = pts.get(j), b = pts.get(i);
		final double [] t = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		final double nn = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
		if(nn > 0)
			for (int d = 0; d < 3; d++)
				t[d] /= nn;
		return t;
	}

	static long [] voxel(final double [] x, final double [] vox)
	{
		return new long [] {Math.round(x[0] / vox[0]), Math.round(x[1] / vox[1]), Math.round(x[2] / vox[2])};
	}
}
