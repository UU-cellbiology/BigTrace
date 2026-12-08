package bigtrace.junctions;

import java.util.ArrayList;
import java.util.Arrays;
import bigtrace.linefield.LineField;

/** Cheap signals, computed at every step of a trace, that another filament is close ("Findings: Tracer multiple filaments", M3c),
 * for calling a resolver:
 * <ul>
 * <li>mu1: the largest eigenvalue of the orientation tensor T = sum w v v^T / sum w of the line directions v (physical, unit)
 * in a ball of BALL_SD tracing sigmas around the point, weighted by the saliency w (voxels below SAL_FRAC of the ball's maximum
 * left out). 1 for one direction, (1 + |cos a|) / 2 for two equal directions at an angle a. Needs no heading.
 * Fires below MU1_MAX: steep and bending crossings.</li>
 * <li>A, forward contrast: (I(p + AHEAD_SD * sigma_xy * t) - I(p)) / (I(p) - background), I the input smoothed with the tracing
 * sigma, t the heading (the chord over the last two steps). Fires above A_MIN: another filament ahead, at any angle and
 * brightness.</li>
 * <li>B, brightness: (I(p) - background) f(t) against its median over the trace REF_FROM_SD to REF_TO_SD sigmas behind,
 * f(t) = sigma_xy sqrt(sum t_d^2 / sigma_d^2) correcting for the orientation in anisotropic data. Fires above B_MIN: overlap.</li>
 * </ul>
 * Distances in tracing sigmas along xy (sigma_xy, physical). The trigger fires when any of the three does (fired, reason).
 * It only observes: tracing is not changed. **/
public class FilamentTrigger
{
	public double MU1_MAX = 0.94;
	public double A_MIN = 0.20;
	public double B_MIN = 1.25;
	public double BALL_SD = 1.0;
	public double AHEAD_SD = 2.0;
	public double REF_FROM_SD = 4.0;
	public double REF_TO_SD = 12.0;
	public double SAL_FRAC = 0.3;
	/** the weight of a voxel in mu1 is the line measure to this power (1: the measure itself; 0.5, the default from 2026-12-08, widens
	 * tubeness's profile across a filament to the saliency's; with the saliency use 1, benches -saliency); SAL_FRAC applies to the
	 * weight **/
	public double MU1_POWER = 0.5;
	/** which signals may fire (the detector set; all three by default); the values are computed either way **/
	public boolean bMu1 = true, bA = true, bB = true;

	/** last values (NaN where not available) **/
	public double mu1 = Double.NaN, A = Double.NaN, B = Double.NaN;
	/** last orientation-corrected brightness (I - background) f(t) and its trailing reference (NaN where not available) **/
	public double ic = Double.NaN, icRef = Double.NaN;
	/** the trigger fired at the last point, and by which signals ("mu1", "A", "B", joined by +) **/
	public boolean fired = false;
	public String reason = "";

	/** trace so far: positions (physical), arc length (physical), corrected brightness **/
	final ArrayList<double[]> hist = new ArrayList<>();
	final ArrayList<Double> arc = new ArrayList<>();
	final ArrayList<Double> icHist = new ArrayList<>();

	public void reset()
	{
		hist.clear();
		arc.clear();
		icHist.clear();
		mu1 = A = B = ic = icRef = Double.NaN;
		fired = false;
		reason = "";
	}

	/** the signals at the trace point p (grid voxels) of the field; vs: grid voxel size (physical); sigPhys: tracing sigma
	 * (physical, per axis); dir: the current line direction (physical, unit), the heading until there are three points **/
	public void observe(final LineField field, final double [] p, final double [] vs, final double [] sigPhys, final double [] dir)
	{
		final double [] x = {p[0] * vs[0], p[1] * vs[1], p[2] * vs[2]};
		final double a = hist.isEmpty() ? 0 : arc.get(arc.size() - 1) + Math.sqrt(d2(x, hist.get(hist.size() - 1)));
		//heading: the chord over the last two steps
		final double [] t = dir.clone();
		if(hist.size() >= 2)
		{
			final double [] q = hist.get(hist.size() - 2);
			double n = 0;
			for (int d = 0; d < 3; d++)
			{
				t[d] = x[d] - q[d];
				n += t[d] * t[d];
			}
			n = Math.sqrt(n);
			if(n > 0)
				for (int d = 0; d < 3; d++)
					t[d] /= n;
			else
				System.arraycopy(dir, 0, t, 0, 3);
		}
		final double sXY = sigPhys[0];
		mu1 = mu1(field, p, vs);
		final double bg = field.background();
		final double i0 = field.smoothedAt(p) - bg;
		final double [] pa = new double[3];
		for (int d = 0; d < 3; d++)
			pa[d] = p[d] + AHEAD_SD * sXY * t[d] / vs[d];
		final double ia = field.smoothedAt(pa) - bg;
		A = i0 > 0 ? (ia - i0) / i0 : Double.NaN;
		double f = 0;
		for (int d = 0; d < 3; d++)
			f += t[d] * t[d] / (sigPhys[d] * sigPhys[d]);
		final double icNow = i0 > 0 ? i0 * sXY * Math.sqrt(f) : Double.NaN;
		//trailing reference
		B = Double.NaN;
		icRef = Double.NaN;
		ic = icNow;
		final ArrayList<Double> w = new ArrayList<>();
		for (int k = 0; k < hist.size(); k++)
		{
			final double back = a - arc.get(k);
			if(back >= REF_FROM_SD * sXY && back <= REF_TO_SD * sXY && !Double.isNaN(icHist.get(k)))
				w.add(icHist.get(k));
		}
		if(w.size() >= 4 && !Double.isNaN(icNow))
		{
			final double [] v = w.stream().mapToDouble(Double::doubleValue).toArray();
			Arrays.sort(v);
			final double med = v.length % 2 == 1 ? v[v.length / 2] : 0.5 * (v[v.length / 2 - 1] + v[v.length / 2]);
			icRef = med;
			if(med > 0)
				B = icNow / med;
		}
		hist.add(x);
		arc.add(a);
		icHist.add(icNow);
		final StringBuilder r = new StringBuilder();
		if(bMu1 && mu1 < MU1_MAX)
			r.append("mu1");
		if(bA && A > A_MIN)
			r.append(r.length() > 0 ? "+A" : "A");
		if(bB && B > B_MIN)
			r.append(r.length() > 0 ? "+B" : "B");
		reason = r.toString();
		fired = r.length() > 0;
	}

