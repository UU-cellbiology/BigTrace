package bigtrace.measure;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import org.apache.commons.math3.fitting.leastsquares.LeastSquaresBuilder;
import org.apache.commons.math3.fitting.leastsquares.LeastSquaresOptimizer.Optimum;
import org.apache.commons.math3.fitting.leastsquares.LevenbergMarquardtOptimizer;
import org.apache.commons.math3.fitting.leastsquares.MultivariateJacobianFunction;
import org.apache.commons.math3.linear.Array2DRowRealMatrix;
import org.apache.commons.math3.linear.ArrayRealVector;
import org.apache.commons.math3.linear.RealMatrix;
import org.apache.commons.math3.linear.RealVector;
import org.apache.commons.math3.util.Pair;

import net.imglib2.RandomAccessibleInterval;
import bigtrace.BigTrace;
import bigtrace.rois.AbstractCurve3D;
import net.imglib2.RandomAccess;
import net.imglib2.RealPoint;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.RealType;
import net.imglib2.view.Views;

/** The SD of a curve's cross-section per axis (x, y, z; physical units), from the image along a traced curve: the effective blur of
 * the filament (PSF and filament width together), the quantity the tracing sigma stands for.
 * <ul>
 * <li>Model: a thin line along the unit tangent t blurred by a Gaussian with covariance S = diag(sx^2, sy^2, sz^2). In the plane
 * perpendicular to t (orthonormal basis u, v) the cross-section is a 2D Gaussian with covariance B^T S B, B = [u v] (the marginal of
 * the 3D Gaussian along t), which is linear in (sx^2, sy^2, sz^2).</li>
 * <li>Per point (every STEP_SD guessed SDs along the curve, more than END_SD from its ends): the voxels in a slab of +- SLAB_SD
 * guessed SDs along the tangent and within RANGE_SD guessed cross-section SDs in the plane, at their exact positions projected on the
 * plane (no interpolation; exact for a straight line), are fitted with background + amplitude x 2D Gaussian (centre and full 2 x 2 covariance free;
 * Levenberg-Marquardt). Fits with amplitude &lt;= 0, centre further than 1.5 guessed SDs, or SDs outside 0.25-4 of the guess are
 * dropped.</li>
 * <li>All points: the three covariance entries of every kept point against B^T S B, linear least squares for (sx^2, sy^2, sz^2)
 * ("free"), and for (sxy^2, sxy^2, sz^2) ("xy isotropic"); points whose residual is above 3 x the median residual are dropped once.
 * An axis the curve's directions do not constrain (e.g. x for a straight line along x) shows as a small eigenvalue of the normal
 * matrix: the free fit is then reported as not constrained. Standard errors by bootstrap over the points.</li>
 * <li>Points where the curve bends with a radius below MIN_RADIUS_SD guessed SDs are not fitted.</li>
 * <li>The fit is repeated N_ITER times, each time with the last estimate (xy isotropic if the free fit is not constrained) as the
 * guess.</li>
 * </ul> **/
public class CurveSDEstimate
{
	/** half width of the sampled window in guessed cross-section SDs **/
	public double RANGE_SD = 3.5;
	/** half thickness of the slab of voxels taken at a point (along the tangent), in the smallest guessed SD **/
	public double SLAB_SD = 0.5;
	/** spacing of the fitted points along the curve, in the smallest guessed SD **/
	public double STEP_SD = 0.5;
	/** points closer than this to the ends of the curve (largest guessed SDs) are not fitted **/
	public double END_SD = 2.0;
	/** the tangent: chord over +- this many smallest guessed SDs **/
	public double TANGENT_SD = 1.0;
	/** iterations of the whole estimate (the guess updated) **/
	public int N_ITER = 3;
	/** an axis counts as constrained if the normal matrix's eigenvalue along it is above this fraction of the largest **/
	public double CONSTRAINED_FRAC = 0.02;
	/** bootstrap resamples for the standard errors **/
	public int N_BOOT = 200;
	/** points where the curve's radius of curvature is below this many guessed SDs (along the bending direction) are not fitted:
	 * there the cross-section is not that of a straight line **/
	public double MIN_RADIUS_SD = 3.0;

