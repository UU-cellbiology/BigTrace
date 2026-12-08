package bigtrace.junctions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The joint assignment at a junction: all pairings of the entry E (index 0) and the arms, each paired once or left alone
 * (aloneDeg), enumerated depth first: the first one alone, then with each later one in turn. Pair cost JunctionGeometry.pairCost;
 * pairs not allowed (allowed[i][j] false, i < j) are never formed. **/
class ArmMatching
{
	final List<double[]> L;
	final int n;
	final double aloneDeg;
	final double [][] cost;
	/** pairs that may be formed (i < j) **/
	final boolean [][] allowed;
	/** per partner of E (index + 1; 0: E alone): the best total, and the order in which the partners were first met **/
	final double [] best;
	final List<Integer> order = new ArrayList<>();
	/** the cheapest pairing overall (the first met) **/
	double bestTotal = Double.POSITIVE_INFINITY;
	List<int[]> bestPairs = new ArrayList<>();
	private final ArrayList<int[]> stack = new ArrayList<>();

	ArmMatching(final List<double[]> L_, final double aloneDeg_)
	{
		L = L_;
		n = L.size();
		aloneDeg = aloneDeg_;
		cost = new double[n][n];
		for (int i = 0; i < n; i++)
			for (int j = i + 1; j < n; j++)
				cost[i][j] = JunctionGeometry.pairCost(L.get(i), L.get(j));
		best = new double[n + 1];
		Arrays.fill(best, Double.NaN);
		allowed = new boolean[n][n];
		for (final boolean [] a : allowed)
			Arrays.fill(a, true);
	}

	void run()
	{
		final List<Integer> free = new ArrayList<>();
		for (int i = 0; i < n; i++)
			free.add(i);
		rec(free, 0.0, -1);
	}

	private void rec(final List<Integer> free, final double t, final int pe)
	{
		if(free.isEmpty())
		{
			final int key = pe + 1;
			if(Double.isNaN(best[key]))
				order.add(key);
			if(Double.isNaN(best[key]) || t < best[key])
				best[key] = t;
			if(t < bestTotal)
			{
				bestTotal = t;
				bestPairs = new ArrayList<>(stack);
			}
			return;
		}
		final int i = free.get(0);
		final List<Integer> rest = free.subList(1, free.size());
		stack.add(new int [] {i, -1});
		rec(new ArrayList<>(rest), t + aloneDeg, pe);
		stack.remove(stack.size() - 1);
		for (final int j : rest)
		{
			if(!allowed[Math.min(i, j)][Math.max(i, j)])
				continue;
			final List<Integer> r2 = new ArrayList<>(rest);
			r2.remove(Integer.valueOf(j));
			stack.add(new int [] {i, j});
			rec(r2, t + cost[i][j], i == 0 ? j : pe);
			stack.remove(stack.size() - 1);
		}
	}

	/** E's partner (arm index, -1: alone): among the partners whose best total is within tie of the cheapest, the one with E's
	 * cheapest pair, then the cheapest total **/
	int decide(final double tie)
	{
		double b = Double.POSITIVE_INFINITY;
		for (final int k : order)
			b = Math.min(b, best[k]);
		int kBest = -1;
		double c1 = Double.POSITIVE_INFINITY, c2 = Double.POSITIVE_INFINITY;
		for (final int k : order)
		{
			if(!(best[k] <= b + tie))
				continue;
			final double ce = k == 0 ? aloneDeg : cost[0][k - 1];
			if(ce < c1 || (ce == c1 && best[k] < c2))
			{
				c1 = ce;
				c2 = best[k];
				kBest = k;
			}
		}
		//key 0: E alone; key k > 0: L index k - 1, arm index k - 2
		return kBest <= 0 ? -1 : kBest - 2;
	}

	/** the second cheapest against the cheapest best total over E's partners (deg); infinite if there is one option **/
	double margin()
	{
		final double [] ts = new double[order.size()];
		for (int k = 0; k < ts.length; k++)
			ts[k] = best[order.get(k)];
		Arrays.sort(ts);
		return ts.length > 1 ? ts[1] - ts[0] : Double.POSITIVE_INFINITY;
	}

	/** the pairs of the cheapest pairing between two arms (E not in them) **/
	List<int[]> armPairs()
	{
		final List<int[]> out = new ArrayList<>();
		for (final int [] pr : bestPairs)
			if(pr[0] != 0 && pr[1] >= 0 && pr[1] != 0)
				out.add(pr);
		return out;
	}
}
