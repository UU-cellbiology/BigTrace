# D1: one-click tracing on real data (ExM_MT.tif)

Image: `BigTrace_data/ExM_MT.tif` (522 x 528 x 249, voxel 0.145 um isotropic, tracing sigma 2.3, 2.3, 2.6 voxels).
Traces are replayed headless from the plugin's console log with `OneClickReplay` (see CLAUDE.md) and scored with
`exm_score.py reference.csv 0.145 2.3 run_dir ...` (a trace point is on the reference within 1.5 SDs).

## References (ground truth per example)

| Example | Click | Reference | ROI name |
|---|---|---|---|
| 001 | 100, 304, 46 | Eugene's semi-auto trace, `~/Desktop/example001_ExM_MT.tif_btrois.csv` | `semi-auto` |
| 002 | 428, 261, 13 | Eugene's semi-auto trace, `~/Desktop/example002_ExM_MT.tif_btrois.csv` | `semi-auto002` |
| 003 | 212, 365, 29 | `exm003/example003_reference_btrois.csv` (see below) | `semiauto003` |

Example 003 (2026-12-14, Eugene's decision): the reference is the one-click trace replayed with the path tie-break 5 deg (joint
pairing, winding penalty 90), the stall heading 2.5 SDs back and the masked stall (`exm003/pt5_stall_ms`, also exported as
`~/Desktop/exm003_pt5_stall_ms_btrois.csv`), not the semi-auto trace in `~/Desktop/example003_ExM_MT.tif_btrois.csv`: that one
bridges a gap near x 84-100 in direction 2 which the filament does not cross. The reference ends at x 493 in direction 1 (the
filament continues a little further, to about x 518).