	/** results: free fit (physical SDs, NaN if it failed), its standard errors, constrained per eigen direction **/
	public final double [] sd = new double[3], sdSE = new double[3];
	/** results: xy isotropic fit {sxy, sz} and standard errors **/
	public final double [] sdIso = new double[2], sdIsoSE = new double[2];
	/** the free fit is constrained in all three directions; the xy isotropic fit in both of its **/
	public boolean bConstrained, bIsoConstrained;
	/** eigenvalues (largest first, relative to the largest) and eigenvectors (rows) of the free fit's normal matrix **/
	public final double [] normEig = new double[3];
	public final double [][] normVec = new double[3][3];
	/** points along the curve, too curved, fitted, kept after the residual cut **/
	public int nPoints, nCurved, nFitted, nKept;

	/** the guess the estimate started from (physical SDs) **/
	public final double [] sdStart = new double[3];

	/** per kept point: position (physical), tangent, plane covariance {cuu, cuv, cvv}, the basis u, v **/
	final List<double[]> pos = new ArrayList<>(), tan = new ArrayList<>(), cov = new ArrayList<>(), bu = new ArrayList<>(), bv = new ArrayList<>();

	/**
	 * @param img the raw image (voxel coordinates)
	 * @param voxelSize physical voxel size per axis
	 * @param curve points of the curve, physical, in order (dense, e.g. every voxel)
	 * @param sdGuess the guessed SDs, physical (e.g. the tracing sigma)
	 * @return true if an estimate was made
	 */
	public < T extends RealType< T > > boolean estimate(final RandomAccessibleInterval< T > img, final double [] voxelSize, final List<double[]> curve,
			final double [] sdGuess)
	{
		Arrays.fill(sd, Double.NaN);
		Arrays.fill(sdSE, Double.NaN);
		Arrays.fill(sdIso, Double.NaN);
		Arrays.fill(sdIsoSE, Double.NaN);
		bConstrained = bIsoConstrained = false;
		nPoints = nCurved = nFitted = nKept = 0;

		for (int d = 0; d < 3; d++)
			sdStart[d] = sdGuess[d];
		if(curve.size() < 2)
			return false;
		final RandomAccess< T > ra = Views.extendBorder(img).randomAccess();
		final double [] arc = new double[curve.size()];
		for (int i = 1; i < curve.size(); i++)
			arc[i] = arc[i - 1] + dist(curve.get(i), curve.get(i - 1));
		final double [] g = sdGuess.clone();
		boolean bAny = false;
		for (int it = 0; it < N_ITER; it++)
		{
			if(!fitPoints(ra, voxelSize, curve, arc, g))
				break;
			bAny = solve();
			if(!bAny)
				break;
			//the next guess: the free fit if constrained, else the isotropic one where it is determined, else the old guess
			for (int d = 0; d < 3; d++)
			{
				final double gNew = bConstrained ? sd[d] : (bIsoConstrained ? (d < 2 ? sdIso[0] : sdIso[1]) : Double.NaN);
				if(gNew > 0)
					g[d] = gNew;
			}
		}
		if(bAny)
			bootstrap();
		return bAny;
	}

