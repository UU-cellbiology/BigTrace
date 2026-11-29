package bigtrace.oneclick;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import bigtrace.oneclick.SyntheticCase.Curve;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** The multi-filament test set of "Findings: Tracer multiple filaments" (M2-M6) and the single curves of T1
 * ("Findings: Tracer single filament"), for MultiFilamentBench.
 * <p>
 * A case is a set of labelled filaments (curves in physical units, each with a brightness and an optional
 * brightness profile along its arc length) and probes: a click on one filament and what a trace from there
 * towards an event should do (Role). Geometry in physical units; the xy PSF SD is 2 units in both datasets.
 * <ul>
 * <li>A: voxels 1, 1, 1, PSF 2, 2, 2;</li>
 * <li>D2: voxels 1, 1, 3, PSF 2, 2, 6.</li>
 * </ul>
 * Families: crossing (M2), contact (M4), parallel, bundle, kiss (M5), gap (M6), single (T1). **/
public class MultiFilamentCases
{
	public static final String [] DATA = {"A", "D2"};
	public static final double [][] VOX = {{1, 1, 1}, {1, 1, 3}};
	public static final double [][] PSF = {{2, 2, 2}, {2, 2, 6}};
	/** PSF SD in xy (units) **/
	public static final double SD = 2.0;
	static final double DS = 0.1;
	static final double [] C = {50, 50, 50};
	static final double [] X = {1, 0, 0}, Y = {0, 1, 0}, Z = {0, 0, 1};

	/** what a trace from the click towards the event should do **/
	public enum Role
	{
		/** go through the event to the far end of its own filament (crossings, the filament passing a contact, bundles) **/
		PASS,
		/** stop at the end of its own filament at the event (a filament ending on another, end to end) **/
		END,
		/** cross the gap at the end of its own filament onto the continuation **/
		BRIDGE,
		/** stay on its own filament next to a parallel neighbour **/
		PARALLEL,
		/** trace an isolated filament to its end **/
		SINGLE
	}

	public static class Fil
	{
		public final Curve c;
		public double brightness = 1;
		/** relative brightness along the arc length (null: 1) **/
		public DoubleUnaryOperator profile = null;
		/** part of the own path of a BRIDGE probe (the near part and a dim segment) **/
		public boolean ownPath = false;

		Fil(final List<double[]> pts)
		{
			c = Curve.resample(pts, DS);
		}

		Fil(final Curve c_)
		{
			c = c_;
		}
	}

	public static class Probe
	{
		/** the filament clicked on, arc length of the click and of the event on it **/
		public int fil;
		public double sClick, sEvent;
		public Role role;
		/** BRIDGE: the continuation filament **/
		public int cont = -1;
		/** END: the other filament at the contact and the contact's arc length on it (-1: none) **/
		public int other = -1;
		public double sOther = 0;

		Probe(final int fil_, final double sClick_, final double sEvent_, final Role role_)
		{
			fil = fil_;
			sClick = sClick_;
			sEvent = sEvent_;
			role = role_;
		}
	}

	public static class MCase
	{
		public String family, config;
		public double p1, p2;
		public String variant = "";
		public int dataset;
		public double [] extent = {100, 100, 100};
		public final ArrayList<Fil> fils = new ArrayList<>();
		public final ArrayList<Probe> probes = new ArrayList<>();

		MCase(final String family_, final String config_, final double p1_, final double p2_, final String variant_, final int ds)
		{
			family = family_;
			config = config_;
			p1 = p1_;
			p2 = p2_;
			variant = variant_;
			dataset = ds;
		}

		public String name()
		{
			return String.format(java.util.Locale.US, "%s_%g_%g%s", config, p1, p2, variant.isEmpty() ? "" : "_" + variant);
		}

		public double [] voxel()
		{
			return VOX[dataset];
		}

		public double [] psf()
		{
			return PSF[dataset];
		}

		public long [] dims()
		{
			final long [] n = new long[3];
			for (int d = 0; d < 3; d++)
				n[d] = (long) Math.floor(extent[d] / VOX[dataset][d]) + 1;
			return n;
		}

