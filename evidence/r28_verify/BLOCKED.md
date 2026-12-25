# BLOCKED.md — STRATA OPERATION VERIFY & COMPLETE (R28-verify)

Everything NOT finished, with the hypothesis, the evidence, and the explicit
unblock condition. Nothing here is "should work" — each row says what was
measured and what would close it.

## B1 · the v51 operator fixture (studio load-honesty, 1 of 44 checks)
- STATE: red in this environment, green on the operator's disk (their QA ran 47/0).
- HYPO: `upload/seperated_unjustified_models` (the operator's pasted
  strata_signature_fx bank evidence: 34 effects, one budget row lp_gloom_strip
  37>36) was pruned by a sandbox recycle before this session.
- EVIDENCE: byte-grep for "vfxbank strata_signature_fx" across every upload
  zip/text + patch_content_* + work/ + audit_assets + all selfcheck bundles =
  ABSENT everywhere; the verifier reads the fixture via
  `Path("/home/z/my-project/upload/seperated_unjustified_models")`
  (checks/verify_v51_load_honesty.py:92).
- UNBLOCK: the operator re-pastes the fixture (or re-ships their
  designbridge/download history including round_2026_12_21_2_load_honesty).
  Not fabricable: it is the operator's evidence of THEIR bank.

## B2 · the 8 studio round zips (ledger zip-always law, 8 of 9)
- STATE: red in this environment (present: 2026.12.21-4 only).
- HYPO: the operator's 19.7 MB bundle (strata_designbridge_2026.12.21-4.zip)
  shipped without their download/ history; the ledger indexes 9 round zips.
- EVIDENCE: ledger/checker.py [4] lists the 8 absent
  (strata_designbridge_2026.12.20-7 … 2026.12.21-3.zip); searched
  upload/*.zip + the whole project tree: absent.
- UNBLOCK: same re-upload as B1. Marking them "pruned" in the ledger would
  falsify the operator's record — they exist on their machine.

## B3 · G6 real-GPU renderer string + real-GPU percentiles
- STATE: impossible in this sandbox (no dGPU; software GL = llvmpipe).
- EVIDENCE: the final GLGate log quotes the live renderer string (llvmpipe
  (Debian Mesa — under Xvfb)); frame percentiles captured UNDER LLVMPipe are
  honest-but-slow (fpsAvg≈10) and are reported AS llvmpipe numbers.
- SHIPPED ANYWAY (verifiable on the operator's machine): the loud SOFTWARE GL
  toast (InputController), GI/SSR auto-disable under software GL, the ACTIVE
  GPU settings row, and play-linux-mac.sh now exports DRI_PRIME=1 +
  __NV_PRIME_RENDER_OFFLOAD=1 + __GLX_VENDOR_LIBRARY_NAME=nvidia BEFORE the
  JVM starts on any hybrid-graphics machine.
- UNBLOCK: the operator launches once and reads the boot [gfx] line /
  ACTIVE GPU row; if it still shows the iGPU, the driver PRIME setup is the
  target (not the engine).

## B4 · the human playtest (G5 honesty clause)
- STATE: required by the directive, impossible headless.
- EVIDENCE: w5_combat_baseline.md publishes every measured number (canon
  pins ms-exact at 30/60/144, TTK matrix, 12 sub-floor telegraphs, no
  concurrency cap, stamina + input-latency budget 66.7ms@60).
- HUMAN MUST VERIFY: dodge "snap", hitstop crunch, telegraph legibility,
  crowd pressure (the measured ABSENCE of a simultaneous-attacker cap is a
  design finding with a number, not a rebalance), and the new RMB/shift
  inventory feel at 60+ fps with audio.

## B5 · wpn_vacuum_forge_mk4b_vortex geometry doc (studio-side)
- STATE: still skipped by bulk export ("does not compile").
- EVIDENCE: the studio agent's honest classification floor now reports it as
  a CONTENT-level compile failure; the source doc is not in this sandbox
  (the verify workspace holds only stalker_mob/coffee_mug/rusted_iron).
- UNBLOCK: the operator opens the asset's REPORT tab in their studio (their
  DB holds the source) and fixes the named rows.

## B6 · vendored RmlUi core patch proven on real hardware
- STATE: the right-button Click + modifier forwarding are battery- and
  probe-verified (r28b pins live under the final GLGate); shipped in the
  rebuilt .so.
- RESIDUAL RISK: vendored-core changes deserve a real-mouse pass on the
  operator's machine (llvmpipe input is synthetic).
- UNBLOCK: one in-game session: right-click a stack (split), right-click an
  empty slot (place one), shift-click (quick-move), remap ATTACK to a key
  and attack, remap SLOT_3 and press it.
