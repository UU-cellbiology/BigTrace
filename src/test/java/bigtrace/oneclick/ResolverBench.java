package bigtrace.oneclick;

import java.io.File;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import bigtrace.junctions.JunctionDecision;
import bigtrace.junctions.FilamentTrigger;
import bigtrace.linefield.MathBox;
import bigtrace.oneclick.OneClickCore;
import bigtrace.oneclick.MultiFilamentCases.MCase;
import bigtrace.oneclick.MultiFilamentCases.Probe;
import bigtrace.oneclick.MultiFilamentCases.Role;
import bigtrace.oneclick.SyntheticCase.Curve;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.FloatArray;
import net.imglib2.type.numeric.real.FloatType;

/** D0 of "Findings: one-click tracing on real data": the resolver built into OneClickCore (bResolve) on the R1 test set.
 * Every probe is traced with the resolver on; the first junction's decision is written with the arms labelled against the known
 * filaments as in JunctionBench (own, other, back, noise), for comparison with the bench's decisions (r8.py, trust the stepper),
 * and the whole trace is scored as in MultiFilamentBench.
 * decisions.csv: one row per probe (key as JunctionBench, det "all").
 * -arms: also arms.csv, one row per arm of the first decision: mu1 (the trigger's ball) at the arm point, its saliency and
 * orientation-corrected brightness against the trace's (the brightness median 4-12 SDs before the entry), the number of
 * branches leaving spheres of 2, 3 and 4 SDs around it, and against the known filaments: how many lie within 1.5 SDs of it and the
 * distance to the nearest filament end among those.
 * -dets: the trigger's detector set (all, or e.g. mu1, A+mu1). -rtube: the tube radius in SDs (5 by default).
 * -joins: also joins.csv, one row per join (ARM, BRIDGE decision, any of the trace) with OneClickCore.bJoinDiag (observe-only): the
 * target's and the stepper's exit labels, the saliency along the joining curve and how close the stepper, run on, came to the target.
 * -perclick: the input is set again before every probe, as one-click tracing does on every click (see MultiFilamentBench).
 * -connect frac: connectivity through the tube (FilamentResolver.bConnect, CONNECT_FRAC = frac): only arms joined through non-empty
 * voxels are paired, the entry joins its arm along the path, no bridge; decisions.csv then also holds, for the first decision, the
 * arms in the entry's component (conn_cats) and the number of components among the entry and the arms (n_comp).
 * -sato alpha: connectivity on the line measure of Sato et al. 1998 (FilamentResolver.CONNECT_SATO) instead of the saliency.
 * -sepext L: after a stepper stop the stretch goes on straight to L SDs from the entry (FilamentResolver.SEP_EXT_SD); columns
 * sep_ext_sd (first decision, the length added, PSF SDs) and n_ext (decisions extended)
 * -eback b: with mu1 among the signals that fired, the entry b SDs of trace before the trigger point (FilamentResolver.ENTRY_BACK_SD);
 * columns eback (first decision moved back: 1, else 0) and n_eback (decisions moved back). -ebackhead b: only the heading is taken
 * there, the entry stays at the trigger point (FilamentResolver.ENTRY_BACK_HEADING)
 * -alone n, -masksd r: the entry left alone (FilamentResolver.ALONE, MASK_SD); with -connect the columns alone (A, B, C) and escaped
 * (MASKED: the stepper left the tube) of the first decision, and the MASKED decisions of the trace and how many escaped.
 * -preset: the resolver set by FilamentResolver.setUserPreset (the setting of the plugin), after the options above (it overrides
 * -rtube, -connect, -sato, -alone, -masksd, -sepext, -eback/-ebackhead; their columns are written as with those options given)
 * -tube: tube.csv and shell.csv, the first decision's tube against the junction and the arms it could find (see bTube).
 * -profile: profile.csv, one row per decision with the time of its parts (JunctionDecision.msField etc.).
 * -paths: paths.csv, the first decision's path from the entry to every arm through the tube (FilamentResolver.bArmPaths; needs the
 * connectivity, e.g. -preset), one row per arm, with the entry, the arm, its label and pair cost; the decisions unchanged.
 * Usage: ResolverBench [-family ...] [-data A,D2] [-snr 0,3] [-out dir] [-arms] [-joins] [-dets set] [-rtube sd] [-perclick] [-connect frac] [-sato alpha] [-alone n] [-masksd r] **/
public class ResolverBench
{
	static final double SD = MultiFilamentCases.SD;