		/** noise free image (background included); spacing > 0: every filament as puncta that many units apart
		 * (same brightness per unit length; the puncta of different filaments offset) **/
		public ArrayImg<FloatType, FloatArray> render(final double spacing)
		{
			final long [] n = dims();
			final ArrayImg<FloatType, FloatArray> img = ArrayImgs.floats(n);
			final float [] a = img.update(null).getCurrentStorageArray();
			final double [] psf = psf(), voxel = voxel();
			final double dLin = SyntheticCase.PEAK / (psf[0] * Math.sqrt(2 * Math.PI));
			final int [] rad = new int[3];
			for (int d = 0; d < 3; d++)
				rad[d] = (int) Math.ceil(4 * psf[d] / voxel[d]);
			for (int k = 0; k < fils.size(); k++)
			{
				final Fil f = fils.get(k);
				final double step = spacing > 0 ? spacing : 0.2;
				final double s0 = spacing > 0 ? spacing * (0.5 / (k + 1)) : 0;
				final double L = f.c.length();
				for (double s = s0; s <= L + 1e-9; s += step)
				{
					final double wt = dLin * step * f.brightness * (f.profile == null ? 1 : f.profile.applyAsDouble(s));
					if(wt <= 0)
						continue;
					final double [] q = f.c.p.get(f.c.indexAt(s));
					final long [] lo = new long[3], hi = new long[3];
					for (int d = 0; d < 3; d++)
					{
						final long gc = Math.round(q[d] / voxel[d]);
						lo[d] = Math.max(0, gc - rad[d]);
						hi[d] = Math.min(n[d] - 1, gc + rad[d]);
					}
					for (long z = lo[2]; z <= hi[2]; z++)
					{
						final double rz = (z * voxel[2] - q[2]) / psf[2];
						final double gz = Math.exp(-0.5 * rz * rz);
						for (long y = lo[1]; y <= hi[1]; y++)
						{
							final double ry = (y * voxel[1] - q[1]) / psf[1];
							final double gyz = gz * Math.exp(-0.5 * ry * ry);
							for (long x = lo[0]; x <= hi[0]; x++)
							{
								final double rx = (x * voxel[0] - q[0]) / psf[0];
								a[(int) ((z * n[1] + y) * n[0] + x)] += (float) (wt * gyz * Math.exp(-0.5 * rx * rx));
							}
						}
					}
				}
			}
			for (int i = 0; i < a.length; i++)
				a[i] += (float) SyntheticCase.BACKGROUND;
			return img;
		}
	}

	/** all cases of the given families (null: all) for dataset ds **/
	public static ArrayList<MCase> all(final int ds, final List<String> families)
	{
		final ArrayList<MCase> L = new ArrayList<>();
		final boolean all = families == null;
		if(all || families.contains("crossing"))
			crossings(ds, L);
		if(all || families.contains("contact"))
			contacts(ds, L);
		if(all || families.contains("parallel"))
			parallels(ds, L);
		if(all || families.contains("bundle"))
			bundles(ds, L);
		if(all || families.contains("kiss"))
			kisses(ds, L);
		if(all || families.contains("gap"))
			gaps(ds, L);
		if(all || families.contains("single"))
			singles(ds, L);
		return L;
	}

	// ---------------------------------------------------------------- families

