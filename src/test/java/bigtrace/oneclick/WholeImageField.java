package bigtrace.oneclick;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import bigtrace.linefield.LineField;
import bigtrace.linefield.MathBox;
import net.imglib2.FinalInterval;
import net.imglib2.Interval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.algorithm.convolution.Convolution;
import net.imglib2.type.numeric.RealType;
import net.imglib2.view.Views;

/** For experiments: a LineField computed once for the whole image (full resolution), the image continued beyond its borders
 * by oob (MODE: the mode of the whole image). Lets searches and back-traces look anywhere in the image. **/
public class WholeImageField< T extends RealType< T > > implements LineField
{
	final MathBox box;
	final double [] sigma;
	final Interval grid;
	/** background: the mode of the whole image (as MovingBoxLineField estimates it from a box) **/
	final double bg;

	public WholeImageField(final RandomAccessibleInterval< T > img, final double [] sigma_, final MathBox.OutOfBounds oob, final int nThreads)
	{
		sigma = sigma_.clone();
		grid = new FinalInterval(img);
		box = new MathBox(img.dimensionsAsLongArray());
		box.setScale(sigma);
		box.enableGradient();
		box.enableSmoothed();
		box.setMin(img.minAsLongArray());
		final ExecutorService es = Executors.newFixedThreadPool(Math.max(1, nThreads));
		@SuppressWarnings( "rawtypes" )
		final Convolution [] conv = MathBox.derivativeConvolutions(sigma, sigma, es);
		bg = MathBox.estimateMode(Views.iterable(img));
		box.compute(MathBox.extend(img, oob, bg), conv, nThreads, es);
		box.computeSmoothed(MathBox.extend(img, oob, bg), MathBox.smoothingConvolution(sigma, es));
		es.shutdown();
	}

	@Override
	public long [] downsampling()
	{
		return new long [] {1, 1, 1};
	}

	@Override
	public double [] gridSigma()
	{
		return sigma;
	}

	@Override
	public Interval gridInterval()
	{
		return grid;
	}

	@Override
	public boolean ensure(final double [] x)
	{
		return false;
	}

	@Override
	public Interval availableInputInterval()
	{
		return grid;
	}

	@Override
	public double saliencyAtVoxel(final long [] v)
	{
		return box.saliencyAtVoxel(v);
	}

	@Override
	public double saliencyAndVectorAtVoxel(final long [] v, final double [] vecOut)
	{
		return box.saliencyAndVectorAtVoxel(v, vecOut);
	}

	@Override
	public boolean hessianAtVoxel(final long [] v, final double [] h)
	{
		return box.hessianAtVoxel(v, h);
	}

	@Override
	public boolean gradientAtVoxel(final long [] v, final double [] g)
	{
		return box.gradientAtVoxel(v, g);
	}

	@Override
	public void normToGridDir(final double [] tn, final double [] out)
	{
		box.normToGridDir(tn, out);
	}

	@Override
	public double smoothedAt(final double [] x)
	{
		return box.smoothedAt(x);
	}

	@Override
	public double background()
	{
		return bg;
	}

	@Override
	public void release()
	{}
}