	public static void main(final String [] args) throws Exception
	{
		List<String> families = Arrays.asList("crossing", "contact", "bundle", "kiss", "gap", "single");
		List<String> datas = Arrays.asList(MultiFilamentCases.DATA);
		double [] snrs = {0, 3};
		String sOut = "d0";
		for (int i = 0; i < args.length; i++)
		{
			switch(args[i])
			{
				case "-family": families = Arrays.asList(args[++i].split(",")); break;
				case "-data": datas = Arrays.asList(args[++i].split(",")); break;
				case "-snr": snrs = Arrays.stream(args[++i].split(",")).mapToDouble(Double::parseDouble).toArray(); break;
				case "-out": sOut = args[++i]; break;
				case "-arms": bArms = true; break;
				case "-joins": bJoins = true; break;
				case "-perclick": MultiFilamentBench.bPerClick = true; break;
				case "-dets": sDets = args[++i]; break;
				case "-rtube": dRTube = Double.parseDouble(args[++i]); break;
				case "-connect": dConnect = Double.parseDouble(args[++i]); break;
				case "-sato": dSato = Double.parseDouble(args[++i]); break;
				case "-alone": nAlone = Integer.parseInt(args[++i]); break;
				case "-masksd": dMaskSD = Double.parseDouble(args[++i]); break;
				case "-sepext": dSepExt = Double.parseDouble(args[++i]); break;
				case "-eback": dEBack = Double.parseDouble(args[++i]); break;
				case "-ebackhead": dEBack = Double.parseDouble(args[++i]); bEBackHead = true; break;
				case "-preset": bPreset = true; break;
				case "-tube": bTube = true; break;
				case "-profile": bProfile = true; break;
				case "-paths": bPaths = true; break;
				case "-salreftrail": bSalRefTrail = Boolean.parseBoolean(args[++i]); break;
				case "-sepmax": dSepMax = Double.parseDouble(args[++i]); break;
				case "-salfrac": dSalFrac = Double.parseDouble(args[++i]); break;
				case "-turnmax": dTurnMax = Double.parseDouble(args[++i]); break;
				case "-borderjunction": bBorderJunction = Boolean.parseBoolean(args[++i]); break;
				case "-holdjoin": sHoldJoin = args[++i]; break;
				case "-keeptoshell": bKeepToShell = Boolean.parseBoolean(args[++i]); break;
				case "-headjoin": bHeadJoin = Boolean.parseBoolean(args[++i]); break;
				case "-maskedstall": bMaskedStall = Boolean.parseBoolean(args[++i]); break;
				case "-ebackstall": bEBackStall = Boolean.parseBoolean(args[++i]); break;
				case "-ebackb": bEBackB = true; break;
				case "-noebackb": bEBackB = false; break;
				case "-mu1pow": MultiFilamentBench.dMu1Pow = Double.parseDouble(args[++i]); break;
				case "-saliency": MultiFilamentBench.dTubeness = Double.NaN; MultiFilamentBench.dMu1Pow = 1.0; bigtrace.linefield.SteerableLineFilter.bTubenessOneSided = false; break;
				case "-twosided": bigtrace.linefield.SteerableLineFilter.bTubenessOneSided = false; break;
				default:
					final int iDay = parseDayOption(args, i);
					if(iDay < 0)
					{
						System.out.println("unknown option " + args[i]);
						return;
					}
					i = iDay;
			}
		}
		new File(sOut).mkdirs();
		final long tStart = System.currentTimeMillis();
		try (PrintWriter w = new PrintWriter(new File(sOut, "decisions.csv"));
				PrintWriter wa = bArms ? new PrintWriter(new File(sOut, "arms.csv")) : null)
		{
			if(bPaths)
			{
				wq = new PrintWriter(new File(sOut, "paths.csv"));
				wq.println(KEYCOLS + ",outcome,kind,why,margin,n_arms,choice,arm_final,stepper_arm,p0x,p0y,p0z,t0x,t0y,t0z,arm,cat,pair_cost,"
						+ "connected,ax,ay,az,adx,ady,adz,n_path,path");
			}
			if(bProfile)
			{
				wp = new PrintWriter(new File(sOut, "profile.csv"));
				wp.println(KEYCOLS + ",outcome,trace_ms,trace_sd,n_dec,dec,why,kind,n_arms,arc_trig_sd,stretch_sd,field_vox,ms,ms_behind,ms_field,"
						+ "ms_arms,ms_connect,ms_rest,ms_step");
			}
			if(bTube)
			{
				wt = new PrintWriter(new File(sOut, "tube.csv"));
				wt.println(KEYCOLS + ",outcome,kind,why,final_cat,r_tube,p0_rel_sd,pS_rel_sd,p0_off_sd,pS_off_sd,ev_axis_sd,stretch_sd,n_arms,"
						+ "n_exp_own,n_exp_other,n_exp_back,n_exp_near,n_hit_own,n_hit_other,n_unmatched");
				ws = new PrintWriter(new File(sOut, "shell.csv"));
				ws.println(KEYCOLS + ",kind,why,final_cat,xing,cat,near_trace,inside_image,angle_deg,rel_sd,arm,arm_dist_sd,arm_sal_rel,arm_angle_deg");
			}
			if(bJoins)
			{
				wj = new PrintWriter(new File(sOut, "joins.csv"));
				wj.println("family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,outcome,n_dec,dec,why,kind,target_cat,stepper_cat,"
						+ "target_sd,join_len_sd,join_dark_sd,join_dark_frac,join_min_sal,step_reach_sd,step_arc_sd,step_stalled,step_end_cat");
			}
			if(wa != null)
				wa.println("family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,outcome,n_dec,kind,arm,cat,is_choice,is_taken,is_stepper,"
						+ "x,y,z,dx,dy,dz,dist,sal_rel,mu1,bright,nb2,nb3,nb4,n_fil_near,d_end");
			w.println("family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role,det,outcome,stop,points,wrong_sd,ms,n_dec,"
					+ "trig_arc_sd,trig_why,follow_sd,n_arms,arm_cats,stepper_cat,choice_cat,final_cat,kind,margin,trusted,dec_ms,sal_ref,dec_ms_sum"
					+ (Double.isNaN(dConnect) ? "" : ",conn_cats,n_comp,alone,escaped,n_masked,n_escaped")
					+ (dSepExt > 0 ? ",sep_ext_sd,n_ext" : "")
					+ (dEBack > 0 ? ",eback,n_eback" : ""));
			for (int ds = 0; ds < MultiFilamentCases.DATA.length; ds++)
			{
				if(!datas.contains(MultiFilamentCases.DATA[ds]))
					continue;
				for (final MCase c : MultiFilamentCases.all(ds, families))
				{
					final ArrayImg<FloatType, FloatArray> clean = c.render(0);
					for (final double snr : snrs)
						for (int seed = 1; seed <= (snr > 0 ? 2 : 1); seed++)
							runImage(c, SyntheticCase.withNoise(clean, snr, (long) (snr * 1000 + seed * 17)), snr, seed, w, wa);
					w.flush();
					if(wa != null)
						wa.flush();
					if(wj != null)
						wj.flush();
					if(wp != null)
						wp.flush();
					if(wq != null)
						wq.flush();
					if(wt != null)
					{
						wt.flush();
						ws.flush();
					}
					System.out.println(MultiFilamentCases.DATA[ds] + " " + c.name());
				}
			}
		}
		if(wj != null)
			wj.close();
		if(wp != null)
			wp.close();
		if(wq != null)
			wq.close();
		if(wt != null)
		{
			wt.close();
			ws.close();
		}
		System.out.printf(Locale.US, "done, %.0f s%n", (System.currentTimeMillis() - tStart) / 1000.0);
	}