	/** M2: straight crossings in xy (15-90 deg) and in xz (30-90), passing in z (30, 90 deg; 0.5-4 PSF SDs apart in z),
	 * two arcs (radius 2-8 SDs) in xy and 3D, an S crossing an arc; brightness 1 : 2 and 2 : 1 for straight xy at 30-90 deg.
	 * Clicks on both filaments 30 units before and after the crossing. **/
	static void crossings(final int ds, final List<MCase> L)
	{
		final double [] psf = PSF[ds];
		for (final double th : new double [] {15, 30, 45, 60, 90})
			for (final double r : (th >= 30 ? new double [] {1, 0.5, 2} : new double [] {1}))
				crossing(L, ds, "cross_xy", th, 0, r, seg(C, X, 45), seg(C, dir(th), 45));
		for (final double th : new double [] {30, 60, 90})
			crossing(L, ds, "cross_xz", th, 0, 1, seg(C, X, 45), seg(C, dirXZ(th), 45));
		for (final double th : new double [] {30, 90})
			for (final double dz : new double [] {0.5, 1, 2, 4})
			{
				final double h = 0.5 * dz * psf[2];
				crossing(L, ds, "pass_z", th, dz, 1, seg(add(C, Z, -h), X, 45), seg(add(C, Z, h), dir(th), 45));
			}
		for (final double R : new double [] {4, 8, 16})
			for (final double th : new double [] {30, 60, 90})
			{
				final double [] t2 = dir(th);
				crossing(L, ds, "arcs_xy", R, th, 1, turn(C, X, Y, R), turn(C, t2, scale(perp(t2), -1), R));
			}
		for (final double th : new double [] {30, 60, 90})
			crossing(L, ds, "arcs_3d", 8, th, 1, turn(C, X, Y, 8), turn(C, dir(th), Z, 8));
		for (final double R : new double [] {4, 8, 16})
		{
			final double A = 60 * 60 / (4 * Math.PI * Math.PI * R);
			final List<double[]> s = new ArrayList<>();
			for (double x = -45; x <= 45; x += 0.01)
				s.add(new double [] {C[0] + x, C[1] + A * Math.cos(2 * Math.PI * x / 60) - A, C[2]});
			final double [] t2 = dir(60);
			crossing(L, ds, "s_arc", R, 60, 1, s, turn(C, t2, perp(t2), R));
		}
	}

	static void crossing(final List<MCase> L, final int ds, final String name, final double p1, final double p2, final double ratio,
			final List<double[]> a, final List<double[]> b)
	{
		final MCase m = new MCase("crossing", name, p1, p2, ratio == 1 ? "" : "ratio" + ratio, ds);
		m.fils.add(new Fil(a));
		final Fil f2 = new Fil(b);
		f2.brightness = ratio;
		m.fils.add(f2);
		passProbes(m, 30, 0);
		L.add(m);
	}

	/** M4: filament 2 ends on a straight filament 1, or 1-3 PSF SDs short of it, at 15-90 deg in xy; at 30 and 90 deg in xz
	 * (0 and 1 PSF SD in z short); end to end (filament 2 starts where 1 ends, turning by 30-90 deg, 0 or 1 SD apart).
	 * Clicks on filament 1 30 units before and after the contact (PASS), on filament 2 30 units before its end (END). **/
	static void contacts(final int ds, final List<MCase> L)
	{
		final double [] psf = PSF[ds];
		for (final double th : new double [] {15, 30, 60, 90})
			for (final double g : new double [] {0, 2, 4, 6})
				contact(L, ds, "contact", th, g, add(C, Y, -g), dir(th));
		for (final double th : new double [] {30, 90})
			for (final double k : new double [] {0, 1})
				contact(L, ds, "contact_xz", th, k, add(C, Z, -k * psf[2]), dirXZ(th));
		for (final double phi : new double [] {30, 60, 90})
			for (final double g : new double [] {0, 2})
			{
				final MCase m = new MCase("contact", "vee", phi, g / SD, "", ds);
				final List<double[]> f1 = new ArrayList<>(), f2 = new ArrayList<>();
				for (double s = 45; s >= 0; s -= 0.01)
					f1.add(add(C, X, -s));
				final double [] u = dir(phi);
				for (double s = g; s <= 45; s += 0.01)
					f2.add(add(C, u, s));
				m.fils.add(new Fil(f1));
				m.fils.add(new Fil(f2));
				final double L1 = m.fils.get(0).c.length();
				final Probe a = new Probe(0, L1 - 30, L1, Role.END);
				a.other = 1;
				a.sOther = 0;
				final Probe b = new Probe(1, 30, 0, Role.END);
				b.other = 0;
				b.sOther = L1;
				m.probes.add(a);
				m.probes.add(b);
				L.add(m);
			}
	}