	/** the plane fits at the points along the curve, with the guess g **/
	< T extends RealType< T > > boolean fitPoints(final RandomAccess< T > ra, final double [] voxelSize, final List<double[]> curve,
			final double [] arc, final double [] g)
	{
		pos.clear(); tan.clear(); cov.clear(); bu.clear(); bv.clear();
		double gMin = Double.POSITIVE_INFINITY, gMax = 0;
		for (int d = 0; d < 3; d++)
		{
			gMin = Math.min(gMin, g[d]);
			gMax = Math.max(gMax, g[d]);
		}
		final double L = arc[arc.length - 1];
		final double step = STEP_SD * gMin, end = END_SD * gMax, half = TANGENT_SD * gMin;
		nPoints = nCurved = 0;
		int j = 0;
		for (double s = end; s <= L - end; s += step)
		{
			while (j < arc.length - 1 && arc[j + 1] < s)
				j++;
			final double [] p = at(curve, arc, s, j);
			final double [] t = sub(at(curve, arc, Math.min(L, s + half), -1), at(curve, arc, Math.max(0, s - half), -1));
			if(!normalize(t))
				continue;
			nPoints++;
			//radius of curvature from three points 2 x half apart, against the guessed SD along the bending direction
			final double [] pa = at(curve, arc, Math.max(0, s - 2 * half), -1), pb = at(curve, arc, Math.min(L, s + 2 * half), -1);
			final double [] ab = sub(pb, pa), ap = sub(p, pa), bp = sub(p, pb), cr = new double[3];
			cross(ap, bp, cr);
			final double crN = Math.sqrt(cr[0] * cr[0] + cr[1] * cr[1] + cr[2] * cr[2]);
			if(crN > 0)
			{
				final double R = norm(ab) * norm(ap) * norm(bp) / (2 * crN);
				//bending direction: towards the centre, perpendicular to t
				final double [] nb = sub(sub(p, pa), sub(pb, p));
				final double tn = nb[0] * t[0] + nb[1] * t[1] + nb[2] * t[2];
				for (int d = 0; d < 3; d++)
					nb[d] -= tn * t[d];
				if(normalize(nb) && R < MIN_RADIUS_SD * Math.sqrt(quad(nb, nb, g)))
				{
					nCurved++;
					continue;
				}
			}
			final double [] u = new double[3], v = new double[3];
			basis(t, u, v);
			final double [] c = fitPlane(ra, voxelSize, p, t, u, v, g, SLAB_SD * gMin);
			if(c == null)
				continue;
			pos.add(p);
			tan.add(t);
			cov.add(c);
			bu.add(u);
			bv.add(v);
		}
		nFitted = cov.size();
		return nFitted > 0;
	}

