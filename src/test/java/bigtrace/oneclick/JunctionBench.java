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

/** R5 of "Findings: multi filament resolver": all the arms of a junction, with their curvature, for the joint assignment.
 * <ul>
 * <li>The junction region is the tube of radius R_TUBE PSF SDs around the trace from the trigger point to the separation
 * point (R3, FOLLOW). Its arms are the line points on the tube's surface (distance to the nearest point of the stretch within
 * 0.5 SD of R_TUBE; saliency at least SAL_FRAC of the trace's; line direction within 45 deg of the outward normal), away from the
 * trace before the trigger (more than 2 SDs), merged within 1.5 SDs. So the other filament's arms are found both where it enters
 * and where it leaves the merged stretch.</li>
 * <li>Each arm is traced outward (one-click stepping on the whole-image field) for up to CURV_LEN SDs; its curvature vector
 * (outward parametrisation) is (t2 - t1) / s, t1 and t2 the unit chords over the first and the last 2 SDs, s the arc between
 * their middles. The entry arm's curvature is measured the same way on the trace before the trigger, going backwards.</li>
 * </ul>
 * probes.csv (entry state, as ExitChoiceBench, plus the entry curvature) and arms.csv (one row per arm).
 * Usage: JunctionBench [-family ...] [-data A,D2] [-snr 0,3] [-out dir] **/
public class JunctionBench
{
	static final double SD = MultiFilamentCases.SD;
	static final double R_TUBE = 5;
	static final double SAL_FRAC = 0.5;
	static final double CURV_LEN = 6;
	/** trace backwards from the click for this many SDs (-noback: off) **/
	static final double BACK_LEN = R_TUBE + 3;
	static boolean bBackward = true;
	/** detector sets: the trigger fires on any of the listed signals (mu1 < 0.94, A > 0.20, B > 1.25); stalls always **/
	static String [] DETS = {"all", "A", "mu1", "B", "A+mu1", "A+B", "mu1+B"};
	/** the entry is taken this many SDs of trace before the trigger point (-eback) **/
	static double E_BACK = 0;
	/** apply E_BACK only when the trigger is not A (A fires before the merge bends the trace; -ebacknota) **/
	static boolean E_BACK_NOT_A = false;
	/** R6: also write the bridge candidates (cone.csv): line points ahead of the separation point, within CONE_DEG of the entry
	 * heading and CONE_LEN SDs, line direction within CONE_BETA of it, saliency at least CONE_SAL of the trace's (-cone) **/
	static PrintWriter coneOut = null;
	static boolean bCone = false;
	static final double CONE_DEG = 45, CONE_LEN = 25, CONE_BETA = 60, CONE_SAL = 0.3;

	/** the trigger point for a detector set: the first firing after 3 SDs, else the stall at the end (-1: none) **/
	static int triggerIndex(final MultiFilamentBench.Result r, final double [] arc, final String det, final String [] why)
	{
		final boolean all = det.equals("all");
		final List<String> ds = Arrays.asList(det.split("\\+"));
		final boolean useMu = all || ds.contains("mu1"), useA = all || ds.contains("A"), useB = all || ds.contains("B");
		for (int i = 0; i < arc.length; i++)
		{
			if(arc[i] < 3 * SD)
				continue;
			final double [] g = r.sig[i];
			final StringBuilder sb = new StringBuilder();
			if(useMu && g[0] < 0.94)
				sb.append("mu1");
			if(useA && g[1] > 0.20)
				sb.append(sb.length() > 0 ? "+A" : "A");
			if(useB && g[2] > 1.25)
				sb.append(sb.length() > 0 ? "+B" : "B");
			if(sb.length() > 0)
			{
				why[0] = sb.toString();
				return i;
			}
		}
		if(r.stop.equals("NO_LINE_POINT") || r.stop.equals("DIRECTION"))
		{
			why[0] = "stall";
			return arc.length - 1;
		}
		return -1;
	}