	static void contact(final List<MCase> L, final int ds, final String name, final double th, final double g, final double [] e, final double [] u)
	{
		final MCase m = new MCase("contact", name, th, name.equals("contact") ? g / SD : g, "", ds);
		final List<double[]> f2 = new ArrayList<>();
		for (double a = 45; a >= 0; a -= 0.01)
			f2.add(add(e, u, -a));
		m.fils.add(new Fil(seg(C, X, 45)));
		m.fils.add(new Fil(f2));
		final Curve c1 = m.fils.get(0).c, c2 = m.fils.get(1).c;
		final double L2 = c2.length();
		final double sc1 = c1.s.get(nearest(c1, c2.p.get(c2.p.size() - 1)));
		m.probes.add(new Probe(0, Math.max(5, sc1 - 30), sc1, Role.PASS));
		m.probes.add(new Probe(0, Math.min(c1.length() - 5, sc1 + 30), sc1, Role.PASS));
		final Probe p = new Probe(1, L2 - 30, L2, Role.END);
		p.other = 0;
		p.sOther = sc1;
		m.probes.add(p);
		L.add(m);
	}

	/** M5: two straight parallel filaments 1-6 PSF SDs apart, side by side in xy or one above the other in z;
	 * click in the middle of filament 1, traced both ways **/
	static void parallels(final int ds, final List<MCase> L)
	{
		final double [] psf = PSF[ds];
		for (final double sp : new double [] {1, 1.5, 2, 3, 4, 6})
			for (final String name : new String [] {"par_xy", "par_z"})
			{
				final MCase m = new MCase("parallel", name, sp, 0, "", ds);
				final double [] n = name.equals("par_xy") ? Y : Z;
				final double h = 0.5 * sp * (name.equals("par_xy") ? psf[1] : psf[2]);
				m.fils.add(new Fil(seg(add(C, n, -h), X, 40)));
				m.fils.add(new Fil(seg(add(C, n, h), X, 40)));
				final double Lc = m.fils.get(0).c.length();
				m.probes.add(new Probe(0, Lc / 2, 0, Role.PARALLEL));
				m.probes.add(new Probe(0, Lc / 2, Lc, Role.PARALLEL));
				L.add(m);
			}
	}

	/** M5: filament 2 joins a straight filament 1 at 10-30 deg, overlaps it for 30 units and leaves at the same angle on the
	 * same side (kinked), on the other side, or on the same side with the kinks smoothed (Gaussian of 2 PSF SDs);
	 * arms long enough to reach 5 SDs (at most 65 units); box 160 x 100 x 100 **/
	static void bundles(final int ds, final List<MCase> L)
	{
		final double [] Cb = {80, 50, 50};
		for (final double a : new double [] {10, 20, 30})
		{
			final double ta = Math.tan(Math.toRadians(a));
			final double arm = Math.min(65, 5 * SD / ta + 5);
			for (final String v : new String [] {"bundle", "bundle_x", "bundle_s"})
			{
				final List<double[]> f2 = new ArrayList<>();
				for (double x = -15 - arm; x <= 15 + arm; x += 0.01)
				{
					final double yIn = x < -15 ? (x + 15) * ta : 0, yOut = x > 15 ? (x - 15) * ta : 0;
					final double y;
					if(v.equals("bundle"))
						y = yIn - yOut;
					else if(v.equals("bundle_x"))
						y = yIn + yOut;
					else
						y = -ta * (ramp(-x - 15, 4) + ramp(x - 15, 4));
					f2.add(new double [] {Cb[0] + x, Cb[1] + y, Cb[2]});
				}
				final MCase m = new MCase("bundle", v, a, 30, "", ds);
				m.extent = new double [] {160, 100, 100};
				m.fils.add(new Fil(seg(Cb, X, 75)));
				m.fils.add(new Fil(f2));
				passProbesMiddle(m, Cb);
				L.add(m);
			}
		}
	}

