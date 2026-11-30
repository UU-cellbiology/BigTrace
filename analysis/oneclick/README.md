# One-click tracing: analysis scripts (Findings: multi filament resolver, R1–R7)

Python 3 with numpy, pandas, matplotlib. Each script finds its data relative to this folder (`ROOT` = `analysis/oneclick/`),
so the bench runs below should write into the folders shown. Run the scripts from anywhere, e.g.
`python3 analysis/oneclick/r6/r6_fig.py`.

| Folder | Bench run (`-out`) | Scripts | Document section |
|---|---|---|---|
| r1 | `MultiFilamentBench -out analysis/oneclick/r1/baseline` (puncta included) | r1_fig.py | R1 |
| r2 | `MultiFilamentBench -trigger -out analysis/oneclick/r2/full` | r2.py, r2_fig.py | R2 |
| r3 | `ExitSearchBench -out analysis/oneclick/r3/full` | r3.py, r3_fig.py | R3 |
| r4 | `ExitChoiceBench -out analysis/oneclick/r4/full` | r4lib.py, r4.py (writes choices.csv), r4_fig.py | R4 |
| timing | `TriggerTimingBench -out analysis/oneclick/timing` | t.py, t_fig.py, dets.py | R4-T, R5c |
| r5 | `JunctionBench -dets all -noback -out analysis/oneclick/r5/full`; `-dets all -out .../r5/back`; `-out .../r5/dets` (all 7 sets); `-dets all,A,mu1,B -eback 2.5 -out .../r5/eback` | r5lib.py, r5.py, r5b.py, r5d.py, r5e.py, r5_fig.py, r5c_fig.py | R5, R5b, R5c |
| r6 | `JunctionBench -dets all -cone -out analysis/oneclick/r6/full` | r6.py, run1.py (writes prep.pkl), r6_fig.py (needs prep2.pkl from r6.prepare2) | R6 |
| r7 | `ParallelBrightnessBench -out analysis/oneclick/r7` | (inline in the document) | R7 |
| r8 | `JunctionBench -dets all -cone -out .../r8/at`; `-dets all -cone -ebacknota 2.5 -out .../r8/back` | r8.py | Follow-up: kissing pairs |
| kinks | `KinkBench -family contact,single,crossing,gap -out analysis/oneclick/kinks` | (inline) | Follow-up: end-to-end kinks |
| explain | none (drawn examples; real.py reads r5/full) | joint.py, fail.py, real.py, vee.py | R4-J, R5-F, E2E |

Notes:

- `r1/baseline/traces.csv` is also used by r8.py for probes without a trigger (the tracer as it is).
- The pair cost, matching and decision rules live in r5lib.py (`pair_cost`, `options`, `decide`) and r6.py (`bridge3`);
  r8.py adds "trust the stepper".
- Scripts were written step by step in a cloud session; some read pickles written by earlier scripts of the same step.