	/** the 2D Gaussian fit in the plane (u, v) at p; returns the covariance {cuu, cuv, cvv} or null if the fit is not kept **/
	< T extends RealType< T > > double [] fitPlane(final RandomAccess< T > ra, final double [] voxelSize, final double [] p, final double [] t,
			final double [] u, final double [] v, final double [] g, final double slab)
	{
		//guessed covariance in the plane and its Cholesky factor (the sampling grid follows it)
		final double g11 = quad(u, u, g), g12 = quad(u, v, g), g22 = quad(v, v, g);
		final double l11 = Math.sqrt(g11), l21 = g12 / l11, l22 = Math.sqrt(Math.max(1e-12, g22 - l21 * l21));
		//the voxels in the slab |(x - p).t| <= slab around p, within RANGE_SD of the guess in the plane: (x - p) projected on u, v
		final double rMax = RANGE_SD * Math.sqrt(Math.max(g11, g22) + Math.abs(g12));
		final long [] lo = new long[3], hi = new long[3];
		for (int d = 0; d < 3; d++)
		{
			lo[d] = (long) Math.floor((p[d] - rMax - slab) / voxelSize[d]);
			hi[d] = (long) Math.ceil((p[d] + rMax + slab) / voxelSize[d]);
		}
		final ArrayList<double[]> smp = new ArrayList<>();
		final long [] vx = new long[3];
		final double [] dx = new double[3];
		double vMin = Double.POSITIVE_INFINITY, vMax = Double.NEGATIVE_INFINITY;
		for (vx[2] = lo[2]; vx[2] <= hi[2]; vx[2]++)
			for (vx[1] = lo[1]; vx[1] <= hi[1]; vx[1]++)
				for (vx[0] = lo[0]; vx[0] <= hi[0]; vx[0]++)
				{
					for (int d = 0; d < 3; d++)
						dx[d] = vx[d] * voxelSize[d] - p[d];
					if(Math.abs(dx[0] * t[0] + dx[1] * t[1] + dx[2] * t[2]) > slab)
						continue;
					final double du = dx[0] * u[0] + dx[1] * u[1] + dx[2] * u[2], dv = dx[0] * v[0] + dx[1] * v[1] + dx[2] * v[2];
					//inside the window: Mahalanobis distance in the guess
					final double z1 = du / l11, z2 = (dv - l21 * z1) / l22;
					if(z1 * z1 + z2 * z2 > RANGE_SD * RANGE_SD)
						continue;
					ra.setPosition(vx);
					final double val = ra.get().getRealDouble();
					smp.add(new double [] {du, dv, val});
					vMin = Math.min(vMin, val);
					vMax = Math.max(vMax, val);
				}
		final int n = smp.size();
		if(n < 12)
			return null;
		final double [] xu = new double[n], xv = new double[n], val = new double[n];
		for (int k = 0; k < n; k++)
		{
			xu[k] = smp.get(k)[0];
			xv[k] = smp.get(k)[1];
			val[k] = smp.get(k)[2];
		}
		if(!(vMax > vMin))
			return null;
		//parameters: background, amplitude, centre (u, v), log-Cholesky of the covariance (a, b, c: L = [[e^a, 0], [c, e^b]])
		final double [] start = {vMin, vMax - vMin, 0, 0, Math.log(l11), Math.log(l22), l21};
		final MultivariateJacobianFunction model = (final RealVector x) ->
		{
			final double B = x.getEntry(0), A = x.getEntry(1), mu = x.getEntry(2), mv = x.getEntry(3);
			final double ea = Math.exp(x.getEntry(4)), eb = Math.exp(x.getEntry(5)), c = x.getEntry(6);
			//covariance C = L L^T; precision P = C^-1 = L^-T L^-1; L^-1 = [[1/ea, 0], [-c/(ea eb), 1/eb]]
			final double i11 = 1 / ea, i21 = -c / (ea * eb), i22 = 1 / eb;
			final RealVector f = new ArrayRealVector(n);
			final RealMatrix J = new Array2DRowRealMatrix(n, 7);
			for (int k = 0; k < n; k++)
			{
				final double du = xu[k] - mu, dv = xv[k] - mv;
				//z = L^-1 d
				final double z1 = i11 * du, z2 = i21 * du + i22 * dv;
				final double e = Math.exp(-0.5 * (z1 * z1 + z2 * z2));
				f.setEntry(k, B + A * e);
				J.setEntry(k, 0, 1);
				J.setEntry(k, 1, e);
				//d(-0.5 |z|^2) = -(z1 dz1 + z2 dz2)
				final double Ae = A * e;
				//centre: dz1/dmu = -i11, dz2/dmu = -i21, dz2/dmv = -i22
				J.setEntry(k, 2, -Ae * (z1 * -i11 + z2 * -i21));
				J.setEntry(k, 3, -Ae * (z2 * -i22));
				//log ea: i11 = 1/ea -> d i11 = -i11, i21 = -c/(ea eb) -> d i21 = -i21; z1' = -z1, z2' = -i21 du
				J.setEntry(k, 4, -Ae * (z1 * -z1 + z2 * (-i21 * du)));
				//log eb: i21 -> -i21, i22 -> -i22: z2' = -z2
				J.setEntry(k, 5, -Ae * (z2 * -z2));
				//c: d i21 / dc = -1/(ea eb): z2' = -du / (ea eb)
				J.setEntry(k, 6, -Ae * (z2 * (-du / (ea * eb))));
			}
			return new Pair<>(f, J);
		};
		final Optimum opt;
		try
		{
			opt = new LevenbergMarquardtOptimizer().optimize(new LeastSquaresBuilder().model(model).target(val).start(start)
					.maxEvaluations(2000).maxIterations(500).build());
		}
		catch(final RuntimeException e)
		{
			return null;
		}
		final double [] x = opt.getPoint().toArray();
		final double ea = Math.exp(x[4]), eb = Math.exp(x[5]), c = x[6];
		final double c11 = ea * ea, c12 = c * ea, c22 = c * c + eb * eb;
		if(!(x[1] > 0))
			return null;
		//centre within 1.5 guessed SDs (Mahalanobis in the guess)
		final double z1 = x[2] / l11, z2 = (x[3] - l21 * z1) / l22;
		if(z1 * z1 + z2 * z2 > 1.5 * 1.5)
			return null;
		//SDs (eigenvalues of C) within 0.25-4 of the guessed ones (eigenvalues of the guess)
		final double [] ec = eig2(c11, c12, c22), eg = eig2(g11, g12, g22);
		for (int i = 0; i < 2; i++)
		{
			final double r = Math.sqrt(ec[i] / eg[i]);
			if(!(r > 0.25 && r < 4))
				return null;
		}
		return new double [] {c11, c12, c22};
	}