	/** M5: filament 2 curves towards a straight filament 1 to a closest distance of 1-3 PSF SDs and away again (to 6 SDs) **/
	static void kisses(final int ds, final List<MCase> L)
	{
		for (final double dm : new double [] {1, 1.5, 2, 3})
		{
			final List<double[]> f2 = new ArrayList<>();
			final double d0 = dm * SD;
			for (double x = -45; x <= 45; x += 0.01)
				f2.add(new double [] {C[0] + x, C[1] - (d0 + (12 - d0) * (1 - Math.exp(-x * x / (2 * 12 * 12)))), C[2]});
			final MCase m = new MCase("kiss", "kiss", dm, 0, "", ds);
			m.fils.add(new Fil(seg(C, X, 45)));
			m.fils.add(new Fil(f2));
			passProbesMiddle(m, C);
			L.add(m);
		}
	}

	/** M6: a filament along x with an empty gap of 3-20 PSF SDs at x = 70 (box 140 x 100 x 100), continuing straight,
	 * turned by 30 deg or shifted by 2 SDs; decoys none, parallel 4 SDs aside from the far end of the gap, crossing 3 SDs past
	 * the gap, crossing the middle of the gap; dim segments (0.1, 0.25, 0.5 x) instead of the gap, straight, without decoy
	 * or crossing past it. One click 15 units before the gap. **/
	static void gaps(final int ds, final List<MCase> L)
	{
		for (final double G : new double [] {3, 5, 10, 20})
		{
			for (final String cont : new String [] {"straight", "angle", "offset"})
				for (final String dec : new String [] {"none", "par", "cross_far", "cross_gap"})
					gap(L, ds, G, cont, dec, 0);
			for (final double b : new double [] {0.1, 0.25, 0.5})
				for (final String dec : new String [] {"none", "cross_far"})
					gap(L, ds, G, "straight", dec, b);
		}
	}

	static void gap(final List<MCase> L, final int ds, final double G, final String cont, final String dec, final double bDim)
	{
		final MCase m = new MCase("gap", bDim > 0 ? "dim" : "gap", G, bDim, cont + "_" + dec, ds);
		m.extent = new double [] {140, 100, 100};
		final double xg0 = 70 - G * SD / 2, xg1 = 70 + G * SD / 2, y0 = 50, z0 = 50;
		final List<double[]> pa = new ArrayList<>(), pb = new ArrayList<>(), pd = new ArrayList<>(), pg = new ArrayList<>();
		for (double x = 10; x <= xg0; x += 0.01)
			pa.add(new double [] {x, y0, z0});
		final double phi = cont.equals("angle") ? Math.toRadians(30) : 0;
		final double dy = cont.equals("offset") ? 2 * SD : 0;
		for (double u = 0; u <= 60; u += 0.01)
			pb.add(new double [] {xg1 + u * Math.cos(phi), y0 + dy + u * Math.sin(phi), z0});
		if(dec.equals("par"))
			for (double x = xg1; x <= 130; x += 0.01)
				pd.add(new double [] {x, y0 - 4 * SD, z0});
		if(dec.startsWith("cross"))
		{
			final double xc = dec.equals("cross_far") ? xg1 + 3 * SD : 70;
			for (double y = 10; y <= 90; y += 0.01)
				pd.add(new double [] {xc, y, z0});
		}
		final Fil a = new Fil(pa);
		a.ownPath = true;
		m.fils.add(a);
		m.fils.add(new Fil(pb));
		if(!pd.isEmpty())
			m.fils.add(new Fil(pd));
		if(bDim > 0)
		{
			for (double x = xg0; x <= xg1; x += 0.01)
				pg.add(new double [] {x, y0, z0});
			final Fil g = new Fil(pg);
			g.brightness = bDim;
			g.ownPath = true;
			m.fils.add(g);
		}
		final double La = a.c.length();
		final Probe p = new Probe(0, La - 15, La, Role.BRIDGE);
		p.cont = 1;
		m.probes.add(p);
		L.add(m);
	}