	public static void main(final String [] args) throws Exception
	{
		List<String> families = Arrays.asList("crossing", "contact", "bundle", "kiss", "gap", "single");
		List<String> datas = Arrays.asList(MultiFilamentCases.DATA);
		double [] snrs = {0, 3};
		String sOut = "r5";
		for (int i = 0; i < args.length; i++)
		{
			switch(args[i])
			{
				case "-family": families = Arrays.asList(args[++i].split(",")); break;
				case "-data": datas = Arrays.asList(args[++i].split(",")); break;
				case "-snr": snrs = Arrays.stream(args[++i].split(",")).mapToDouble(Double::parseDouble).toArray(); break;
				case "-out": sOut = args[++i]; break;
				case "-noback": bBackward = false; break;
				case "-dets": DETS = args[++i].split(","); break;
				case "-eback": E_BACK = Double.parseDouble(args[++i]); break;
				case "-ebacknota": E_BACK = Double.parseDouble(args[++i]); E_BACK_NOT_A = true; break;
				case "-cone": bCone = true; break;
				default: System.out.println("unknown option " + args[i]); return;
			}
		}
		new File(sOut).mkdirs();
		if(bCone)
			coneOut = new PrintWriter(new File(sOut, "cone.csv"));
		final long tStart = System.currentTimeMillis();
		try (PrintWriter w = new PrintWriter(new File(sOut, "probes.csv")); PrintWriter wc = new PrintWriter(new File(sOut, "arms.csv")))
		{
			final String key = "family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,outcome,det";
			w.println(key + ",trig_arc_sd,trig_why,follow_sd,p0x,p0y,p0z,t0x,t0y,t0z,kEx,kEy,kEz,kE_len,psx,psy,psz,refT,ps_fil,ps_side,n_arms,own_found,ms,err_arc_sd,ab_seen,stalled");
			wc.println(key + ",qx,qy,qz,dx,dy,dz,kx,ky,kz,k_len,sal_rel,ic,fil_k,side,cat,on_trace");
			if(coneOut != null)
				coneOut.println(key + ",qx,qy,qz,dx,dy,dz,dist_sd,alpha,beta,sal_rel,ic,fil_k,side,cat");
			for (int ds = 0; ds < MultiFilamentCases.DATA.length; ds++)
			{
				if(!datas.contains(MultiFilamentCases.DATA[ds]))
					continue;
				for (final MCase c : MultiFilamentCases.all(ds, families))
				{
					final ArrayImg<FloatType, FloatArray> clean = c.render(0);
					for (final double snr : snrs)
						for (int seed = 1; seed <= (snr > 0 ? 2 : 1); seed++)
							runImage(c, SyntheticCase.withNoise(clean, snr, (long) (snr * 1000 + seed * 17)), snr, seed, w, wc);
					w.flush();
					wc.flush();
					System.out.println(MultiFilamentCases.DATA[ds] + " " + c.name());
				}
			}
		}
		if(coneOut != null)
			coneOut.close();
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
			for (final String det : DETS)
				probe(c, p, pts, r, core2, whole, key + "," + det, det, w, wc);
		}
		core.release();
		core2.release();
	}

	static void probe(final MCase c, final Probe p, final List<double[]> pts, final MultiFilamentBench.Result r, final OneClickCore<FloatType> core2,
			final WholeImageField<FloatType> whole, final String key, final String det, final PrintWriter w, final PrintWriter wc)
	{
		final double [] psf = c.psf(), vox = c.voxel();
		final int n = pts.size();
		final double [] arc = new double[n];
		for (int i = 1; i < n; i++)
			arc[i] = arc[i - 1] + Math.sqrt(MultiFilamentCases.d2(pts.get(i), pts.get(i - 1)));
		final String [] why = {""};
		final int iTrig = triggerIndex(r, arc, det, why);
		if(iTrig < 0)
			return;
		//the entry: E_BACK SDs of trace before the trigger point (not before the first point)
		int iE = iTrig;
		final double eBack = E_BACK_NOT_A && why[0].contains("A") ? 0 : E_BACK;
		while (iE > 0 && arc[iTrig] - arc[iE] < eBack * SD)
			iE--;
		final int iT = iE;
		final long tS = System.nanoTime();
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
		final ArrayList<Double> sl = new ArrayList<>();
		final double [] vec = new double[3];
		for (int i = Math.max(0, iT - 10); i <= iT; i++)
			sl.add(whole.saliencyAndVectorAtVoxel(ExitSearchBench.voxel(pts.get(i), vox), vec));
		sl.sort(Comparator.naturalOrder());
		final double salRef = sl.get(sl.size() / 2);
		//entry state and its curvature (outward = backwards along the trace)
		final double [] p0 = pts.get(iT);
		final double [] t0 = ExitSearchBench.heading(pts, arc, iT);
		//the filament behind the click: traced backwards from the start, so the entry is known at least BACK_LEN SDs back
		final List<double[]> behind = new ArrayList<>();
		if(bBackward)
		{
			int j = 0;
			while (j < n - 1 && arc[j] < 2 * SD)
				j++;
			final double [] t1 = unit(pts.get(j), pts.get(0));
			final List<double[]> bt = outward(core2, c, pts.get(0), t1, BACK_LEN);
			behind.addAll(bt.subList(1, bt.size()));
		}
		final List<double[]> back = new ArrayList<>();
		for (int i = iT; i >= 0 && arc[iT] - arc[i] <= CURV_LEN * SD; i--)
			back.add(pts.get(i));
		double ab = arc[iT];
		for (int i = 0; i < behind.size() && ab <= CURV_LEN * SD; i++)
		{
			ab += Math.sqrt(MultiFilamentCases.d2(behind.get(i), back.get(back.size() - 1)));
			back.add(behind.get(i));
		}
		final double [] kE = curvature(back);
		final double refT = ExitSearchBench.entryBrightness(r, iT);
		final double bg = whole.background();
		//the stretch and its arms
		final int iS = ExitSearchBench.separation(r, arc, iTrig);
		final List<double[]> stretch = pts.subList(iT, iS + 1);
		final List<double[]> before = new ArrayList<>(pts.subList(0, iT));
		before.addAll(behind);
		final List<double[]> arms = tube(c, whole, core2, stretch, before, salRef);
		int ownFound = 0;
		final StringBuilder rows = new StringBuilder();
		for (final double [] q : arms)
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
			final double [] d = {q[3], q[4], q[5]};
			//curvature: trace outward
			final List<double[]> out = outward(core2, c, q, d);
			final double [] kq = curvature(out);
			final double i0 = whole.smoothedAt(new double [] {q[0] / vox[0], q[1] / vox[1], q[2] / vox[2]}) - bg;
			double f = 0;
			for (int j = 0; j < 3; j++)
				f += d[j] * d[j] / (psf[j] * psf[j]);
			final double ic = i0 * psf[0] * Math.sqrt(f);
			rows.append(key).append(String.format(Locale.US, ",%.3f,%.3f,%.3f,%.4f,%.4f,%.4f,%.5f,%.5f,%.5f,%.2f,%.3f,%.4g,%d,%d,%s%n", q[0], q[1], q[2], d[0], d[1], d[2],
					kq[0], kq[1], kq[2], kq[3], q[7] / salRef, ic, lab[0], lab[1], cat)).setLength(rows.length() - System.lineSeparator().length());
			//the stepper's own way out: the arm lies on the trace beyond the separation point
			boolean onTrace = false;
			for (int i = iS; i < n && !onTrace; i++)
				if(MultiFilamentCases.nd(pts.get(i), q, psf) <= 2)
					onTrace = true;
			rows.append(onTrace ? ",1" : ",0").append(System.lineSeparator());
		}
		wc.print(rows);
		if(coneOut != null)
		{
			final StringBuilder cr = new StringBuilder();
			for (final double [] q : cone(c, whole, core2, pts.get(iS), t0, pts.subList(0, iS + 1), salRef))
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
				final double i0 = whole.smoothedAt(new double [] {q[0] / vox[0], q[1] / vox[1], q[2] / vox[2]}) - bg;
				double f = 0;
				for (int j = 0; j < 3; j++)
					f += q[3 + j] * q[3 + j] / (psf[j] * psf[j]);
				cr.append(key).append(String.format(Locale.US, ",%.3f,%.3f,%.3f,%.4f,%.4f,%.4f,%.2f,%.1f,%.1f,%.3f,%.4g,%d,%d,%s%n", q[0], q[1], q[2], q[3], q[4], q[5],
						q[6], q[8], q[9], q[7] / salRef, i0 * psf[0] * Math.sqrt(f), lab[0], lab[1], cat));
			}
			coneOut.print(cr);
		}
		final int [] psLab = ExitSearchBench.label(c, pts.get(iS), sRef);
		w.println(key + String.format(Locale.US, ",%.2f,%s,%.2f,%s,%s,%.5f,%.5f,%.5f,%.2f,%s,%.4g,%d,%d,%d,%d,%.1f", arc[iTrig] / SD, why[0], (arc[iS] - arc[iT]) / SD,
				ExitChoiceBench.v3(p0, "%.3f"), ExitChoiceBench.v3(t0, "%.4f"), kE[0], kE[1], kE[2], kE[3], ExitChoiceBench.v3(pts.get(iS), "%.3f"), refT,
				psLab[0], psLab[1], arms.size(), ownFound, (System.nanoTime() - tS) / 1e6) + String.format(Locale.US, ",%.2f,%d,%d", r.errArc,
				abSeen(r, iTrig, iS) ? 1 : 0, iS >= n - 1 && (r.stop.equals("NO_LINE_POINT") || r.stop.equals("DIRECTION")) ? 1 : 0));
	}

	/** arms: line points on the surface of the tube of radius R_TUBE around the stretch (physical points), direction within 45 deg
	 * of the outward normal, more than 2 SDs from the trace before the stretch; merged within 1.5 SDs (most salient kept).
	 * Each: {x, y, z, dx, dy, dz (outward), distance, saliency} **/
	static List<double[]> tube(final MCase c, final WholeImageField<FloatType> whole, final OneClickCore<FloatType> core2, final List<double[]> stretch,
			final List<double[]> before, final double salRef)
	{
		final double [] psf = c.psf(), vox = c.voxel();
		final long [] dims = c.dims();
		final long [] lo = new long[3], hi = new long[3];
		for (int d = 0; d < 3; d++)
		{
			double mn = Double.POSITIVE_INFINITY, mx = Double.NEGATIVE_INFINITY;
			for (final double [] s : stretch)
			{
				mn = Math.min(mn, s[d]);
				mx = Math.max(mx, s[d]);
			}
			lo[d] = Math.max(0, (long) Math.floor((mn - (R_TUBE + 1) * psf[d]) / vox[d]));
			hi[d] = Math.min(dims[d] - 1, (long) Math.ceil((mx + (R_TUBE + 1) * psf[d]) / vox[d]));
		}
		final ArrayList<double[]> all = new ArrayList<>();
		final long [] v = new long[3];
		final OneClickCore.LinePoint lp = new OneClickCore.LinePoint();
		for (v[2] = lo[2]; v[2] <= hi[2]; v[2]++)
			for (v[1] = lo[1]; v[1] <= hi[1]; v[1]++)
				for (v[0] = lo[0]; v[0] <= hi[0]; v[0]++)
				{
					final double [] x = {v[0] * vox[0], v[1] * vox[1], v[2] * vox[2]};
					double dn = Double.POSITIVE_INFINITY;
					double [] nearest = null;
					for (final double [] s : stretch)
					{
						final double dd = MultiFilamentCases.nd(x, s, psf);
						if(dd < dn)
						{
							dn = dd;
							nearest = s;
						}
					}
					if(Math.abs(dn - R_TUBE) > 0.5)
						continue;
					final double s0 = whole.saliencyAtVoxel(v);
					if(!(s0 >= SAL_FRAC * salRef))
						continue;
					if(!core2.linePoint(v, lp))
						continue;
					final double [] rr = {x[0] - nearest[0], x[1] - nearest[1], x[2] - nearest[2]};
					final double rn = Math.sqrt(rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]);
					final double cs = (lp.t[0] * rr[0] + lp.t[1] * rr[1] + lp.t[2] * rr[2]) / rn;
					if(Math.abs(cs) < Math.cos(Math.toRadians(45)))
						continue;
					final double [] xl = {lp.x[0] * vox[0], lp.x[1] * vox[1], lp.x[2] * vox[2]};
					boolean near = false;
					for (final double [] q : before)
						if(MultiFilamentCases.nd(q, xl, psf) <= 2)
						{
							near = true;
							break;
						}
					if(near)
						continue;
					final double sg = cs < 0 ? -1 : 1;
					all.add(new double [] {xl[0], xl[1], xl[2], sg * lp.t[0], sg * lp.t[1], sg * lp.t[2], dn, s0});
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

	/** one-click stepping from the arm q outward (direction d) for up to CURV_LEN SDs (physical points, q first) **/
	static List<double[]> outward(final OneClickCore<FloatType> core2, final MCase c, final double [] q, final double [] d)
	{
		return outward(core2, c, q, d, CURV_LEN);
	}

	static List<double[]> outward(final OneClickCore<FloatType> core2, final MCase c, final double [] q, final double [] d, final double len)
	{
		final double [] vox = c.voxel();
		final List<double[]> out = new ArrayList<>();
		out.add(new double [] {q[0], q[1], q[2]});
		core2.clearTrace();
		core2.begin(new double [] {q[0] / vox[0], q[1] / vox[1], q[2] / vox[2]}, d.clone());
		double a = 0;
		double [] s;
		int steps = 0;
		while ((s = core2.step()) != null && steps++ < 200)
		{
			final double [] x = {s[0] * vox[0], s[1] * vox[1], s[2] * vox[2]};
			a += Math.sqrt(MultiFilamentCases.d2(x, out.get(out.size() - 1)));
			out.add(x);
			if(a >= len * SD)
				break;
		}
		return out;
	}

	/** curvature vector of a polyline (outward parametrisation): (t2 - t1) / s, t1 and t2 the unit chords over its first and last
	 * 2 SDs, s the arc between their middles; {kx, ky, kz, length in SDs}; zero if shorter than 4 SDs **/
	static double [] curvature(final List<double[]> P)
	{
		final int n = P.size();
		final double [] arc = new double[n];
		for (int i = 1; i < n; i++)
			arc[i] = arc[i - 1] + Math.sqrt(MultiFilamentCases.d2(P.get(i), P.get(i - 1)));
		final double len = n > 0 ? arc[n - 1] : 0;
		if(len < 4 * SD)
			return new double [] {0, 0, 0, len / SD};
		int j1 = 0;
		while (j1 < n - 1 && arc[j1] < 2 * SD)
			j1++;
		int j2 = n - 1;
		while (j2 > 0 && arc[n - 1] - arc[j2] < 2 * SD)
			j2--;
		final double [] t1 = unit(P.get(0), P.get(j1)), t2 = unit(P.get(j2), P.get(n - 1));
		final double s = 0.5 * (arc[n - 1] + arc[j2]) - 0.5 * arc[j1];
		return new double [] {(t2[0] - t1[0]) / s, (t2[1] - t1[1]) / s, (t2[2] - t1[2]) / s, len / SD};
	}

	/** bridge candidates: line points within CONE_LEN SDs of x0, within CONE_DEG of t (position), line direction within CONE_BETA of t,
	 * saliency at least CONE_SAL salRef, more than 2 SDs from the path; merged within 1.5 SDs. Each: {x, y, z, dx, dy, dz (along t),
	 * distance (SDs), saliency, alpha, beta} **/
	static List<double[]> cone(final MCase c, final WholeImageField<FloatType> whole, final OneClickCore<FloatType> core2, final double [] x0,
			final double [] t, final List<double[]> path, final double salRef)
	{
		final double [] psf = c.psf(), vox = c.voxel();
		final long [] dims = c.dims();
		final long [] lo = new long[3], hi = new long[3];
		for (int d = 0; d < 3; d++)
		{
			final double a = x0[d], b = x0[d] + CONE_LEN * psf[d] * t[d];
			lo[d] = Math.max(0, (long) Math.floor((Math.min(a, b) - CONE_LEN * psf[d] * 0.75) / vox[d]));
			hi[d] = Math.min(dims[d] - 1, (long) Math.ceil((Math.max(a, b) + CONE_LEN * psf[d] * 0.75) / vox[d]));
		}
		final double cA = Math.cos(Math.toRadians(CONE_DEG)), cB = Math.cos(Math.toRadians(CONE_BETA));
		final ArrayList<double[]> all = new ArrayList<>();
		final long [] v = new long[3];
		final OneClickCore.LinePoint lp = new OneClickCore.LinePoint();
		for (v[2] = lo[2]; v[2] <= hi[2]; v[2]++)
			for (v[1] = lo[1]; v[1] <= hi[1]; v[1]++)
				for (v[0] = lo[0]; v[0] <= hi[0]; v[0]++)
				{
					final double [] x = {v[0] * vox[0], v[1] * vox[1], v[2] * vox[2]};
					final double dn = MultiFilamentCases.nd(x, x0, psf);
					if(dn > CONE_LEN || dn < 1)
						continue;
					final double [] rr = {x[0] - x0[0], x[1] - x0[1], x[2] - x0[2]};
					final double rn = Math.sqrt(rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]);
					final double ca = (rr[0] * t[0] + rr[1] * t[1] + rr[2] * t[2]) / rn;
					if(ca < cA)
						continue;
					final double s0 = whole.saliencyAtVoxel(v);
					if(!(s0 >= CONE_SAL * salRef))
						continue;
					if(!core2.linePoint(v, lp))
						continue;
					final double cb = lp.t[0] * t[0] + lp.t[1] * t[1] + lp.t[2] * t[2];
					if(Math.abs(cb) < cB)
						continue;
					final double [] xl = {lp.x[0] * vox[0], lp.x[1] * vox[1], lp.x[2] * vox[2]};
					boolean near = false;
					for (final double [] q : path)
						if(MultiFilamentCases.nd(q, xl, psf) <= 2)
						{
							near = true;
							break;
						}
					if(near)
						continue;
					final double sg = cb < 0 ? -1 : 1;
					all.add(new double [] {xl[0], xl[1], xl[2], sg * lp.t[0], sg * lp.t[1], sg * lp.t[2], dn, s0, Math.toDegrees(Math.acos(Math.min(1, ca))),
							Math.toDegrees(Math.acos(Math.min(1, Math.abs(cb))))});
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

	/** A or B fired anywhere from the trigger to the separation point **/
	static boolean abSeen(final MultiFilamentBench.Result r, final int i0, final int i1)
	{
		for (int i = i0; i <= i1 && i < r.sig.length; i++)
			if(r.sig[i][1] > 0.20 || r.sig[i][2] > 1.25)
				return true;
		return false;
	}

	static double [] unit(final double [] a, final double [] b)
	{
		final double [] t = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		final double nn = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
		for (int d = 0; d < 3; d++)
			t[d] /= nn;
		return t;
	}
}