	/** the least squares fits over the kept points (free and xy isotropic), one residual cut; false if nothing is left **/
	boolean solve()
	{
		final boolean [] use = new boolean[cov.size()];
		Arrays.fill(use, true);
		double [] s2 = lsq(use, false);
		if(s2 == null)
			return false;
		//residual per point, cut at 3 x the median
		final double [] res = new double[cov.size()];
		for (int i = 0; i < cov.size(); i++)
			res[i] = residual(i, s2);
		final double [] sr = res.clone();
		Arrays.sort(sr);
		final double cut = 3 * sr[sr.length / 2];
		nKept = 0;
		for (int i = 0; i < cov.size(); i++)
		{
			use[i] = res[i] <= cut;
			if(use[i])
				nKept++;
		}
		s2 = lsq(use, false);
		final double [] i2 = lsq(use, true);
		if(s2 == null || i2 == null)
			return false;
		for (int d = 0; d < 3; d++)
			sd[d] = s2[d] > 0 ? Math.sqrt(s2[d]) : Double.NaN;
		sdIso[0] = i2[0] > 0 ? Math.sqrt(i2[0]) : Double.NaN;
		sdIso[1] = i2[1] > 0 ? Math.sqrt(i2[1]) : Double.NaN;
		//constraint: eigenvalues of the free normal matrix
		final double [][] N = normal(use, false);
		final double [] w = new double[3];
		final double [][] V = new double[3][3];
		bigtrace.linefield.SteerableLineFilter.eigenSym3(new double [] {N[0][0], N[0][1], N[0][2], N[1][1], N[1][2], N[2][2]}, w, V);
		final double [][] NI = normal(use, true);
		final double [] ei = eig2(NI[0][0], NI[0][1], NI[1][1]);
		bIsoConstrained = ei[1] > CONSTRAINED_FRAC * ei[0] && !Double.isNaN(sdIso[0] + sdIso[1]);
		final Integer [] o = {0, 1, 2};
		Arrays.sort(o, (a, b) -> Double.compare(w[b], w[a]));
		for (int k = 0; k < 3; k++)
		{
			normEig[k] = w[o[k]] / Math.max(1e-300, w[o[0]]);
			for (int d = 0; d < 3; d++)
				normVec[k][d] = V[d][o[k]];
		}
		bConstrained = normEig[2] > CONSTRAINED_FRAC && !Double.isNaN(sd[0] + sd[1] + sd[2]);
		pruneTo(use);
		return true;
	}

	/** keeps only the points used **/
	void pruneTo(final boolean [] use)
	{
		for (int i = use.length - 1; i >= 0; i--)
			if(!use[i])
			{
				pos.remove(i); tan.remove(i); cov.remove(i); bu.remove(i); bv.remove(i);
			}
	}

	/** the plane covariance of point i **/
	double [] corrected(final int i)
	{
		return cov.get(i);
	}

	/** rows of the linear model of point i: {cuu, cuv, cvv} = R s2, R 3 x 3 (free) or 3 x 2 (iso: sxy^2, sz^2) **/
	double [][] rows(final int i, final boolean bIso)
	{
		final double [] u = bu.get(i), v = bv.get(i);
		final double [][] R = new double[3][];
		final double [][] full = {
				{u[0] * u[0], u[1] * u[1], u[2] * u[2]},
				{u[0] * v[0], u[1] * v[1], u[2] * v[2]},
				{v[0] * v[0], v[1] * v[1], v[2] * v[2]}};
		for (int r = 0; r < 3; r++)
			R[r] = bIso ? new double [] {full[r][0] + full[r][1], full[r][2]} : full[r];
		return R;
	}

	double [][] normal(final boolean [] use, final boolean bIso)
	{
		final int m = bIso ? 2 : 3;
		final double [][] N = new double[m][m];
		for (int i = 0; i < cov.size(); i++)
		{
			if(!use[i])
				continue;
			final double [][] R = rows(i, bIso);
			for (int r = 0; r < 3; r++)
				for (int a = 0; a < m; a++)
					for (int b = 0; b < m; b++)
						N[a][b] += (r == 1 ? 2 : 1) * R[r][a] * R[r][b];
		}
		return N;
	}

	/** least squares of the kept points (the off-diagonal entry counted twice, as in the Frobenius norm); null if singular **/
	double [] lsq(final boolean [] use, final boolean bIso)
	{
		final int m = bIso ? 2 : 3;
		final double [][] N = normal(use, bIso);
		final double [] y = new double[m];
		for (int i = 0; i < cov.size(); i++)
		{
			if(!use[i])
				continue;
			final double [][] R = rows(i, bIso);
			final double [] c = corrected(i);
			for (int r = 0; r < 3; r++)
				for (int a = 0; a < m; a++)
					y[a] += (r == 1 ? 2 : 1) * R[r][a] * c[r];
		}
		try
		{
			return new org.apache.commons.math3.linear.SingularValueDecomposition(new Array2DRowRealMatrix(N)).getSolver().solve(new ArrayRealVector(y))
					.toArray();
		}
		catch(final RuntimeException e)
		{
			return null;
		}
	}

