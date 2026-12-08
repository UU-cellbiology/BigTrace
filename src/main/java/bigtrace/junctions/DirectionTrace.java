package bigtrace.junctions;

import java.util.ArrayList;

/** The trace of the current direction in resolve mode (JunctionStepper): per point its position (working voxels) and physical
 * position, the arc length (physical), the trigger signals {mu1, A, ic, icRef} (NaN on joining curves) and the trigger's reason
 * ("" not fired). **/
class DirectionTrace
{
	final ArrayList<double[]> grid = new ArrayList<>();
	final ArrayList<double[]> phys = new ArrayList<>();
	final ArrayList<Double> arc = new ArrayList<>();
	final ArrayList<double[]> sig = new ArrayList<>();
	final ArrayList<String> why = new ArrayList<>();
	/** the line direction at each point (physical, unit, along the tracing) **/
	final ArrayList<double[]> dir = new ArrayList<>();

	void clear()
	{
		grid.clear();
		phys.clear();
		arc.clear();
		sig.clear();
		why.clear();
		dir.clear();
	}

	int size()
	{
		return grid.size();
	}

	int last()
	{
		return grid.size() - 1;
	}

	/** adds a point: g working voxels, p physical **/
	void add(final double [] g, final double [] p, final double [] signals, final String reason, final double [] direction)
	{
		dir.add(direction.clone());
		arc.add(phys.isEmpty() ? 0.0 : arc.get(arc.size() - 1) + Math.sqrt(JunctionGeometry.d2(p, phys.get(phys.size() - 1))));
		grid.add(g.clone());
		phys.add(p);
		sig.add(signals);
		why.add(reason);
	}

	void removeLast()
	{
		final int k = last();
		grid.remove(k);
		phys.remove(k);
		arc.remove(k);
		sig.remove(k);
		why.remove(k);
		dir.remove(k);
	}
}