	/** T1: straight in xy and along z, S curves in xy and in z (gentle: radius 9.1, tight: 3.2), helix (radius 12, 45 deg);
	 * click at a third of the length, traced both ways **/
	static void singles(final int ds, final List<MCase> L)
	{
		for (final String s : new String [] {"straight_xy", "straight_z", "s_xy", "s_z", "s_xy_tight", "s_z_tight", "helix"})
		{
			final MCase m = new MCase("single", s, 0, 0, "", ds);
			final ArrayList<double[]> pts = new ArrayList<>();
			switch(s)
			{
				case "straight_xy":
				{
					final double a = Math.toRadians(30);
					final double [] t = {Math.cos(a), Math.sin(a), 0};
					m.fils.add(new Fil(Curve.line(add(C, t, -40), add(C, t, 40), DS)));
					break;
				}
				case "straight_z":
					m.extent = new double [] {60, 60, 120};
					m.fils.add(new Fil(Curve.line(new double [] {30, 30, 20}, new double [] {30, 30, 100}, DS)));
					break;
				case "helix":
					m.extent = new double [] {60, 60, 140};
					for (double tt = 0; tt <= 2.5 * Math.PI; tt += 0.002)
						pts.add(new double [] {30 + 12 * Math.cos(tt), 30 + 12 * Math.sin(tt), 25 + 12 * tt});
					m.fils.add(new Fil(pts));
					break;
				default:
				{
					final boolean bZ = s.startsWith("s_z"), bTight = s.endsWith("tight");
					final double amp = bTight ? 8 : 10, wl = bTight ? 32 : 60;
					m.extent = new double [] {100, 80, 80};
					for (double x = 10; x <= 90; x += 0.02)
					{
						final double dv = amp * Math.sin(2 * Math.PI * (x - 20) / wl);
						pts.add(bZ ? new double [] {x, 40, 40 + dv} : new double [] {x, 40 + dv, 40});
					}
					m.fils.add(new Fil(pts));
				}
			}
			final double Lc = m.fils.get(0).c.length();
			m.probes.add(new Probe(0, Lc / 3, 0, Role.SINGLE));
			m.probes.add(new Probe(0, Lc / 3, Lc, Role.SINGLE));
			L.add(m);
		}
	}

	// ---------------------------------------------------------------- helpers

	/** PASS probes on both filaments: the event = the point closest to the other filament; clicks dClick units before and after **/
	static void passProbes(final MCase m, final double dClick, final int dummy)
	{
		for (int i = 0; i < 2; i++)
		{
			final Curve c = m.fils.get(i).c, o = m.fils.get(1 - i).c;
			double best = Double.MAX_VALUE;
			double se = 0;
			for (int j = 0; j < c.p.size(); j += 2)
			{
				final double [] q = c.p.get(j);
				final double d = d2(q, o.p.get(nearest(o, q)));
				if(d < best)
				{
					best = d;
					se = c.s.get(j);
				}
			}
			for (final int side : new int [] {-1, 1})
				m.probes.add(new Probe(i, Math.max(5, Math.min(c.length() - 5, se + side * dClick)), se, Role.PASS));
		}
	}

	/** PASS probes on both filaments for bundles and kissing pairs: the event = the point nearest to the middle mid;
	 * clicks at least 30 units from it and where the other filament is at least 4 PSF SDs away **/
	static void passProbesMiddle(final MCase m, final double [] mid)
	{
		final double [] psf = m.psf();
		for (int i = 0; i < 2; i++)
		{
			final Curve c = m.fils.get(i).c, o = m.fils.get(1 - i).c;
			final double se = c.s.get(nearest(c, mid));
			for (final int side : new int [] {-1, 1})
			{
				double s = se + side * 30;
				while (s > 5 && s < c.length() - 5 && nd(c.p.get(c.indexAt(s)), o.p.get(nearest(o, c.p.get(c.indexAt(s)))), psf) < 4)
					s += side * 0.5;
				m.probes.add(new Probe(i, Math.max(5, Math.min(c.length() - 5, s)), se, Role.PASS));
			}
		}
	}