	double residual(final int i, final double [] s2)
	{
		final double [][] R = rows(i, false);
		final double [] c = corrected(i);
		double r = 0;
		for (int k = 0; k < 3; k++)
		{
			final double e = c[k] - (R[k][0] * s2[0] + R[k][1] * s2[1] + R[k][2] * s2[2]);
			r += (k == 1 ? 2 : 1) * e * e;
		}
		return Math.sqrt(r);
	}

	/** standard errors of the SDs by bootstrap over the kept points **/
	void bootstrap()
	{
		final int n = cov.size();
		if(n < 3 || N_BOOT < 2)
			return;
		final List<double[]> c0 = new ArrayList<>(cov), u0 = new ArrayList<>(bu), v0 = new ArrayList<>(bv);
		final Random rnd = new Random(1);
		final double [][] sF = new double[N_BOOT][], sI = new double[N_BOOT][];
		final boolean [] use = new boolean[n];
		Arrays.fill(use, true);
		for (int b = 0; b < N_BOOT; b++)
		{
			cov.clear(); bu.clear(); bv.clear();
			for (int i = 0; i < n; i++)
			{
				final int k = rnd.nextInt(n);
				cov.add(c0.get(k));
				bu.add(u0.get(k));
				bv.add(v0.get(k));
			}
			sF[b] = lsq(use, false);
			sI[b] = lsq(use, true);
		}
		cov.clear(); cov.addAll(c0); bu.clear(); bu.addAll(u0); bv.clear(); bv.addAll(v0);
		for (int d = 0; d < 3; d++)
			sdSE[d] = sdOfSqrt(sF, d);
		for (int d = 0; d < 2; d++)
			sdIsoSE[d] = sdOfSqrt(sI, d);
	}

	static double sdOfSqrt(final double [][] s, final int d)
	{
		double m = 0, m2 = 0;
		int n = 0;
		for (final double [] x : s)
			if(x != null && x[d] > 0)
			{
				final double v = Math.sqrt(x[d]);
				m += v;
				m2 += v * v;
				n++;
			}
		if(n < 2)
			return Double.NaN;
		m /= n;
		return Math.sqrt(Math.max(0, m2 / n - m * m));
	}

	/** the result for the console; voxelSize to give the SDs in voxels too **/
	public String report(final double [] voxelSize)
	{
		final Locale L = Locale.US;
		final StringBuilder sb = new StringBuilder();
		sb.append(String.format(L, "Curve SD estimate: %d points along the curve, %d too curved, %d fitted, %d kept%n", nPoints, nCurved, nFitted, nKept));
		sb.append(String.format(L, "  start (tracing sigma): x %.3g, y %.3g, z %.3g (physical)%n", sdStart[0], sdStart[1], sdStart[2]));
		sb.append(String.format(L, "  free:          x %.3g +- %.2g, y %.3g +- %.2g, z %.3g +- %.2g (physical); voxels x %.3g, y %.3g, z %.3g%s%n",
				sd[0], sdSE[0], sd[1], sdSE[1], sd[2], sdSE[2], sd[0] / voxelSize[0], sd[1] / voxelSize[1], sd[2] / voxelSize[2],
				bConstrained ? "" : "  NOT CONSTRAINED"));
		sb.append(String.format(L, "  xy isotropic:  xy %.3g +- %.2g, z %.3g +- %.2g (physical); voxels x %.3g, y %.3g, z %.3g%s%n",
				sdIso[0], sdIsoSE[0], sdIso[1], sdIsoSE[1], sdIso[0] / voxelSize[0], sdIso[0] / voxelSize[1], sdIso[1] / voxelSize[2],
				bIsoConstrained ? "" : "  NOT CONSTRAINED"));
		sb.append(String.format(L, "  constraint (normal matrix eigenvalues, relative): %.3g, %.3g, %.3g; weakest along (%.2f, %.2f, %.2f)",
				normEig[0], normEig[1], normEig[2], normVec[2][0], normVec[2][1], normVec[2][2]));
		if(nCurved * 3 > nPoints)
			sb.append(String.format(L, "%n  WARNING: %d of %d points bend within %.1f SDs; the curve bends about as tightly as it is blurred, the estimate may be"
					+ " biased", nCurved, nPoints, MIN_RADIUS_SD));
		return sb.toString();
	}

