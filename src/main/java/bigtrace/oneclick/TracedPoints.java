package bigtrace.oneclick;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

/** The points of a trace (working voxels) in a spatial hash of rounded positions, for the self-intersection test of one-click
 * tracing (OneClickCore). **/
public class TracedPoints
{
	private final HashMap<Long, ArrayList<double[]>> cells = new HashMap<>();

	void clear()
	{
		cells.clear();
	}

	public void add(final double [] x)
	{
		cells.computeIfAbsent( key(x), k -> new ArrayList<>() ).add( x.clone() );
	}

	/** removes one point equal to x **/
	public void remove(final double [] x)
	{
		final ArrayList<double[]> cell = cells.get( key(x) );
		if(cell == null)
			return;
		for (int k = cell.size() - 1; k >= 0; k--)
			if(Arrays.equals(cell.get(k), x))
			{
				cell.remove(k);
				return;
			}
	}

	/** a point lies closer than dLim (physical) to x; vs: the voxel size. dLim is at most half of the smallest voxel, so the
	 * neighbouring cells are enough **/
	boolean within(final double [] x, final double [] vs, final double dLim)
	{
		final long [] c = new long[3];
		for (int d = 0; d < 3; d++)
			c[d] = Math.round(x[d]);
		final double dLim2 = dLim * dLim;
		for (long dz = -1; dz <= 1; dz++)
			for (long dy = -1; dy <= 1; dy++)
				for (long dx = -1; dx <= 1; dx++)
				{
					final ArrayList<double[]> cell = cells.get( packKey(c[0] + dx, c[1] + dy, c[2] + dz) );
					if(cell == null)
						continue;
					for (final double [] p : cell)
					{
						double dd = 0;
						for (int d = 0; d < 3; d++)
						{
							final double r = (p[d] - x[d]) * vs[d];
							dd += r * r;
						}
						if(dd < dLim2)
							return true;
					}
				}
		return false;
	}

	static long key(final double [] x)
	{
		return packKey(Math.round(x[0]), Math.round(x[1]), Math.round(x[2]));
	}

	/** packs 3 coordinates (each within +-2^20) into one long **/
	static long packKey(final long x, final long y, final long z)
	{
		final long nOff = 1L << 20;
		final long nMask = (1L << 21) - 1;
		return (((x + nOff) & nMask) << 42) | (((y + nOff) & nMask) << 21) | ((z + nOff) & nMask);
	}
}