	static boolean bArms = false;

	/** tube.csv and shell.csv (-tube, observe-only): where the first decision's tube lies against the junction and which arms it could
	 * have found. Per decision: entry and separation point along the own filament relative to the event (SDs, positive beyond it in
	 * the trace's direction) and their distance to the own filament, the event's distance to the stretch (the tube's axis), the
	 * stretch's length; the expected arms = the points where a known filament crosses the tube's shell (distance R_TUBE from the
	 * stretch), labelled as the arms are (own, other, back); "near" those within 2 SDs of the trace before the entry (excluded by the
	 * arm search); hit = an arm within 1.5 SDs of the crossing. Per crossing (shell.csv): its label, whether near the trace or outside
	 * the image, the angle between the filament and the shell's outward normal, its position along its filament relative to the
	 * event's nearest point, and the nearest arm (distance, saliency relative to salRef, its angle to the filament) **/
	static boolean bTube = false;
	static PrintWriter wt, ws;
	/** -profile: profile.csv **/
	static boolean bProfile = false;
	static PrintWriter wp;
	/** -paths: paths.csv **/
	static boolean bPaths = false;
	static PrintWriter wq;
	static final String KEYCOLS = "family,config,p1,p2,variant,dataset,snr,seed,probe,fil,role";

	/** joins.csv (-joins) **/
	static boolean bJoins = false;
	static PrintWriter wj;
	/** the trigger's detector set: all, or signals joined by + (mu1, A, B) **/
	static String sDets = "all";
	/** the radius of the tube the arms are found on (SDs; FilamentResolver.R_TUBE) **/
	static double dRTube = 5;
	/** connectivity (-connect): CONNECT_FRAC, NaN off **/
	static double dConnect = Double.NaN;
	/** connectivity on the Sato measure with this alpha (-sato), NaN: the saliency **/
	static double dSato = Double.NaN;
	/** the entry left alone (-alone, FilamentResolver.ALONE) and the mask radius (-masksd, MASK_SD) **/
	static int nAlone = 0;
	static double dMaskSD = 1.5;
	/** the stretch after a stepper stop (-sepext, FilamentResolver.SEP_EXT_SD) **/
	static double dSepExt = 0;
	/** FilamentResolver.PATH_TIE_DEG (-pathtie deg), applied after -preset; NaN: as set **/
	static double dPathTie = Double.NaN;
	/** FilamentResolver.PATH_TIE_JOINT (-pathtiejoint) **/
	static Boolean bPathTieJoint = null;
	/** FilamentResolver.PATH_LEN_DEG (-pathlen deg) **/
	static double dPathLen = Double.NaN;
	/** options of 2026-12-14, applied after -preset (null / NaN: as set): -salreftrail b, -salreftrailall b, -salrefcombine n, -sepmax sd, -salfrac f, -turnmax deg,
	 * -borderjunction b, -holdjoin sd|NaN, -keeptoshell b, -headjoin b, -ebackstall b (as OneClickReplay) **/
	static int nSalRefCombine = -1;
	static Boolean bSalRefTrail = null, bSalRefTrailAll = null, bBorderJunction = null, bKeepToShell = null, bHeadJoin = null, bEBackStall = null, bMaskedStall = null, bSepNext = null;
	static int nSepExtend = -1;
	static double dSepMax = Double.NaN, dSalFrac = Double.NaN, dTurnMax = Double.NaN;
	static String sHoldJoin = null;
	/** the entry before the trigger point when mu1 fired (-eback, FilamentResolver.ENTRY_BACK_SD) **/
	static double dEBack = 0;
	static boolean bEBackHead = false;
	/** FilamentResolver.setUserPreset (-preset) **/
	static boolean bPreset = false;
	/** FilamentResolver.ENTRY_BACK_B after the preset (null: as the code, on in the preset only; -ebackb on, -noebackb off) **/
	static Boolean bEBackB = null;

	/** the options of 2026-12-14 (-salreftrail b, -salreftrailall b, -salrefcombine n, -sepmax sd, -salfrac f, -turnmax deg, -borderjunction b, -holdjoin sd|NaN, -keeptoshell b,
	 * -headjoin b, -ebackstall b, -maskedstall b, -sepnext b, -sepextend n, -pathtie deg, -pathtiejoint [b], -pathlen deg): parses the one at args[i] into the fields; returns the index of its value, or -1 if
	 * args[i] is not one of them (also used by ResolverExamples) **/
	static int parseDayOption(final String [] args, final int i)
	{
		switch (args[i])
		{
			case "-salreftrail": bSalRefTrail = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-salreftrailall": bSalRefTrailAll = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-salrefcombine": nSalRefCombine = Integer.parseInt(args[i + 1]); return i + 1;
			case "-sepmax": dSepMax = Double.parseDouble(args[i + 1]); return i + 1;
			case "-salfrac": dSalFrac = Double.parseDouble(args[i + 1]); return i + 1;
			case "-turnmax": dTurnMax = Double.parseDouble(args[i + 1]); return i + 1;
			case "-borderjunction": bBorderJunction = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-holdjoin": sHoldJoin = args[i + 1]; return i + 1;
			case "-keeptoshell": bKeepToShell = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-headjoin": bHeadJoin = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-ebackstall": bEBackStall = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-maskedstall": bMaskedStall = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-sepnext": bSepNext = Boolean.parseBoolean(args[i + 1]); return i + 1;
			case "-sepextend": nSepExtend = Integer.parseInt(args[i + 1]); return i + 1;
			case "-pathtie": dPathTie = Double.parseDouble(args[i + 1]); return i + 1;
			case "-pathlen": dPathLen = Double.parseDouble(args[i + 1]); return i + 1;
			case "-pathtiejoint":
				//the value is optional (true when left out)
				if(i + 1 < args.length && (args[i + 1].equals("true") || args[i + 1].equals("false")))
				{
					bPathTieJoint = Boolean.parseBoolean(args[i + 1]);
					return i + 1;
				}
				bPathTieJoint = true;
				return i;
			default: return -1;
		}
	}