	/** the estimate for a curve ROI of BigTrace on the analysis channel at the current time point (the whole volume), started from the
	 * tracing sigma; the report (with the ROI's name) for the console **/
	public static < T extends RealType< T > & NativeType< T > > String estimateForRoi(final BigTrace< T > bt, final AbstractCurve3D roi,
			final double [] sdGuessPixels)
	{
		final double [] vox = bt.btData.globCal.clone();
		final double [] guess = new double[3];
		for (int d = 0; d < 3; d++)
			guess[d] = sdGuessPixels[d] * vox[d];
		final List<double[]> pts = new ArrayList<>();
		for (final RealPoint q : roi.getJointSegmentResampled())
			pts.add(q.positionAsDoubleArray());
		final CurveSDEstimate e = new CurveSDEstimate();
		final long t0 = System.nanoTime();
		if(!e.estimate(bt.getTraceInterval(false), vox, pts, guess))
			return "Curve SD estimate, ROI " + roi.getName() + ": no estimate (" + e.nPoints + " points along the curve, " + e.nFitted + " fitted)";
		return e.report(vox).replaceFirst("Curve SD estimate:", "Curve SD estimate, ROI " + roi.getName() + ", " + bt.btData.sVoxelUnit + ":")
				+ String.format(Locale.US, "%n  %.0f ms", (System.nanoTime() - t0) * 1e-6);
	}

	//------------------------------------------------------------------ helpers

	/** e^T diag(g^2) f **/
	static double quad(final double [] e, final double [] f, final double [] g)
	{
		return e[0] * f[0] * g[0] * g[0] + e[1] * f[1] * g[1] * g[1] + e[2] * f[2] * g[2] * g[2];
	}

	/** eigenvalues of the symmetric 2 x 2 [[a, b], [b, c]], largest first **/
	static double [] eig2(final double a, final double b, final double c)
	{
		final double m = 0.5 * (a + c), d = Math.sqrt(0.25 * (a - c) * (a - c) + b * b);
		return new double [] {m + d, m - d};
	}

	/** orthonormal u, v perpendicular to the unit t **/
	static void basis(final double [] t, final double [] u, final double [] v)
	{
		int k = 0;
		for (int d = 1; d < 3; d++)
			if(Math.abs(t[d]) < Math.abs(t[k]))
				k = d;
		final double [] e = new double[3];
		e[k] = 1;
		cross(t, e, u);
		normalize(u);
		cross(t, u, v);
		normalize(v);
	}

	static void cross(final double [] a, final double [] b, final double [] out)
	{
		out[0] = a[1] * b[2] - a[2] * b[1];
		out[1] = a[2] * b[0] - a[0] * b[2];
		out[2] = a[0] * b[1] - a[1] * b[0];
	}

	static boolean normalize(final double [] a)
	{
		final double n = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
		if(!(n > 0))
			return false;
		for (int d = 0; d < 3; d++)
			a[d] /= n;
		return true;
	}

	static double [] sub(final double [] a, final double [] b)
	{
		return new double [] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	static double norm(final double [] a)
	{
		return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
	}

	static double dist(final double [] a, final double [] b)
	{
		final double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
		return Math.sqrt(x * x + y * y + z * z);
	}

	/** the curve at arc length s (j: the segment, or -1 to search) **/
	static double [] at(final List<double[]> c, final double [] arc, final double s, int j)
	{
		if(j < 0)
		{
			j = Arrays.binarySearch(arc, s);
			if(j < 0)
				j = -j - 2;
		}
		j = Math.max(0, Math.min(arc.length - 2, j));
		final double len = arc[j + 1] - arc[j];
		final double f = len > 0 ? Math.min(1, Math.max(0, (s - arc[j]) / len)) : 0;
		final double [] a = c.get(j), b = c.get(j + 1);
		return new double [] {a[0] + f * (b[0] - a[0]), a[1] + f * (b[1] - a[1]), a[2] + f * (b[2] - a[2])};
	}
}
