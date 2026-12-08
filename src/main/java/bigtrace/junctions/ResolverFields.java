package bigtrace.junctions;

import java.util.ArrayList;
import java.util.List;

import net.imglib2.type.numeric.RealType;
import bigtrace.linefield.LineField;
import bigtrace.linefield.MovingBoxLineField;
import bigtrace.oneclick.OneClickCore;

/** How the junction resolver looks at the image: fields computed once over the region it needs (MovingBoxLineField.fixed), on the
 * trace's grid and with its background, and a stepper (walker) on them for line points and short traces. Units: PSF SDs (psf, the
 * tracing sigma, physical, per axis) and physical positions (input voxels times the voxel size). **/
class ResolverFields < T extends RealType< T > >
{
	final OneClickCore< T > core;
	/** steps on the fields (line points, the backward trace from the start); made with the first field **/
	OneClickCore< T > walker = null;
	/** the PSF SDs, physical **/
	final double [] psf = new double[3];

	ResolverFields(final OneClickCore< T > core_)
	{
		core = core_;
	}

	/** the PSF SDs (physical) from the core's settings **/
	void units()
	{
		for (int d = 0; d < 3; d++)
			psf[d] = core.sigma[d] * core.voxelSize[d];
	}

	/** distance in PSF SDs **/
	double nd(final double [] a, final double [] b)
	{
		return JunctionGeometry.nd(a, b, psf);
	}

	/** a field over the box from lo to hi (physical) widened by margin SDs, on the trace's grid; null if it is outside of the image.
	 * The walker steps on it afterwards. **/
	MovingBoxLineField< T > region(final double [] lo, final double [] hi, final double margin)
	{
		final double [] a = new double[3], b = new double[3];
		for (int d = 0; d < 3; d++)
		{
			a[d] = (lo[d] - margin * psf[d]) / core.voxelSize[d];
			b[d] = (hi[d] + margin * psf[d]) / core.voxelSize[d];
		}
		final double [] ga = core.field.toGrid(a), gb = core.field.toGrid(b);
		final long [] gMin = new long[3], gMax = new long[3];
		for (int d = 0; d < 3; d++)
		{
			gMin[d] = (long) Math.floor(ga[d]);
			gMax[d] = (long) Math.ceil(gb[d]);
		}
		final MovingBoxLineField< T > f = MovingBoxLineField.fixed(core.sigma, core.bDownsample, core.dDownsampleSigma, core.oob, core.nThreads,
				core.input, gMin, gMax, core.field.background(), core.dTubenessAlpha);
		if(f != null)
		{
			if(walker == null)
				walker = new OneClickCore<>();
			for (int d = 0; d < 3; d++)
			{
				walker.sigma[d] = core.sigma[d];
				walker.voxelSize[d] = core.voxelSize[d];
			}
			walker.dDirectionality = core.dDirectionality;
			walker.dTubenessAlpha = core.dTubenessAlpha;
			walker.attach(f, core.input);
		}
		return f;
	}

	/** the box lo-hi (physical) around all points of pts, widened by r SDs **/
	void bounds(final List<double[]> pts, final double r, final double [] lo, final double [] hi)
	{
		java.util.Arrays.fill(lo, Double.POSITIVE_INFINITY);
		java.util.Arrays.fill(hi, Double.NEGATIVE_INFINITY);
		for (final double [] s : pts)
			for (int d = 0; d < 3; d++)
			{
				lo[d] = Math.min(lo[d], s[d] - r * psf[d]);
				hi[d] = Math.max(hi[d], s[d] + r * psf[d]);
			}
	}

	/** physical position of the grid position g of the field f **/
	double [] phys(final LineField f, final double [] g)
	{
		final double [] x = f.toInput(g);
		for (int d = 0; d < 3; d++)
			x[d] *= core.voxelSize[d];
		return x;
	}

	/** physical position of the grid voxel v of the field f **/
	double [] phys(final LineField f, final long [] v)
	{
		return phys(f, new double [] {v[0], v[1], v[2]});
	}

	/** the grid voxel of the physical position x **/
	long [] gridVoxel(final double [] x)
	{
		final double [] in = new double[3];
		for (int d = 0; d < 3; d++)
			in[d] = Math.round(x[d] / core.voxelSize[d]);
		final double [] g = core.field.toGrid(in);
		return new long [] {Math.round(g[0]), Math.round(g[1]), Math.round(g[2])};
	}

	/** voxel range (grid) of the physical box lo-hi, within the field's box **/
	void voxelRange(final MovingBoxLineField< ? > f, final double [] lo, final double [] hi, final long [] vMin, final long [] vMax)
	{
		final double [] a = new double[3], b = new double[3];
		for (int d = 0; d < 3; d++)
		{
			a[d] = lo[d] / core.voxelSize[d];
			b[d] = hi[d] / core.voxelSize[d];
		}
		final double [] ga = f.toGrid(a), gb = f.toGrid(b);
		for (int d = 0; d < 3; d++)
		{
			vMin[d] = Math.max(f.box.boxMin[d], (long) Math.floor(ga[d]));
			vMax[d] = Math.min(f.box.boxMin[d] + f.box.dims[d] - 1, (long) Math.ceil(gb[d]));
		}
	}

	/** one-click stepping on the field last made (region) from q (physical) along d for up to len SDs (physical points, q first) **/
	List<double[]> outward(final double [] q, final double [] d, final double len)
	{
		final double SD = psf[0];
		final List<double[]> out = new ArrayList<>();
		out.add(new double [] {q[0], q[1], q[2]});
		walker.clearTrace();
		walker.begin(new double [] {q[0] / core.voxelSize[0], q[1] / core.voxelSize[1], q[2] / core.voxelSize[2]}, d.clone());
		double a = 0;
		double [] s;
		int steps = 0;
		while ((s = walker.step()) != null && steps++ < 200)
		{
			final double [] x = {s[0] * core.voxelSize[0], s[1] * core.voxelSize[1], s[2] * core.voxelSize[2]};
			a += Math.sqrt(JunctionGeometry.d2(x, out.get(out.size() - 1)));
			out.add(x);
			if(a >= len * SD)
				break;
		}
		return out;
	}
}
