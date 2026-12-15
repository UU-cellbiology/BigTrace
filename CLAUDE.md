# BigTrace: one-click tracing work (branch remakeOC)

This file hands over the one-click tracing work done in a cloud session (Nov 2026) to Claude Code on this machine.
Read it before working on one-click tracing; the findings documents below hold the full results.

## Working rules (from Eugene)

- Move step by step; agree each step before starting it.
- Only results confirmed by an experiment go into the findings documents; interpretations are marked as such.
- Analysis comes before solutions. No case-specific patches.
- Every step is measured against the tracer as it is, on the same cases (same images, seeds, clicks).
- Plots are publication style (small fonts, no top/right spines, labelled panels a, b, c; colours: own filament blue
  `#257de0`, other filament orange `#f47230`, grey `#bdbdbd`).
- Commit locally; never push unless asked.
- When a number in a findings document turns out to be wrong, correct it in the document and say so (a dated
  correction note), do not silently overwrite.

## Findings documents (claude.ai)

- Findings: Tracer multiple filaments (M1–M6, why the tracer fails among several filaments):
  https://claude.ai/artifact/WvQSmg4Sd6VnsQV6vs4C9h
- Findings: multi filament resolver (R1–R7, the resolver designed and measured on synthetic data; summary at the top):
  https://claude.ai/artifact/Xggu6upqNQEeSQodoUV2iY
- Findings: one-click tracing on real data (plan D0–D6; D0.1–D0.3, D1.1 the next-junction follow):
  https://claude.ai/artifact/EueF13411E1kEvUqQX54Xq
- Earlier: One-click tracing: design review and simplification plan: https://claude.ai/artifact/DSuiLPNRKzr9RxH4fFfEQz ;
  single-filament findings: https://claude.ai/artifact/8Fs3nvnFtcemeH3bnZzpTL
- Plan: gaps in one-click tracing (G0–G4, no findings yet; 2026-12-14): https://claude.ai/artifact/EAKpY2hnKTw4FHVmTPjL3c