	public static int nearest(final Curve f, final double [] x)
	{
		int ib = 0;
		double best = Double.MAX_VALUE;
		for (int j = 0; j < f.p.size(); j++)
		{
			final double dd = d2(f.p.get(j), x);
			if(dd < best)
			{
				best = dd;
				ib = j;
			}
		}
		return ib;
	}

	public static double d2(final double [] a, final double [] b)
	{
		return (a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]);
	}

	/** distance scaled per axis by the PSF SD **/
	public static double nd(final double [] a, final double [] b, final double [] psf)
	{
		double s = 0;
		for (int d = 0; d < 3; d++)
			s += (a[d] - b[d]) * (a[d] - b[d]) / (psf[d] * psf[d]);
		return Math.sqrt(s);
	}

	static double [] dir(final double th)
	{
		final double a = Math.toRadians(th);
		return new double [] {Math.cos(a), Math.sin(a), 0};
	}

	static double [] dirXZ(final double th)
	{
		final double a = Math.toRadians(th);
		return new double [] {Math.cos(a), 0, Math.sin(a)};
	}

	static double [] perp(final double [] t)
	{
		return new double [] {-t[1], t[0], 0};
	}

	static double [] scale(final double [] v, final double k)
	{
		return new double [] {v[0] * k, v[1] * k, v[2] * k};
	}

	static double [] add(final double [] p, final double [] v, final double k)
	{
		return new double [] {p[0] + k * v[0], p[1] + k * v[1], p[2] + k * v[2]};
	}

	static List<double[]> seg(final double [] c, final double [] t, final double half)
	{
		final List<double[]> pts = new ArrayList<>();
		for (double u = -half; u <= half; u += 0.01)
			pts.add(add(c, t, u));
		return pts;
	}

	/** straight 25, a 90 deg arc of radius R centred on P (tangent t at P, bending towards n), straight 25 **/
	static List<double[]> turn(final double [] P, final double [] t, final double [] n, final double R)
	{
		final List<double[]> pts = new ArrayList<>();
		final double b = Math.PI / 4;
		final double [] a0 = arc(P, t, n, R, -b), t0 = arcT(t, n, -b);
		for (double u = 25; u > 0; u -= 0.01)
			pts.add(add(a0, t0, -u));
		for (double phi = -b; phi <= b; phi += 0.01 / R)
			pts.add(arc(P, t, n, R, phi));
		final double [] a1 = arc(P, t, n, R, b), t1 = arcT(t, n, b);
		for (double u = 0; u <= 25; u += 0.01)
			pts.add(add(a1, t1, u));
		return pts;
	}

	static double [] arc(final double [] P, final double [] t, final double [] n, final double R, final double phi)
	{
		final double s = R * Math.sin(phi), c = R * (1 - Math.cos(phi));
		return new double [] {P[0] + s * t[0] + c * n[0], P[1] + s * t[1] + c * n[1], P[2] + s * t[2] + c * n[2]};
	}

	static double [] arcT(final double [] t, final double [] n, final double phi)
	{
		final double c = Math.cos(phi), s = Math.sin(phi);
		return new double [] {c * t[0] + s * n[0], c * t[1] + s * n[1], c * t[2] + s * n[2]};
	}

	/** max(0, u) convolved with a Gaussian of SD s **/
	static double ramp(final double u, final double s)
	{
		final double z = u / s;
		return u * 0.5 * (1 + erf(z / Math.sqrt(2))) + s * Math.exp(-0.5 * z * z) / Math.sqrt(2 * Math.PI);
	}

	/** Abramowitz-Stegun 7.1.26 **/
	static double erf(final double x)
	{
		final double t = 1 / (1 + 0.3275911 * Math.abs(x));
		final double y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * Math.exp(-x * x);
		return x >= 0 ? y : -y;
	}

}