	/** arc length of the trace so far (physical) **/
	public double arcLength()
	{
		return arc.isEmpty() ? 0 : arc.get(arc.size() - 1);
	}

	/** the largest eigenvalue of the saliency-weighted orientation tensor in a ball of BALL_SD around p (grid voxels) **/
	public double mu1(final LineField field, final double [] p, final double [] vs)
	{
		final double [] sig = field.gridSigma();
		final long [] min = new long[3], max = new long[3];
		for (int d = 0; d < 3; d++)
		{
			min[d] = (long) Math.floor(p[d] - BALL_SD * sig[d]);
			max[d] = (long) Math.ceil(p[d] + BALL_SD * sig[d]);
		}
		final ArrayList<double[]> vals = new ArrayList<>();
		final long [] v = new long[3];
		final double [] vec = new double[3];
		double wMax = 0;
		for (v[2] = min[2]; v[2] <= max[2]; v[2]++)
			for (v[1] = min[1]; v[1] <= max[1]; v[1]++)
				for (v[0] = min[0]; v[0] <= max[0]; v[0]++)
				{
					double r = 0;
					for (int d = 0; d < 3; d++)
						r += (v[d] - p[d]) * (v[d] - p[d]) / (sig[d] * sig[d]);
					if(r > BALL_SD * BALL_SD)
						continue;
					final double s0 = field.saliencyAndVectorAtVoxel(v, vec);
					if(!(s0 > 0))
						continue;
					final double s = MU1_POWER == 1.0 ? s0 : Math.pow(s0, MU1_POWER);
					final double [] ph = {vec[0] * vs[0], vec[1] * vs[1], vec[2] * vs[2]};
					final double n = Math.sqrt(ph[0] * ph[0] + ph[1] * ph[1] + ph[2] * ph[2]);
					if(n == 0)
						continue;
					vals.add(new double [] {s, ph[0] / n, ph[1] / n, ph[2] / n});
					wMax = Math.max(wMax, s);
				}
		final double [][] T = new double[3][3];
		double sw = 0;
		for (final double [] q : vals)
			if(q[0] >= SAL_FRAC * wMax)
			{
				sw += q[0];
				for (int i = 0; i < 3; i++)
					for (int j = 0; j < 3; j++)
						T[i][j] += q[0] * q[1 + i] * q[1 + j];
			}
		if(!(sw > 0))
			return Double.NaN;
		for (int i = 0; i < 3; i++)
			for (int j = 0; j < 3; j++)
				T[i][j] /= sw;
		return largestEigenvalue(T);
	}

	/** largest eigenvalue of a symmetric 3 x 3 matrix (Jacobi rotations) **/
	static double largestEigenvalue(final double [][] A0)
	{
		final double [][] A = new double[3][];
		for (int i = 0; i < 3; i++)
			A[i] = A0[i].clone();
		for (int sweep = 0; sweep < 50; sweep++)
		{
			final double off = A[0][1] * A[0][1] + A[0][2] * A[0][2] + A[1][2] * A[1][2];
			if(off < 1e-20)
				break;
			for (int p = 0; p < 2; p++)
				for (int q = p + 1; q < 3; q++)
				{
					if(Math.abs(A[p][q]) < 1e-15)
						continue;
					final double th = 0.5 * Math.atan2(2 * A[p][q], A[q][q] - A[p][p]);
					final double c = Math.cos(th), s = Math.sin(th);
					for (int k = 0; k < 3; k++)
					{
						final double akp = A[k][p], akq = A[k][q];
						A[k][p] = c * akp - s * akq;
						A[k][q] = s * akp + c * akq;
					}
					for (int k = 0; k < 3; k++)
					{
						final double apk = A[p][k], aqk = A[q][k];
						A[p][k] = c * apk - s * aqk;
						A[q][k] = s * apk + c * aqk;
					}
				}
		}
		return Math.max(A[0][0], Math.max(A[1][1], A[2][2]));
	}

	static double d2(final double [] a, final double [] b)
	{
		return (a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]);
	}
}