Local copies (Eugene's request, 2026-12-14): every document above is kept as markdown in
`/home/eugene/Desktop/projects/BigTrace/claude/findings/` (one folder per document, `README.md` the index with revisions,
`figures/` with the PNGs the text names). After changing a document, sync it: export each changed tab with the Claude Docs
export tool (format markdown; results over ~80 KB land in the session's `tool-results/`, which the script also reads), then
run `~/.venvs/bigtrace/bin/python analysis/findings_sync/extract_exports.py /home/eugene/Desktop/projects/BigTrace/claude/findings`
(it takes the newest export of each document from the session transcripts). A new document gets a folder in the script's `DOCS`
and `LINKS`.

## Units and conventions

- Distances in PSF SDs (SD), scaled per axis. Synthetic datasets: A (voxel 1,1,1; PSF 2,2,2) and D2 (voxel 1,1,3; PSF 2,2,6),
  so 1 SD = 2 units in xy. Noise: noise-free and SNR 3 (2 seeds). Images continuous unless noted (puncta every 3 SDs in R1).
- A trace point is "on" a filament within 1.5 PSF SDs. Roles of a probe (a click + a direction): PASS (go through),
  END (stop at the own end), BRIDGE (cross the gap), PARALLEL, SINGLE.
- A resolver decision counts as a failure when its trigger fired only after the trace had left its own filament.

## State of the code

Main code, in packages since 2026-12-08 (before: all in `bigtrace.math`):

- `bigtrace.linefield`: `LineField`, `MovingBoxLineField`, `MathBox`, `DownsampleGrid`, `SteerableLineFilter`,
  `EigenValVecSymmDecomposition`, `DerivConvolutionKernels` (the hessian, saliency, Sato, directions);
- `bigtrace.junctions`: `FilamentTrigger`, `FilamentResolver`, `JunctionDecision`, `JunctionStepper`, `JunctionGeometry`,
  `ArmSearch`, `ArmMatching`, `TubeConnectivity`, `ResolverFields`, `DirectionTrace`;
- `bigtrace.oneclick`: `OneClickCore`, `OneClickTrace`, `FullAutoTrace`, `TracedPoints`, `NeighborsHashMap`, `RoiTraceMask`,
  `OCVisDebug` (the test benches share the package);
- `bigtrace.math`: semi-auto tracing (`TraceBoxMath`, `TracingBGVect`, `DijkstraFHRestrictVector`, `FibonacciHeap`).

- `FilamentTrigger`: the trigger signals at each trace point: mu1 (largest eigenvalue of the saliency-weighted orientation
  tensor in a ball of 1 SIGMA; fires < 0.94), A (forward contrast 2 SIGMA ahead; > 0.20), B (orientation-corrected
  brightness against its trailing median 4–12 SIGMA back; > 1.25). Exposes mu1, A, B, ic, icRef, fired, reason.
- `OneClickCore`: `bTrigger` (default false) runs the trigger at every accepted point; observe-only, tracing unchanged.
  `bResolve` (default false, D0) resolves junctions while tracing: on a trigger (after 3 SDs) or a stall it follows the merged
  ridge to the separation point and on out of the junction, asks `FilamentResolver`, then keeps the stepper's points, joins
  another arm or a bridge from the entry by a cubic Hermite curve, or stops at the entry (`Stop.JUNCTION`). `step()` returns
  the points one by one, so `OneClickTrace` is unchanged. Off: traces identical to before (all 4680 R1 traces).
  Border band (`dBorderSD` = 2): a stall within 2 SDs of the image border is a `BORDER` stop, not a junction, and the trigger
  is off there (Eugene's rule; R1 SNR 3: 13 outcomes change, 8 better, none worse; `analysis/oneclick/d0/border_cmp.py`).
- `FilamentResolver`: the decision at one junction (arms on the tube, backward trace, joint assignment, trust the stepper,
  bridge), ported one to one from JunctionBench + r5lib/r6/r8.py; looks at the image through `MovingBoxLineField.fixed`
  (a field computed once over the region it needs, on the trace's grid and background). Entry offset, kink limit, curvature
  match and the two-filament warning are not built in.
- In the plugin (2026-12-08): "Resolve junctions (experimental)" in the one-click options (`BigTraceData.bOCJunctions`,
  prefs key `BigTrace.bOCJunctions`, saved settings, macro `btSetOneClickJunctions("true")`; the earlier "Handle junctions"
  flag, never released, now means this), off by default and no longer derived from the stiffness. On, `OneClickTrace` sets
  `bResolve` and `FilamentResolver.setUserPreset()`: R 7.5, L 8, heading 2.5 SDs back after mu1 or B alone (B from 2026-12-08), Sato connectivity
  0.2 / alpha 0.5, ALONE 2, mask 1 SD (= ResolverBench -preset; with the saliency identical to d0/ebackhead_r7.5_l8, checked with
  d0/preset_chk.py). Also applies to full auto tracing (it uses `OneClickTrace`). With the one-click debug view on
  (`bOCVisDebugEnabled`), live tracing shows every decision in BVV (`OCVisDebug.showJunction`: entry and heading, stretch,
  arms, join, mask, a message, a 1.5 s pause) and prints it to the console (`OCVisDebug.describeJunction`; headless:
  `ResolverExamples -preset -print`). It also shows the resolver's field over the junction as a BVV source, as the semi-auto
  trace box (`FilamentResolver.bKeepField`, `JunctionDecision.fieldSal` / `fieldMeasure`; `nJunctionField`: by default the
  tube, R + 0.5 SDs around the stretch, with the connectivity's measure (Sato alpha 0.5; 255 = 2 x its reference, so the
  0.2 threshold is at 26), or the whole box with the saliency, 255 = 2 x salRef; Fire LUT, display 0-150 at first; removed and
  the raw data restored at the end of the trace). The field is computed in full over the box around the
  stretch (R + 1 SDs); arms are read on the tube's shell only, the connectivity (Sato) on all voxels inside the tube.
  The older debug displays (step cones, gap bridge, branch-first plan, junction map) were removed 2026-12-08.
  Wait for a key (2026-12-09): "Debug view: wait for A at each junction" in the one-click options (`OCVisDebug.bJunctionWaitKey`,
  prefs `BigTrace.bOCDebugWaitKey`): instead of the 1.5 s pause the tracing thread waits until A is pressed (BigTraceActions
  "Continue one click debug junction"), the debug view is turned off (Q) or the trace is cancelled.
  Trace log (2026-12-09): with the debug view on, every interactive one-click trace prints one line to the console,
  "One-click trace: v=1; image=...; ch; t; interval; voxel; sigma; directionality; istop; downsample; junctions; mask; tubeness;
  mu1pow; ebackb; new; click; start; startdir; dir1=points,stop,decisions; dir2=..." (`OneClickTrace.logLine`). The test class
  `OneClickReplay` reads pasted console output, opens the TIF (axes as `BigTraceLoad`), replays each new trace headless and reports
  MATCH/DIFF per trace (start, points, stop, decisions per direction); `-print` describes every decision, `-out dir` writes a JSON per
  trace (trace, decisions, projections around it); `-junctions false`, `-saliency`, `-noebackb` replay with other settings.
  `-selftest dir`: synthetic TIFs traced and replayed, 7 of 7 MATCH. Continued traces and the ROI mask are not replayed.
- User preset from 2026-12-14 (Eugene's decision, from the real ExM example 001; synthetic set NOT measured): in `setUserPreset`
  also `SAL_REF_TRAIL` (when A or mu1 fired, the saliency reference, and the connectivity's, is the median over the trace 4-12 SDs
  before the entry, as B's trailing reference; stalls and B keep the 10 points up to the entry), `SEP_MAX_SD` = 8 (the follow to
  the separation point ends 8 SDs of trace after the trigger: the point reached, or the start of a quiet run under way) and
  `SAL_FRAC` = 0.25 (arm saliency threshold; was 0.5). Why: on ExM_MT (`analysis/oneclick/d1/exm001`, `d1/exm_compare.py`) the
  brightness after an A trigger at a dim point never fell to 1.25 x the trigger's, so the follow ran 65.7 SDs; and a reference
  taken inside a bright crossing (18.8 vs 4-8 along the filament) rejected the true continuation (0.43 x ref). Example 001: as it
  is 60 % of the semi-auto trace covered, all three 100 %, decision time 4.4 -> 1.1 s; the follow limit alone is worse (47 %).
  The trace log line records `salreftrail`, `sepmax`, `salfrac`; `OneClickReplay` reads lines without them as the earlier preset
  (false, 0, 0.5) and overrides with `-salreftrail true|false`, `-sepmax`, `-salfrac`. ResolverBench `-preset` now includes them,
  so it no longer reproduces the d0 preset runs.
- Border junction stop in the user preset from 2026-12-14 (Eugene's decision, ExM example 002; synthetic set NOT measured):
  `OneClickCore.bBorderJunction` (set by `setUserPreset`, off otherwise): when a junction's separation point lies within `dBorderSD`
  (2) of a face of the input and the entry's heading points out through that face (within `dBorderExitDeg` = 45 deg of its outward
  normal), the decision is `STOP` with `JunctionDecision.border` ("STOP (border)" in the debug output), stop reason BORDER, the trace
  kept up to its first point within the band. Example 002 (`analysis/oneclick/d1/exm002`): the incoming filament meets one running
  along the x border, with both arms in the band; without the stop the trace turned 126 deg onto arm 0 (the better pairings needed
  arm 1, not connected) and followed other filaments for ~190 SDs; with the stop it ends 2.5 voxels from the semi-auto end
  (heading 32 deg from the normal). The first version (separation point in the band alone) also stopped a filament lying along
  z = 0 (heading 72 deg from the normal), hence the heading condition. Example 001 unchanged. Logged as `borderjunction`.
  Also added, off and not in the preset: `FilamentResolver.TURN_MAX_DEG` (no pairing when the turn between two directions,
  angle(-d_a, d_b), exceeds it; at 90 on example 002 the stepper then followed the border filament instead; logged `turnmax`).
  Debug output numbers junctions per click: "junction N (direction d, k)" (`OneClickTrace.label`, also `OneClickReplay -print`).
- No trigger hold-off after a join, in the user preset from 2026-12-14 (Eugene's decision, ExM example 002; synthetic set NOT
  measured): `OneClickCore.dTriggerStartJoinSD` = 0 (NaN = `dTriggerStartSD`, 3; the hold-off after KEEP and at the start of a
  direction stays 3 SDs). Why: at example 002 junction 5 two filaments split on the tube's shell (crossing it 0.98 SDs apart, one
  merged arm, its direction between the two); mu1 fired 0.5-2.8 SDs after the join (min 0.83) but within the hold-off, and the
  trace drifted onto the other filament. Without the hold-off the next decision sees both (own filament 2 deg from the heading):
  semi-auto covered 36 -> 65 %, trace on it 44 -> 92 %; example 001 unchanged. Logged as `holdjoin`. Diagnostics:
  `OneClickCore.traceSignals()` (mu1, A, ic, icRef, fired per trace point), in the `OneClickReplay` JSON as `sig`.
- Keep to the shell, in the user preset from 2026-12-14 (Eugene's decision, ExM example 002; synthetic set NOT measured):
  `OneClickCore.bKeepToShell`: after a KEEP whose stepper left the junction, its points are kept only up to the first one farther
  than R_TUBE from the stretch (`JunctionStepper.shellCrossing`) and the trigger starts again there with the after-join hold-off
  (0); before, the points out to R_TUBE + STEPPER_SD + 1 SDs were kept and then held 3 SDs, unchecked. Why: example 002 junction 8
  (KEEP, stretch 1.7 SDs) had its arm on a crossing at (200, 490); the kept, unchecked stretch ran 21.8 SDs of trace past the
  separation point, the trigger fired at 24 points in it (mu1 to 0.6, B to 2.1) and the trace left along the crossing filament.
  With it: semi-auto covered 65 -> 87 %, trace on it 92 -> 90 %, decisions 3+7 -> 4+13, decision time 1.0 -> 2.3 s; example 001
  100 % covered either way (501 instead of 512 points in direction 1), 1.6 -> 1.9 s. Logged as `keeptoshell`. Figures:
  `analysis/oneclick/d1/exm_zoom.py` (one decision), `exm_runs.py` (whole trace, several runs).
  Open (not analysed): example 002 direction 2 between x 132 and 77 runs up to 10 SDs from the semi-auto trace for 72 points
  (close in xy, so mostly in z).
- Follow to the next junction, in the user preset from 2026-12-14 (Eugene's decision, from the joining bundles): `SEP_MAX_SD` = 0 and
  `FilamentResolver.SEP_NEXT_JUNCTION` (the follow to the separation point ends where mu1 or A fires again after `SEP_NEXT_GAP_SD`
  = 2 SDs of trace without either; the separation point is the start of the quiet run under way). Replaces the 8 SD follow limit,
  which ended inside long merged stretches: xy crossings 15 and 30 deg, equal brightness (48 probes; all losses at 15 deg) 93.8 % right
  before the 2026-12-14 additions, 72.9 with them, 89.6 with this (15 deg: 22, 11, 19 of 24); joining bundles stopped mid-overlap (MASKED, both arms on the other filament). Full synthetic set (2195
  probes, `d1/synth/today` vs `d1/synth/next`): multi right SNR 0 57.0 -> 58.8 %, SNR 3 52.9 -> 53.5 %, 37 better / 15 worse,
  wrong trace 4.99 -> 5.25 SDs, decision time 216 -> 254 ms; joining bundles 15 stopped -> through, 52 stopped -> going straight
  on along the other filament (scored turned; ambiguous in the image, `d1/synth_xlosses_fig.py bundles ...`); losses mainly
  bending crossings. Real examples (preset, `d1/exm00*/pre_limit` vs `pre_next`), semi-auto covered: 001 100 -> 100 %, 002 87 -> 87 %,
  003 73 -> 100 % (on the reference 87 -> 100 %). Also added, off and not in the preset: `SEP_EXTEND` n (when the limit ended
  the follow and the margin is below 10 deg, follow on and decide again). Logged as `sepnext`, `sepextend` (lines without them:
  off); ResolverBench/OneClickReplay `-sepmax 8 -sepnext false` = the preset before.
- Four options in the user preset from 2026-12-15 (Eugene's decision): `FilamentResolver.PATH_TIE_DEG` 5 with `PATH_TIE_JOINT` (path
  tie-break: when the entry's two cheapest partners are within 5 deg, pairs are costed by the bends of the cheapest path through the
  tube and assigned jointly on those), `PATH_LEN_DEG` 90 (path length cost: + 90 deg x (path length / chord - 1)), `ENTRY_BACK_STALL` (heading 2.5 SDs back at a stall) and `OneClickCore.bMaskedStall`
  (when the masked stepper rerun of a MASKED decision stalls inside the tube, that point is resolved as a stall junction, not a stop); before, bench/replay options only (`-pathtie 5 -pathtiejoint -pathlen 90 -ebackstall true
  -maskedstall true`). Logged as `pathtie`, `ebackstall`, `maskedstall` (lines without them: off; old logs of 001-003 still MATCH).
  Real examples (preset with next junction, `d1/exm00*/pre_next` vs `pre_all`), reference covered: 001 100 -> 100 %, 002 87 -> 97 %
  (trace on it 89 -> 98 %, off it 43.2 -> 6.0 SDs), 003 100 -> 100 %; decision time alone (`t_next` vs `t_all`) 1.5 -> 1.6, 2.0 -> 1.7,
  1.3 -> 1.5 s. Synthetic set (`d1/synth/next` vs `opt_next`): multi right SNR 0 58.8 -> 58.0 %, SNR 3 53.5 -> 54.6 %, clear 72.4 -> 72.8 /
  66.9 -> 68.3 %, 28 better / 19 worse, wrong trace 5.25 -> 5.05 SDs; the 15 joining bundles the next junction brought through turn
  again (straight on along the other filament). ResolverBench `-preset` now includes them; the preset without them: `-pathtie 0
  -pathlen 0 -ebackstall false -maskedstall false`.
- Lower reference at B and stalls, in the user preset from 2026-12-15 (Eugene's decision, ExM example 004): `FilamentResolver.SAL_REF_TRAIL_ALL`
  (the trailing reference, 4-12 SDs before the entry, for B and stalls too) with `SAL_REF_COMBINE` 1 (at B and stalls the lower of the
  trailing reference and the local one, the 10 points up to the entry; 2 = their mean; A and mu1 keep the trailing one), for the saliency
  reference and the connectivity's. Why: example 004 junction 2 stalled inside a bright crossing; the local Sato reference there was 18.8
  against 4.5 along the filament, so the dim continuation (connected only up to 0.14 x the local reference) failed the 0.2 threshold and
  the trace turned onto the crossing filament. The trailing reference alone fixes 004 but breaks stalls in dim stretches (001 j9, 003 j6:
  trailing 1.4-1.5 x local, all arms not connected; synthetic 1 better / 16 worse, mostly gaps). Real examples (`d1/exm00*/now` vs `comb1`),
  reference covered: 001 100 -> 100 %, 002 97 -> 97 %, 003 100 -> 100 %, 004 44 -> 98 % (trace on it 29 -> 97 %); the mean (`comb2`) the
  same, with less room at 001 j9 and 004 j2. Synthetic set (`d1/synth/preset` vs `lower`): no outcome changed (145 first decisions by B or
  a stall, 5 of them stalls; the set has few stalls). Logged as `salreftrailall`, `salrefcombine` (lines without them: off; old logs of
  001-004 still MATCH). `OneClickReplay -field` writes the resolver's field per junction into the JSON (`d1/exm004_j2.py`). The preset
  without it: `-salreftrailall false -salrefcombine 0`.
- ImageJ time-lapses (fixed 2026-12-14): imglib2's `PlanarRandomAccess.move(long[])` / `move(Localizable)` (all versions 5.5-8.0.0
  checked) add the z distance to every higher dimension too, so on a time (or channel) slice of a planar ImageJ image a move in z
  also moves in time. imglib2's `LineConvolution` starts every line with such a move and, when box + kernel lie inside the image,
  takes the image's own access (outside it uses the out-of-bounds access, which is fine): the x pass read frame t+dz. Hit since
  23c27db (2026-11-13; one-click convolves the whole extended input instead of the extended box; 0.7.0 and semi-auto, which extend
  the box, never take that path). Example: a 51-frame TIF traced on frame 0 gave a different trace from the same frame saved alone
  (33+31 vs 74+85 points). Fix: `BigTraceLoad.volumesImageJ` makes each channel and time point its own 3D image on the stack's
  planes (no copy, `BigTrace.volumesImageJ`), `BigTraceData.getDataSourceFull` returns those; `all_ch_RAI` stays for the display.
  Do not convolve slices of `all_ch_RAI` (or of any 4D/5D planar image). Not reported upstream yet.
- `MathBox` / `LineField` / `MovingBoxLineField`: the input smoothed with the tracing sigma (`enableSmoothed`, `smoothedAt`)
  and the background estimate (`background`, the mode).
- Tubeness (from 2026-12-08 the name for the Sato et al. 1998 line measure, alpha 0.5, gammas 1;
  `SteerableLineFilter.TUBENESS_ALPHA`, `satoEigen`): semi-auto tracing uses it instead of the saliency for its weights
  (`TraceBoxMath` sets `MathBox.dTubenessAlpha`, computed in `EigenValVecSymmDecomposition` from the same eigenvalues;
  directions and corners unchanged).
  **Default from 2026-12-08 (Eugene's decision): one-sided tubeness everywhere** (one-click: field, line points, trigger, arms,
  resolver field and connectivity; semi-auto weights), with `FilamentTrigger.MU1_POWER` 0.5 and `ENTRY_BACK_B` in the user preset:
  `OneClickCore.dTubenessAlpha` = 0.5 (NaN = saliency), `SteerableLineFilter.bTubenessOneSided` = true (one global switch, read in
  `satoEigen`). Benches follow the code's defaults; `-saliency` = the tracer before (saliency, mu1 power 1, two-sided Sato for the connectivity), `-twosided` = Sato as published,
  `-noebackb` / `-ebackb` (MultiFilamentBench, ResolverBench, TriggerTimingBench, ResolverExamples). The old benches (JunctionBench,
  ExitSearchBench, ExitChoiceBench, KinkBench, ...) have no `-saliency`: they now run with tubeness, so they no longer reproduce
  the R1–R7 numbers (measured with the saliency). Checked (`d0/default`): ResolverBench -preset with the new defaults = the
  candidate run d0/trig/ebfull_os_p05, MultiFilamentBench = d0/tub/off_os, `-saliency -noebackb` = d0/trig/res_ref (contacts and gaps
  rerun), all identical except times. Semi-auto with one-sided tubeness is not measured (no semi-auto bench).
  History of the switch (all measured before it became the default): `OneClickCore.dTubenessAlpha` makes tubeness the line
  measure of the whole one-click tracer; `analysis/oneclick/d0/tubeness_cmp.py`, figure `d0/tub_fig.py`. Measured (per click, SNR 0/3/6):
  tracer alone 0 better / 9 worse (tubeness is 0 at the centre of a 90 deg crossing: the tracer stops), resolver 32 / 34
  (kissing pairs: mu1 fires less, B fires instead without the 2.5 SD heading step-back, the heading follows the drift: 11 turned).
  Thresholds (mu1 0.94 etc.) were tuned on the saliency.
  One-sided tubeness (`SteerableLineFilter.bTubenessOneSided`, then bench `-onesided`; weight 1 for l1 <= 0, no hole at a 90 deg
  crossing): tracer alone 5 of the 9 back, resolver as Sato. Trigger and tube (`d0/trig_tube.py`, ResolverBench `-tube`,
  TriggerTimingBench `-perclick -tubeness|-onesided`): tube, arms found and their positions the same for all three measures; with
  tubeness mu1 fires later at kissing pairs (B first), and B gets no heading step-back. `FilamentResolver.ENTRY_BACK_B` (then
  bench `-ebackb`): kiss straight back to 100 % with tubeness (2026-12-08).
  Full bench (`d0/ebackb_cmp.py`), multi % right: saliency 64.4 (+B 64.1), one-sided 64.3 (+B 64.6), one-sided with
  `FilamentTrigger.MU1_POWER` 0.5 (bench `-mu1pow`; mu1 weight = measure^0.5, matches the saliency's profile across a filament)
  64.4 (+B 64.5); kiss straight 82 -> 93 with the power alone, 100 with +B. Power 0.5 deepens mu1 dips on single curves
  (`d0/mu1pow_cmp.py`), outcomes unchanged there. On single curves mu1 fires within 2.2-2.7 SDs of the filament's end in every
  trace (the ball takes in the tip; saliency too, 100 % except straight in z 50 %), rarely elsewhere (0-20 %, tight curves);
  each such end costs a resolver decision (about 2 per single trace, ~50 ms each, ~half the tracing time; a stall at the end calls
  it too). A lower mu1 threshold would not help (ends reach 0.64-0.80, crossings 0.77-0.98). Candidate's losses vs the saliency
  (23 worse / 27 better) over the image: `d0/cand_fig.py`.
- `bigtrace.measure.CurveSDEstimate` (2026-12-08): the curve SD per axis from a traced curve. At points along it (not near the
  ends, not where it bends tighter than 3 SDs) the voxels of a thin slab perpendicular to the curve are fitted with background +
  2D Gaussian (LM); the plane covariances are B^T diag(s^2) B, so (sx^2, sy^2, sz^2) by linear least squares ("free", flagged
  NOT CONSTRAINED when the directions do not determine an axis, e.g. straight lines) and with sx = sy ("xy isotropic").
  Button "Estimate SD from selected ROI" in the tracing options (`PanelTracingOptions`), result to the console, fields unchanged.
  `CurveSDBench` (single curves, true and traced paths): noise-free straight and smooth curves exact (2.000 / 6.000), helix
  within 2 %; SNR 3 xy isotropic 2.0-2.2, z within 5 %; fails on D2 s_z_tight (bends in z within its own z SD; warned).

Test benches (`src/test/java/bigtrace/oneclick`), headless:

| Class | What | Step |
|---|---|---|
| `MultiFilamentCases` | the synthetic test set with labelled filaments and probes (crossings, contacts, parallel pairs, bundles, kissing pairs, gaps, single curves) | R1 |
| `MultiFilamentBench` | traces every probe, scores the outcome; `-trigger` adds the trigger signals per point | R1, R2 |
| `ExitSearchBench`, `WholeImageField` | exits after the trigger: half shell + back-trace vs following the merged ridge | R3 |
| `ExitChoiceBench` | exits at the separation point with everything a choice rule needs | R4 |
| `TriggerTimingBench` | mu1, A, B along every trace, relative to the junction | R4 |
| `JunctionBench` | the whole junction: arms on a tube, curvature, backward trace (`-noback` off), detector sets (`-dets`), entry offset (`-eback`, `-ebacknota`), bridge candidates (`-cone`), the stepper's exit arm | R5–R6, follow-ups |
| `ParallelBrightnessBench` | brightness of parallel-pair traces against a single filament | R7 |
| `KinkBench` | how sharply traces turn per step and over windows | follow-up |
| `CurveSDBench` | `CurveSDEstimate` on the single curves, true and traced paths, from a start factor x the PSF | follow-up |
| `OneClickReplay` | replays one-click traces from the plugin's console log on the real TIF (D1) | D1 |
| `ResolverBench` | the tracer with `bResolve` on every probe: first junction's decision (arms labelled), whole-trace outcome; `analysis/oneclick/d0/compare.py` compares with r8.py | D0 |

Build and run (verified on this machine 2026-11-30; the pom's release 1.8 needs the Java 8 JDK, the default JDK 21 refuses it):

```
JAVA_HOME=/usr/lib/jvm/zulu8 mvn -q -o test-compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt
/usr/lib/jvm/zulu8/bin/java -cp target/classes:target/test-classes:$(cat target/cp.txt) bigtrace.oneclick.JunctionBench -dets all -cone -out analysis/oneclick/r6/full
```

A full JunctionBench run (A and D2, SNR 0 and 3) takes about 24 min here (two run in parallel); MultiFilamentBench -puncta about 16 min.
Python for `analysis/oneclick`: `~/.venvs/bigtrace/bin/python` (numpy, pandas 3, matplotlib). The R1–R7 summary table and the
follow-up table (trust the stepper, entry back if not A) reproduce exactly from fresh runs (D0 step 0).

## The resolver as designed (R1–R7 + follow-ups)

1. Trigger: mu1 < 0.94, A > 0.20 or B > 1.25 (any of the three), or a stall.
2. Follow the merged ridge to the separation point: first point from which, for 2 SDs, mu1 >= 0.94, A <= 0.20 and the
   corrected brightness <= 1.25 x its value at the trigger.
3. Arms: line points on a tube of 5 SDs around the trace from the trigger to the separation point (distance within 0.5 SD,
   line direction within 45 deg of the outward normal, saliency >= 0.5 of the trace's, merged within 1.5 SDs), more than
   2 SDs from the trace before the trigger and from the filament traced 8 SDs backwards from the click.
4. Joint assignment: entry arm E (trigger point, direction back along the heading = chord over the last 2 SDs) + arms;
   pair cost = (angle(-d_a, u) + angle(d_b, u)) / 2 with u the chord a -> b; an arm left alone costs 45 deg; cheapest
   pairing of all arms. Among pairings within 10 deg of the best, the one with E's cheapest pair (E alone = 45 deg).
   If the margin is < 10 deg and the stepper left by a different arm, keep the stepper's arm (never override a stop).
5. Bridge when E is left alone: straightest candidate (pair cost from E) in a cone of 45 deg and 25 SDs ahead of the
   separation point, line direction within 30 deg, saliency >= 0.5; never on the line of an arm paired with another
   (within 1.5 SDs and 30 deg of it). No brightness term.
6. Options: detector set (all three by default; A alone fewest calls); ambiguity flag (margin < 10 deg); kink limit (off;
   60 deg suggested where end-to-end filaments matter); curvature match between arms (w = 600 deg per 1/unit); entry 2.5 SDs
   back when the trigger is not A; "may hold two filaments" warning (brightness > 1.35 x an absolute single-filament reference).

Known limits: V-shaped bundles, curving filament of kissing pairs and bending crossings are ambiguous from the arms;
end-to-end kinks are not resolved (the trigger usually fires after the turn); parallel pairs closer than 3 SDs unresolved.

## Analysis scripts

`analysis/oneclick/` holds the Python analysis and figure scripts of R1–R7 (see its README). Results (CSV) are not in
the repository; the README says which bench run writes which folder.

## Next

D0 of the real-data plan: build the resolver into OneClickCore as an option (off by default), check it reproduces the
JunctionBench results on the synthetic set, then D1: a harness that scores one-click traces on real stacks against
semi-auto reference traces.