	/** the options of 2026-12-14 as given (after -preset) **/
	static void applyDayOptions(final OneClickCore< ? > core)
	{
		if(bSalRefTrail != null)
			core.resolver.SAL_REF_TRAIL = bSalRefTrail;
		if(bSalRefTrailAll != null)
			core.resolver.SAL_REF_TRAIL_ALL = bSalRefTrailAll;
		if(nSalRefCombine >= 0)
			core.resolver.SAL_REF_COMBINE = nSalRefCombine;
		if(!Double.isNaN(dSepMax))
			core.resolver.SEP_MAX_SD = dSepMax;
		if(!Double.isNaN(dSalFrac))
			core.resolver.SAL_FRAC = dSalFrac;
		if(!Double.isNaN(dTurnMax))
			core.resolver.TURN_MAX_DEG = dTurnMax;
		if(bBorderJunction != null)
			core.bBorderJunction = bBorderJunction;
		if(sHoldJoin != null)
			core.dTriggerStartJoinSD = Double.parseDouble(sHoldJoin);
		if(bKeepToShell != null)
			core.bKeepToShell = bKeepToShell;
		if(bHeadJoin != null)
			core.bHeadAfterJoin = bHeadJoin;
		if(bMaskedStall != null)
			core.bMaskedStall = bMaskedStall;
		if(bEBackStall != null)
			core.resolver.ENTRY_BACK_STALL = bEBackStall;
		if(bSepNext != null)
			core.resolver.SEP_NEXT_JUNCTION = bSepNext;
		if(nSepExtend >= 0)
			core.resolver.SEP_EXTEND = nSepExtend;
		if(!Double.isNaN(dPathTie))
			core.resolver.PATH_TIE_DEG = dPathTie;
		if(bPathTieJoint != null)
			core.resolver.PATH_TIE_JOINT = bPathTieJoint;
		if(!Double.isNaN(dPathLen))
			core.resolver.PATH_LEN_DEG = dPathLen;
	}

