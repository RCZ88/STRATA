# R24 INTEGRATION PLAN — 120-assets_head_native bundle + operator-visible fixes
Written BEFORE any edit (PLAN FIRST / CHECK FIRST). Baseline: the audited R23 tree
(battery 2253/0 x3, zip == disk byte-proven, evidence/audit/ complete).

## What the bundle actually contains (checked, not assumed)
- MANIFEST: format native, 107 written / 13 SKIPPED. Skips include EVERY bank:
  player_vanguard_fx/bank, strata_signature_fx/bank, wpn_core_bank, wpn_saw_rev,
  wpn_forge_suction, batch3_weapons_fx, untitled_vfx_4d67 ('BankDocV2/SoundbankDoc
  has no attribute parts' — the studio exporter is broken), wpn_vacuum_forge_mk4b_vortex
  ('does not compile'). ZERO .glb, ZERO .wav in the bundle.
- DELIVERED: 12 ladder OBJs (wpn_cutter/pike/maul mk1..4, v2) + 3 heads
  (wpn_head_cutter_blade/arc_pike/breaker_maul v2) + ~40 lathe-family mk OBJs +
  vanguard_base_rig v15 OBJ + materials.json per asset + 14 palette PNGs
  (8 wpn_* + 6 vanguard_*, 16x16 swatches).

## Verdicts feeding this plan (from the read-only audit)
- Fix first (operator-visible, additive, low risk): ICON RESOLVER (92/410 keys;
  block + egg cards blank) — the W1 lane the orchestrator explicitly allows.
- Native shutdown crash: 9/9 sessions SIGSEGV in libstrata_rml.so — top-1 impact.
- Handoff implementables: ladders import, three-axis WeaponInstance, element LUT,
  flora drops (§10), acceptance-test math. NOT deliverable this round: banks (broken
  exporter), GLB path (no GLBs), vanguard v15 geometry swap (OBJ has no rig; the
  in-engine 36-clip rig is proven working — swapping would break it; documented).

## Workstreams (swarm, one agent each; edits allowed from HERE on)
W-A ICONS (agent I): RmlUi.buildIconIndex gains a BLOCK branch (ids < 1000 resolve
    via BlockRegistry key -> staged PNG path); egg cards resolve via egg_mob_* alias
    registration; NEW icon-resolution proofs in GLGate rmlui mode + battery checks.
    Success = resolve count >= 333 in live boot; zero empty <img> on sampled cards.
W-B LADDERS (agent L): OBJ->boxmodel converter (uses the existing boxmodel grammar +
    materials.json palette hexes; 16x16 palette PNGs ride the boxmodels/materials
    sidecar channel); 15 new rigs (12 ladders + 3 heads) registered in _manifest +
    weapon_bridge_manifest gains the 3 canon families with per-mk model keys + WB
    checks; holding cutter_blade shows wpn_cutter_mk<mk>. 8-clip aliases per ladder
    fall back to the player rig clips (declared-fallback law, WB-05 style).
W-C PROGRESSION (agent P): bf.combat.WeaponInstance — ONE int bitfield
    (weaponTypeId 6 / mkTier 2 / refineRank 2 / branchId 1 / capacitorId 3 /
    capacitorGrade 2 / relicId 6 + pad); exact §5 math (finalDMG/finalPoise/finalStatus);
    MK_MULT migration {1.00,1.30,1.60,1.90} + the g7.3 battery pin updated DELIBERATELY
    (HeadlessTest.java:13575-13576) + promotion contract check (Mk.I+3 cutter 27.6 ->
    Mk.II+0 31.2, acceptance #7) + save/load round-trip (acceptance #8). Consumers:
    InputController:1215/1754/1792 route through the new math.
W-D DROPS (agent D2): resources/data/flora_drops.json EXACTLY per handoff §10;
    consumer keyed by resolved FLORA_PROP_MODELS key on prop break; missing key =
    WARN-LATCH (stderr line + counter, never silent, never crash); 15 ECO_HARVEST
    registry items; battery checks (acceptance #14: cedar timber 1-2 + resin sap 0-1;
    unkeyed prop latches).
W-E ELEMENT LUT (agent E2): runtime LUT with the 6 elements x telegraph/hit hexes
    (§6) + the two substitution hexes (#FFD34D, #FFE9B8) added; capacitor conversion
    15/30/45% + per-grade stat data; u_refinementGlow uniform (0.00/0.33/0.66/1.00)
    in the weapon shader path; parry-chime pitch 1 + 0.04*rank. Element identity
    check (acceptance #13): grep-provable single source, no per-weapon overrides.
W-N NATIVE CRASH (agent N): reproduce, read the RmlHost/RmlUi nShutdown teardown
    (bridge :1646/:1091 — the crash class is documented at :479-482 since R13),
    fix the order (release docs -> null statics -> destroy context -> Rml::Shutdown
    last; guard any GetAddress caller), rebuild libstrata_rml.so from native/deps
    (prior cmake build tree exists; g++/make available — cmake absent, use the
    existing generated build dir or a direct g++ invocation), verify 10/10 clean
    exits under Xvfb. If the rebuild path fails, document BLOCKED with the exact
    error — no half-shipped .so.
W-Z ZIP+DOCS (lead, after integration): full battery x3, rmlui gate, trees gate,
    build STRATA_R24 zip -> release/ + download/ chunks + joiners + SHA256SUMS +
    README; CROSS_AGENT_CONTRADICTIONS_AND_RESOLUTIONS.md -> download/; this plan
    is archived with the round report.

## Ground rules for every agent
- Law 7: zero per-frame/per-tick allocation in new code (the JFR proved the old
  offenders; do not add new ones).
- Compile with: scripts/r23/compile_only.sh but WRAP javac in
  `flock /tmp/r24_build.lock` (agents share build/classes). No agent runs the full
  battery (lead runs it once); agents run only their own targeted checks.
- Do not edit files outside your lane. HeadlessTest.java: add ONE call line at the
  end of the check list (marked R24-<lane>) in your own new method — do not renumber
  or move existing checks.
- Every new claim needs a probe/check that pins it (the audit's lesson: claims
  without resolver-side gates rot).
- Keep the ship contract: no placeholders, no silent fallbacks; report-only for
  anything that cannot ship honest this round.
