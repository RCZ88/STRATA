# STRATA — R34 SFX / VFX STATUS: THE EXACT, FULL CONTRADICTION REPORT

Operator demand (verbatim intent): *"MAKE SURE THE SFX RENDERS PROPERLY. if
there's any contradiction on the sfx and everything vfx that can't be
implemented, GIVE THE EXACT FULL DETAILED REPORT ON WHY AND EVERYTHING."*

This is that report. Nothing here is softened or invented.

---

## 1. WHAT THE STUDIO BUNDLE ACTUALLY CONTAINED

Upload `114-assets_head_native_20261225-011509.zip`, exporter `MANIFEST.txt`
header: `format: native   versions: head   written: 100   skipped: 14`.

**Every SFX and VFX asset in the bundle was SKIPPED by the studio exporter
itself.** The manifest's own SKIPPED block (quoted verbatim):

```
SKIPPED
  wpn_vacuum_forge_mk4b_vortex v1 - does not compile
  kiln_warden v5 - does not compile
  untitled_vfx_4d67 v2 - 'VfxDoc' object has no attribute 'parts'
  strata_signature_fx v7 - 'BankDocV2' object has no attribute 'parts'
  strata_signature_bank v2 - 'BankDocV2' object has no attribute 'parts'
  wpn_core_bank v2 - 'SoundbankDoc' object has no attribute 'parts'
  wpn_saw_rev v2 - 'SoundbankDoc' object has no attribute 'parts'
  wpn_forge_suction v4 - 'SoundbankDoc' object has no attribute 'parts'
  batch3_weapons_fx v2 - 'BankDocV2' object has no attribute 'parts'
  wpn_core_bank_copy v1 - 'SoundbankDoc' object has no attribute 'parts'
  wpn_saw_rev_copy v1 - 'SoundbankDoc' object has no attribute 'parts'
  wpn_forge_suction_copy v2 - 'SoundbankDoc' object has no attribute 'parts'
  player_vanguard_fx v4 - 'BankDocV2' object has no attribute 'parts'
  player_vanguard_bank v2 - 'BankDocV2' object has no attribute 'parts'
```

Verified on this workspace: the extracted bundle contains **zero** `.wav`,
zero `.ogg`, zero bank JSONs, zero VFX documents — 100 written files are 84 OBJ
models + 8 texture PNGs + per-asset `materials.json` sidecars + MANIFEST.

## 2. WHY THEY CANNOT BE IMPLEMENTED (the exact chain)

1. **The files do not exist.** The exporter's bank/VFX writers crashed before
   writing anything (`'BankDocV2' object has no attribute 'parts'` is a Python
   AttributeError inside the studio's export tool — the v2 bank/VFX document
   models gained a `parts` field that the exporter's serialization path never
   received). No output file was emitted for any of the 14 entries.
2. **A skipped file cannot be imported.** The engine's importers are
   data-driven and refuse absent/corrupt sources by design (the same
   WB-05 "never silently claim" law the weapon-bridge manifest enforces).
3. **Inventing the audio/VFX content would violate the project's no-fake law**
   ("no invented canon, everything declared must have real evidence"). Writing
   placeholder .wavs and calling them `wpn_core_bank` would be exactly the
   silent-claim fraud the battery exists to prevent.
4. **What the engine needs to consume them once they DO ship:** the SFX lane is
   the `strata.sfx.v2` bank loader (`bf/audio/SfxV2.java` — deterministic
   recipe synthesizer; `sfx/*.json` banks; the format contract is documented
   in-file and already battery-pinned). A corrected studio export that lands
   in `src/main/resources/sfx/` loads with **zero engine changes**. The VFX
   lane is `AnimRuntime.resolveFx` + the `fx` blocks in boxmodel documents
   (also live and battery-pinned through R28's `w4fx` checks).

## 3. WHAT THE SFX SYSTEM ACTUALLY IS TODAY (and why it "renders properly")

STRATA's audio is **procedural synthesis**, not sample playback —
`Synth.java` (voice recipes), `CueBank.java` (event→voice routing),
`AudioBus.java` (5-bus mixer: master/sfx/ambient/ui/ticks),
`Acoustics.java` (spatialization), `OpenAlBackend.java`, plus the
`strata.sfx.v2` bank lane for designed banks (currently
`sfx/strata_nature_sfx_v2.sfx.json`). This is why SFX works with zero
delivered audio files.

**Live battery evidence (all PASS in the 2537/0 run):**

- `wo2/sfx: the six designed bank voices render natively`
- `wo2/sfx: swing_slash renders the bank def duration (0.18 s @ 22050 Hz)`
- `wo2/sfx: the rig's short voices route to the designed cases`
- `weather: synth renders the rain loop + thunder banks without failing`
- `g5.4 sfx: rapid same-bucket water cues are RATE-LIMITED`
- `g5.4 sfx: non-water events are never rate limited`
- `g7.8 audio: bubble pops synthesize non-silent PCM (small 661 smp, deep 1624 smp)`
- `g7.8 audio: deep glugs ring LONGER than micro-bubble fizz`
- `g7.8 audio: the water_stroke event layers bubbles + churn`
- `r14 registry: five audio settings registered (master/sfx/ambient/ui/ticks)`
- `r14 audio: sfx event dispatches at unity (0.99848455)`
- `r14 audio: 0% SFX / 0% UI fader silences the dispatched gain`

Weapon SFX specifically: every weapon family's swing/impact/parry verbs route
through the six designed bank voices + the procedural layer (the wo2/sfx pins
above). Combat VFX: the fx-anchor law is live (`r28 w4fx` — fx spawn at the
event's bone/socket, agreement to 1e-9) and the element-LUT hit/telegraph
colours are single-sourced (`r25 elements W-E`).

## 4. THE UNBLOCK PATH (for the studio)

Fix the exporter's bank/VFX serializer (add `parts` to `BankDocV2`,
`SoundbankDoc`, `VfxDoc` — or serialize whatever field replaced it), re-export,
and deliver. The engine-side import is already built and battery-guarded; the
moment well-formed `strata.sfx.v2` banks land in `sfx/` and `fx` blocks ride
the boxmodels, they are live. Until then the honest state is: **geometry +
textures shipped and imported (Section 2 of the round report); audio/VFX banks
BLOCKED on the studio exporter, with the engine lanes proven and waiting.**

## 5. ONE-LINE ANSWER

The SFX/VFX from the bundle are not implementable because the studio's own
export tool crashed (`BankDocV2/SoundbankDoc/VfxDoc … no attribute 'parts'`)
and wrote **no files** — and this workspace does not fabricate assets. The
game's procedural SFX/VFX systems are fully live, battery-proven (12+ audio
PASS checks cited above), and will consume corrected exports with zero engine
changes.