	static void runImage(final MCase c, final ArrayImg<FloatType, FloatArray> img, final double snr, final int seed, final PrintWriter w,
			final PrintWriter wa)
	{
		final double [] vox = c.voxel(), psf = c.psf();
		final OneClickCore<FloatType> core = new OneClickCore<>();
		for (int d = 0; d < 3; d++)
		{
			core.sigma[d] = psf[d] / vox[d];
			core.voxelSize[d] = vox[d];
		}
		core.bResolve = true;
		core.dTubenessAlpha = MultiFilamentBench.dTubeness;
		core.trigger.MU1_POWER = MultiFilamentBench.dMu1Pow;
		core.resolver.R_TUBE = dRTube;
		core.resolver.bConnect = !Double.isNaN(dConnect);
		if(core.resolver.bConnect)
			core.resolver.CONNECT_FRAC = dConnect;
		core.resolver.CONNECT_SATO = dSato;
		core.resolver.ALONE = nAlone;
		core.resolver.MASK_SD = dMaskSD;
		core.resolver.SEP_EXT_SD = dSepExt;
		core.resolver.ENTRY_BACK_SD = dEBack;
		core.resolver.ENTRY_BACK_HEADING = bEBackHead;
		if(bPreset)
			core.resolver.setUserPreset();
		if(bEBackB != null)
			core.resolver.ENTRY_BACK_B = bEBackB;
		applyDayOptions(core);
		core.resolver.bArmPaths = bPaths;
		core.bJoinDiag = bJoins;
		if(!sDets.equals("all"))
		{
			final List<String> ds = Arrays.asList(sDets.split("\\+"));
			core.trigger.bMu1 = ds.contains("mu1");
			core.trigger.bA = ds.contains("A");
			core.trigger.bB = ds.contains("B");
		}
		core.init();
		core.setInput(img);
		final WholeImageField<FloatType> whole = wa == null ? null
				: new WholeImageField<>(img, new double [] {psf[0] / vox[0], psf[1] / vox[1], psf[2] / vox[2]}, MathBox.OutOfBounds.MODE, core.nThreads);
		for (int k = 0; k < c.probes.size(); k++)
		{
			final Probe p = c.probes.get(k);
			if(p.role == Role.PARALLEL)
				continue;
			final MultiFilamentBench.Result r = new MultiFilamentBench.Result();
			r.c = c;
			r.p = p;
			if(MultiFilamentBench.bPerClick)
				core.setInput(img);
			final long t0 = System.nanoTime();
			final List<double[]> pts = MultiFilamentBench.trace(core, c, p, r);
			final double ms = (System.nanoTime() - t0) / 1e6;
			if(pts.size() < 2)
				continue;
			MultiFilamentBench.score(c, p, pts, r);
			final StringBuilder sb = new StringBuilder();
			sb.append(String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,all,%s,%s,%d,%.2f,%.1f,%d", c.family, c.config, c.p1, c.p2,
					c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role, r.outcome, r.stop, pts.size(),
					r.wrongSD, ms, core.decisions.size()));
			if(core.decisions.isEmpty())
				sb.append(",,,,,,,,,,,,,");
			else
			{
				final JunctionDecision dc = core.decisions.get(0);
				//labels as in JunctionBench
				final Curve own = c.fils.get(p.fil).c;
				final double [] ev = own.p.get(own.indexAt(p.sEvent));
				final double [] sRef = new double[c.fils.size()];
				for (int j = 0; j < c.fils.size(); j++)
				{
					final Curve f = c.fils.get(j).c;
					sRef[j] = j == p.fil ? p.sEvent : f.s.get(MultiFilamentCases.nearest(f, ev));
				}
				if(p.role == Role.SINGLE)
					sRef[p.fil] = own.s.get(MultiFilamentCases.nearest(own, dc.p0));
				final int ownSide = p.sEvent > p.sClick ? 1 : -1;
				final String [] cats = new String[dc.arms.size()];
				for (int j = 0; j < cats.length; j++)
					cats[j] = cat(c, p, dc.arms.get(j), sRef, ownSide);
				final String choice = dc.choice >= 0 ? cats[dc.choice] : dc.bridge != null ? cat(c, p, dc.bridge, sRef, ownSide) : "stop";
				final String fin;
				switch (dc.kind)
				{
					case KEEP: case ARM: fin = dc.arm >= 0 ? cats[dc.arm] : "none"; break;
					case MASKED: fin = "masked"; break;
					case BRIDGE: fin = cat(c, p, dc.bridge, sRef, ownSide); break;
					default: fin = "stop";
				}
				if(wq != null && dc.armPaths != null)
					writePaths(c, p, k, snr, seed, r, dc, cats);
				sb.append(String.format(Locale.US, ",%.2f,%s,%.2f,%d,%s,%s,%s,%s,%s,%.3f,%d,%.1f,%.5g", dc.arcTrig / SD,
						dc.why, dc.arcFollow / SD, dc.arms.size(), String.join(" ", cats),
						dc.stepperArm >= 0 ? cats[dc.stepperArm] : "", choice, fin, dc.kind, dc.margin, dc.trusted ? 1 : 0, dc.ms, dc.salRef));
			}
			double msSum = 0;
			for (final JunctionDecision d : core.decisions)
				msSum += d.ms;
			sb.append(String.format(Locale.US, ",%.1f", msSum));
			if(!Double.isNaN(dConnect))
			{
				sb.append(core.decisions.isEmpty() || core.decisions.get(0).comp == null ? ",,,," : connCols(c, p, core.decisions.get(0)));
				int nm = 0, ne = 0;
				for (final JunctionDecision d : core.decisions)
					if(d.kind == JunctionDecision.Kind.MASKED)
					{
						nm++;
						ne += d.escaped ? 1 : 0;
					}
				sb.append("," + nm + "," + ne);
			}
			if(dSepExt > 0)
			{
				int nx = 0;
				for (final JunctionDecision d : core.decisions)
					nx += d.sepExtSD > 0 ? 1 : 0;
				sb.append(String.format(Locale.US, ",%s,%d", core.decisions.isEmpty() ? "" : String.format(Locale.US, "%.2f",
						core.decisions.get(0).sepExtSD), nx));
			}
			if(dEBack > 0)
			{
				int nb = 0;
				for (final JunctionDecision d : core.decisions)
					nb += Math.min(d.iT, d.iH) < d.iTrig ? 1 : 0;
				sb.append(String.format(Locale.US, ",%s,%d", core.decisions.isEmpty() ? "" :
					(Math.min(core.decisions.get(0).iT, core.decisions.get(0).iH) < core.decisions.get(0).iTrig ? "1" : "0"), nb));
			}
			w.println(sb);
			if(wj != null)
				writeJoins(c, p, k, snr, seed, r, core.decisions);
			if(wp != null)
			{
				//trace length in SDs, per axis
				final double [] psfP = c.psf();
				double len = 0;
				for (int i = 1; i < pts.size(); i++)
				{
					double q = 0;
					for (int d = 0; d < 3; d++)
						q += Math.pow((pts.get(i)[d] - pts.get(i - 1)[d]) / psfP[d], 2);
					len += Math.sqrt(q);
				}
				final String key = String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,%s,%.1f,%.2f,%d", c.family, c.config, c.p1,
						c.p2, c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role, r.outcome, ms,
						len, core.decisions.size());
				for (int j = 0; j < core.decisions.size(); j++)
				{
					final JunctionDecision d = core.decisions.get(j);
					wp.println(key + String.format(Locale.US, ",%d,%s,%s,%d,%.2f,%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f", j, d.why, d.kind,
							d.arms.size(), d.arcTrig / SD, d.stretch.size(), d.fieldVoxels, d.ms, d.msBehind, d.msField, d.msArms, d.msConnect,
							d.msRest, d.msStep));
				}
			}
			if(wt != null && !core.decisions.isEmpty())
				writeTube(c, p, k, snr, seed, r, pts, core.decisions.get(0), core.resolver.R_TUBE);
			if(wa != null && !core.decisions.isEmpty())
				writeArms(wa, whole, c, p, k, snr, seed, r, pts, core.decisions.get(0), core.decisions.size(), sRefOf(c, p, core.decisions.get(0)));
		}
		core.release();
		if(whole != null)
			whole.release();
	}

	/** -paths: one row per arm of the first decision dc (labels cats) **/
	static void writePaths(final MCase c, final Probe p, final int k, final double snr, final int seed, final MultiFilamentBench.Result r,
			final JunctionDecision dc, final String [] cats)
	{
		final String key = String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,%s,%s,%s,%.3f,%d,%d,%d,%d,%.4f,%.4f,%.4f,%.5f,%.5f,%.5f",
				c.family, c.config, c.p1, c.p2, c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role,
				r.outcome, dc.kind, dc.why, dc.margin, dc.arms.size(), dc.choice, dc.arm, dc.stepperArm, dc.p0[0], dc.p0[1], dc.p0[2], dc.t0[0],
				dc.t0[1], dc.t0[2]);
		for (int a = 0; a < dc.arms.size(); a++)
		{
			final double [] q = dc.arms.get(a);
			final List<double[]> path = dc.armPaths.get(a);
			final StringBuilder sp = new StringBuilder();
			if(path != null)
				for (final double [] x : path)
					sp.append(sp.length() == 0 ? "" : ";").append(String.format(Locale.US, "%.3f %.3f %.3f", x[0], x[1], x[2]));
			wq.println(key + String.format(Locale.US, ",%d,%s,%.3f,%d,%.4f,%.4f,%.4f,%.5f,%.5f,%.5f,%d,%s", a, cats[a], dc.armPairCost[a],
					path != null ? 1 : 0, q[0], q[1], q[2], q[3], q[4], q[5], path == null ? 0 : path.size(), sp));
		}
	}

	static double angleDeg(final double [] a, final double [] b, final double [] psf)
	{
		double ab = 0, aa = 0, bb = 0;
		for (int d = 0; d < 3; d++)
		{
			final double x = a[d] / psf[d], y = b[d] / psf[d];
			ab += x * y;
			aa += x * x;
			bb += y * y;
		}
		return Math.toDegrees(Math.acos(Math.min(1, Math.abs(ab) / Math.sqrt(aa * bb + 1e-300))));
	}

	/** the nearest point of the list to q (index) by the PSF-scaled distance **/
	static int nearestIn(final List<double[]> l, final double [] q, final double [] psf)
	{
		int ib = -1;
		double best = Double.MAX_VALUE;
		for (int j = 0; j < l.size(); j++)
		{
			final double d = MultiFilamentCases.nd(l.get(j), q, psf);
			if(d < best)
			{
				best = d;
				ib = j;
			}
		}
		return ib;
	}

	/** -tube: see bTube **/
	static void writeTube(final MCase c, final Probe p, final int k, final double snr, final int seed, final MultiFilamentBench.Result r,
			final List<double[]> pts, final JunctionDecision dc, final double R)
	{
		final double [] psf = c.psf();
		final String key = String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s", c.family, c.config, c.p1, c.p2,
				c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role);
		final double [] sRef = sRefOf(c, p, dc);
		final int ownSide = p.sEvent > p.sClick ? 1 : -1;
		final String [] cats = new String[dc.arms.size()];
		for (int j = 0; j < cats.length; j++)
			cats[j] = cat(c, p, dc.arms.get(j), sRef, ownSide);
		final String fin;
		switch (dc.kind)
		{
			case KEEP: case ARM: fin = dc.arm >= 0 ? cats[dc.arm] : "none"; break;
			case MASKED: fin = "masked"; break;
			case BRIDGE: fin = cat(c, p, dc.bridge, sRef, ownSide); break;
			default: fin = "stop";
		}
		final Curve own = c.fils.get(p.fil).c;
		final double [] ev = own.p.get(own.indexAt(p.sEvent));
		final List<double[]> st = dc.stretch;
		final double [] rel = new double[2], off = new double[2];
		final double [][] ends = {dc.p0, dc.pS};
		for (int e = 0; e < 2; e++)
		{
			final int j = MultiFilamentCases.nearest(own, ends[e]);
			rel[e] = (own.s.get(j) - p.sEvent) * ownSide / SD;
			off[e] = MultiFilamentCases.nd(ends[e], own.p.get(j), psf);
		}
		double evAxis = Double.MAX_VALUE, stLen = 0;
		for (int j = 0; j < st.size(); j++)
		{
			evAxis = Math.min(evAxis, MultiFilamentCases.nd(ev, st.get(j), psf));
			if(j > 0)
				stLen += MultiFilamentCases.nd(st.get(j), st.get(j - 1), psf);
		}
		//the trace before the entry
		final int iEntry = nearestIn(pts, dc.p0, psf);
		final List<double[]> before = pts.subList(0, Math.max(1, iEntry + 1));
		final boolean [] used = new boolean[dc.arms.size()];
		int nOwn = 0, nOther = 0, nBack = 0, nNear = 0, hOwn = 0, hOther = 0, nx = 0;
		final StringBuilder sb = new StringBuilder();
		for (int f = 0; f < c.fils.size(); f++)
		{
			final Curve fc = c.fils.get(f).c;
			double dPrev = Double.NaN;
			for (int j = 0; j < fc.p.size(); j++)
			{
				final double [] q = fc.p.get(j);
				double d = Double.MAX_VALUE;
				for (final double [] x : st)
					d = Math.min(d, MultiFilamentCases.nd(q, x, psf));
				if(j > 0 && (dPrev - R) * (d - R) <= 0 && dPrev != d)
				{
					//the crossing: of the two points the one nearer to the shell
					final int jx = Math.abs(dPrev - R) < Math.abs(d - R) ? j - 1 : j;
					final double [] qx = fc.p.get(jx);
					final String cx = cat(c, p, qx, sRef, ownSide);
					final int is = nearestIn(st, qx, psf);
					final double [] nrm = new double[3];
					for (int a = 0; a < 3; a++)
						nrm[a] = qx[a] - st.get(is)[a];
					final double ang = angleDeg(fc.t.get(jx), nrm, psf);
					final boolean near = MultiFilamentCases.nd(qx, before.get(nearestIn(before, qx, psf)), psf) < 2;
					boolean inside = true;
					for (int a = 0; a < 3; a++)
						inside &= qx[a] >= 0 && qx[a] <= c.extent[a];
					final int jEv = MultiFilamentCases.nearest(fc, ev);
					final double relX = (fc.s.get(jx) - fc.s.get(jEv)) / SD;
					int ia = -1;
					double da = Double.MAX_VALUE;
					for (int a = 0; a < dc.arms.size(); a++)
					{
						final double dd = MultiFilamentCases.nd(qx, dc.arms.get(a), psf);
						if(dd < da)
						{
							da = dd;
							ia = a;
						}
					}
					final boolean hit = ia >= 0 && da <= 1.5;
					if(hit)
						used[ia] = true;
					if(near)
						nNear++;
					else if(cx.equals("own"))
					{
						nOwn++;
						hOwn += hit ? 1 : 0;
					}
					else if(cx.equals("other"))
					{
						nOther++;
						hOther += hit ? 1 : 0;
					}
					else
						nBack++;
					String armCols = ",-1,,,";
					if(ia >= 0)
					{
						final double [] am = dc.arms.get(ia);
						armCols = String.format(Locale.US, ",%d,%.2f,%.3f,%.1f", hit ? ia : -1, da, am[7] / dc.salRef,
								angleDeg(new double [] {am[3], am[4], am[5]}, fc.t.get(jx), psf));
					}
					sb.append(key).append(String.format(Locale.US, ",%s,%s,%s,%d,%s,%d,%d,%.1f,%.2f", dc.kind, dc.why, fin, nx++, cx,
							near ? 1 : 0, inside ? 1 : 0, ang, relX)).append(armCols).append('\n');
				}
				dPrev = d;
			}
		}
		int nUn = 0;
		for (final boolean u : used)
			nUn += u ? 0 : 1;
		ws.print(sb);
		wt.println(key + String.format(Locale.US, ",%s,%s,%s,%s,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%d,%d,%d,%d,%d,%d,%d,%d", r.outcome, dc.kind,
				dc.why, fin, R, rel[0], rel[1], off[0], off[1], evAxis, stLen, dc.arms.size(), nOwn, nOther, nBack, nNear, hOwn, hOther, nUn));
	}

	/** the reference arc positions of the filaments for labelling, as in runImage **/
	/** the arms in the entry's component (labels, space separated) and the number of components among the entry and the arms **/
	static String connCols(final MCase c, final Probe p, final JunctionDecision dc)
	{
		final double [] sRef = sRefOf(c, p, dc);
		final int ownSide = p.sEvent > p.sClick ? 1 : -1;
		final List<String> conn = new ArrayList<>();
		final java.util.Set<Integer> comps = new java.util.HashSet<>();
		for (int j = 0; j < dc.comp.length; j++)
		{
			comps.add(dc.comp[j] < 0 ? -1 - j : dc.comp[j]);
			if(j > 0 && dc.comp[0] >= 0 && dc.comp[j] == dc.comp[0])
				conn.add(cat(c, p, dc.arms.get(j - 1), sRef, ownSide));
		}
		return "," + String.join(" ", conn) + "," + comps.size() + "," + dc.alone + "," + (dc.escaped ? 1 : 0);
	}

	static double [] sRefOf(final MCase c, final Probe p, final JunctionDecision dc)
	{
		final Curve own = c.fils.get(p.fil).c;
		final double [] ev = own.p.get(own.indexAt(p.sEvent));
		final double [] sRef = new double[c.fils.size()];
		for (int j = 0; j < c.fils.size(); j++)
		{
			final Curve f = c.fils.get(j).c;
			sRef[j] = j == p.fil ? p.sEvent : f.s.get(MultiFilamentCases.nearest(f, ev));
		}
		if(p.role == Role.SINGLE)
			sRef[p.fil] = own.s.get(MultiFilamentCases.nearest(own, dc.p0));
		return sRef;
	}

	/** one row per join (ARM, BRIDGE) of the trace (see the class comment); distances in PSF SDs per axis **/
	static void writeJoins(final MCase c, final Probe p, final int k, final double snr, final int seed, final MultiFilamentBench.Result r,
			final List<JunctionDecision> decs)
	{
		final int ownSide = p.sEvent > p.sClick ? 1 : -1;
		for (int j = 0; j < decs.size(); j++)
		{
			final JunctionDecision dc = decs.get(j);
			if(dc.kind != JunctionDecision.Kind.ARM && dc.kind != JunctionDecision.Kind.BRIDGE)
				continue;
			final double [] sRef = sRefOf(c, p, dc);
			final double [] tq = dc.kind == JunctionDecision.Kind.BRIDGE ? dc.bridge : dc.arms.get(dc.arm);
			wj.println(String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,%s,%d,%d,%s,%s,%s,%s,%.2f,%.2f,%.2f,%.3f,%.3f,%.2f,%.2f,%d,%s",
					c.family, c.config, c.p1, c.p2, c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil,
					p.role, r.outcome, decs.size(), j, dc.why, dc.kind, cat(c, p, tq, sRef, ownSide),
					dc.stepperArm >= 0 ? cat(c, p, dc.arms.get(dc.stepperArm), sRef, ownSide) : "", nd(dc.p0, dc.target, c.psf()),
					dc.joinLenSD, dc.joinDarkSD, dc.joinDarkFrac, dc.joinMinSal, dc.stepReachSD, dc.stepArcSD, dc.stepStalled ? 1 : 0,
					dc.stepEnd == null ? "" : cat(c, p, dc.stepEnd, sRef, ownSide)));
		}
	}

	static final FilamentTrigger TRIG = new FilamentTrigger();

	/** one row per arm of the decision dc (see the class comment); physical positions, distances in PSF SDs per axis **/
	static void writeArms(final PrintWriter wa, final WholeImageField<FloatType> f, final MCase c, final Probe p, final int k, final double snr,
			final int seed, final MultiFilamentBench.Result r, final List<double[]> pts, final JunctionDecision dc, final int nDec,
			final double [] sRef)
	{
		final double [] vox = c.voxel(), psf = c.psf();
		final double bg = f.background();
		final int ownSide = p.sEvent > p.sClick ? 1 : -1;
		//the trace's brightness: median over 4-12 SDs before the entry
		int i0 = 0;
		for (int i = 0; i < pts.size(); i++)
			if(MultiFilamentCases.d2(pts.get(i), dc.p0) < MultiFilamentCases.d2(pts.get(i0), dc.p0))
				i0 = i;
		final ArrayList<Double> ref = new ArrayList<>();
		double back = 0;
		for (int i = i0; i > 0; i--)
		{
			back += Math.sqrt(MultiFilamentCases.d2(pts.get(i), pts.get(i - 1)));
			if(back >= 4 * SD && back <= 12 * SD)
				ref.add(ic(f, pts.get(i), unit(pts.get(i - 1), pts.get(i)), vox, psf, bg));
		}
		ref.removeIf(x -> Double.isNaN(x));
		ref.sort(null);
		final double icRef = ref.isEmpty() ? Double.NaN : ref.get(ref.size() / 2);
		for (int j = 0; j < dc.arms.size(); j++)
		{
			final double [] a = dc.arms.get(j);
			final double [] g = {a[0] / vox[0], a[1] / vox[1], a[2] / vox[2]};
			final double mu1 = TRIG.mu1(f, g, vox);
			final double br = ic(f, a, new double [] {a[3], a[4], a[5]}, vox, psf, bg) / icRef;
			final int [] nb = new int[3];
			for (int ir = 0; ir < 3; ir++)
				nb[ir] = branches(f, a, 2 + ir, vox, psf, dc.salRef);
			int nNear = 0;
			double dEnd = Double.POSITIVE_INFINITY;
			for (int q = 0; q < c.fils.size(); q++)
			{
				final Curve fc = c.fils.get(q).c;
				if(nd(fc.p.get(MultiFilamentCases.nearest(fc, a)), a, psf) > 1.5)
					continue;
				nNear++;
				dEnd = Math.min(dEnd, Math.min(nd(fc.p.get(0), a, psf), nd(fc.p.get(fc.p.size() - 1), a, psf)));
			}
			wa.println(String.format(Locale.US, "%s,%s,%.5f,%.5f,%s,%s,%.5f,%d,%d,%d,%s,%s,%d,%s,%d,%s,%d,%d,%d,%.2f,%.2f,%.2f,%.3f,%.3f,%.3f,%.2f,%.3f,%.3f,%.3f,%d,%d,%d,%d,%.2f",
					c.family, c.config, c.p1, c.p2, c.variant == null ? "" : c.variant, MultiFilamentCases.DATA[c.dataset], snr, seed, k, p.fil, p.role,
					r.outcome, nDec, dc.kind, j, cat(c, p, a, sRef, ownSide), dc.choice == j ? 1 : 0, dc.arm == j ? 1 : 0, dc.stepperArm == j ? 1 : 0,
					a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7] / dc.salRef, mu1, br, nb[0], nb[1], nb[2], nNear, Double.isInfinite(dEnd) ? -1 : dEnd));
		}
	}

	/** orientation-corrected brightness at x (physical) for the line direction t, as the trigger's ic **/
	static double ic(final WholeImageField<FloatType> f, final double [] x, final double [] t, final double [] vox, final double [] psf, final double bg)
	{
		final double i0 = f.smoothedAt(new double [] {x[0] / vox[0], x[1] / vox[1], x[2] / vox[2]}) - bg;
		double s = 0;
		for (int d = 0; d < 3; d++)
			s += t[d] * t[d] / (psf[d] * psf[d]);
		return i0 > 0 ? i0 * psf[0] * Math.sqrt(s) : Double.NaN;
	}

	/** branches leaving a sphere of radius rad SDs around x: voxels on the sphere (within 0.5 SD) with saliency >= 0.5 salRef and line
	 * direction within 45 deg of the radius, grouped by single linkage within 1.5 SDs **/
	static int branches(final WholeImageField<FloatType> f, final double [] x, final double rad, final double [] vox, final double [] psf, final double salRef)
	{
		final long [] lo = new long[3], hi = new long[3];
		final long [] dims = new long[3];
		f.gridInterval().dimensions(dims);
		for (int d = 0; d < 3; d++)
		{
			lo[d] = Math.max(0, (long) Math.floor((x[d] - (rad + 1) * psf[d]) / vox[d]));
			hi[d] = Math.min(dims[d] - 1, (long) Math.ceil((x[d] + (rad + 1) * psf[d]) / vox[d]));
		}
		final ArrayList<double[]> on = new ArrayList<>();
		final long [] v = new long[3];
		final double [] vec = new double[3];
		final double cosArm = Math.cos(Math.toRadians(45));
		for (v[2] = lo[2]; v[2] <= hi[2]; v[2]++)
			for (v[1] = lo[1]; v[1] <= hi[1]; v[1]++)
				for (v[0] = lo[0]; v[0] <= hi[0]; v[0]++)
				{
					final double [] q = {v[0] * vox[0], v[1] * vox[1], v[2] * vox[2]};
					if(Math.abs(nd(q, x, psf) - rad) > 0.5)
						continue;
					final double s = f.saliencyAndVectorAtVoxel(v, vec);
					if(!(s >= 0.5 * salRef))
						continue;
					final double [] ph = {vec[0] * vox[0], vec[1] * vox[1], vec[2] * vox[2]};
					final double [] rr = {q[0] - x[0], q[1] - x[1], q[2] - x[2]};
					final double cs = (ph[0] * rr[0] + ph[1] * rr[1] + ph[2] * rr[2])
							/ Math.sqrt((ph[0] * ph[0] + ph[1] * ph[1] + ph[2] * ph[2]) * (rr[0] * rr[0] + rr[1] * rr[1] + rr[2] * rr[2]));
					if(Math.abs(cs) < cosArm)
						continue;
					on.add(q);
				}
		//single linkage
		final int [] lab = new int[on.size()];
		Arrays.fill(lab, -1);
		int n = 0;
		for (int i = 0; i < on.size(); i++)
		{
			if(lab[i] >= 0)
				continue;
			final ArrayList<Integer> st = new ArrayList<>();
			st.add(i);
			lab[i] = n;
			while (!st.isEmpty())
			{
				final int a = st.remove(st.size() - 1);
				for (int b = 0; b < on.size(); b++)
					if(lab[b] < 0 && nd(on.get(a), on.get(b), psf) <= 1.5)
					{
						lab[b] = n;
						st.add(b);
					}
			}
			n++;
		}
		return n;
	}

	static double nd(final double [] a, final double [] b, final double [] psf)
	{
		double s = 0;
		for (int d = 0; d < 3; d++)
			s += (a[d] - b[d]) * (a[d] - b[d]) / (psf[d] * psf[d]);
		return Math.sqrt(s);
	}

	static double [] unit(final double [] a, final double [] b)
	{
		final double [] u = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
		final double n = Math.sqrt(u[0] * u[0] + u[1] * u[1] + u[2] * u[2]);
		for (int d = 0; d < 3; d++)
			u[d] = n > 0 ? u[d] / n : 0;
		return u;
	}

	static String cat(final MCase c, final Probe p, final double [] q, final double [] sRef, final int ownSide)
	{
		final int [] lab = ExitSearchBench.label(c, q, sRef);
		if(p.role == Role.BRIDGE ? lab[0] == p.cont : (p.role != Role.END && lab[0] == p.fil && lab[1] == ownSide))
			return "own";
		if(lab[0] < 0)
			return "noise";
		if(lab[0] == p.fil || (p.role == Role.BRIDGE && c.fils.get(lab[0]).ownPath))
			return "back";
		return "other";
	}
}
