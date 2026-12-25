# R31 DATABASE / SAVE SYSTEM DESIGN — how STRATA persists everything

    Round:      R31
    Status:     DESIGN DOCUMENT (designed first, separately; the R31
                implementation in this same round closes the one hazard
                documented in section 8)
    Applies to: bf/world/save/SaveManager.java, bf/gfx/Settings.java,
                bf/gfx/SettingsRegistry.java, bf/debug/PersistenceProbe.java
    Hard laws:  (1) no lag — saving must never hitch the frame.
                (2) no fake "SAVED" — a failed save must say it failed.

---

## 1. WHAT PERSISTS AND WHERE

| Data | Home | Format |
|---|---|---|
| World chunks (blocks/flow/biome + placed/ghosts/shapes/heights) | `saves/strata.db` table `chunks` | zlib (Deflater level 4) blobs, one row per (seed,cx,cz) |
| Machines (input/output/progress per block position) | `machines` | integer columns, delete+insert per seed |
| World-state ledger (eco/spawn counters) | `ledger` | (seed, k) -> num/str |
| Player profile per seed (position, vitals, XP, gamemode, all 45 inventory slots, worn equipment, progression unlocks, selected slot) | `meta` | text rows: world keys plain, player keys seed-scoped (`p<seed>.k`) |
| World-independent meta (schema_version, seed pointer) | `meta` | text rows |
| Graphics/audio/sim/UI settings | `settings.json` | Gson JSON (flat keys + typed registry) |
| Keybinds | `controls.json` | JSON |

One file per world-identity concern. SQLite owns the world; JSON owns the
app profile. The user's real `saves/strata.db` is NEVER touched by tests —
every probe runs in a fresh temp cwd (persistence_probe.sh).

## 2. DATABASE CONNECTION LAW

SaveManager.openAt (SaveManager.java:55-86):
- **WAL journal + synchronous NORMAL** (62-63): readers never block the
  writer, the writer never blocks the frame, and a power loss loses at
  most the last transaction — never corrupts the file.
- Two connections: the MAIN connection (reads + sync fallback writes) and
  a dedicated WRITER connection owned by the background save thread
  (enableAsyncWriter, 886-907) — same WAL config + busyTimeout 5000.
- Availability honesty: if SQLite cannot open, `disabled=true` and EVERY
  save API returns -1/false — the HUD then shows SAVE UNAVAILABLE, never
  a fake SAVED (lastError is public).

## 3. SCHEMA + MIGRATION LAW

```
chunks  (seed, cx, cz, data, placed, ghosts, shapes, heights)
        PRIMARY KEY (seed, cx, cz)                -- created at 67-70
machines(seed, x, y, z, in_key, in_count, out_key, out_count, progress)
        PRIMARY KEY (seed, x, y, z)                -- v4, 110-118
ledger  (seed, k, type, v_num, v_str)
        PRIMARY KEY (seed, k)                     -- v6, 138-146
meta    (k PRIMARY KEY, v)                        -- 67
```

Migrations are ADDITIVE and idempotent (migrateToV3..V7, 88-164): each
checks `PRAGMA table_info(chunks)` for its column and ALTERs only when
missing. An old save file from any round opens cleanly; nothing is ever
destructively rewritten. schema_version in meta records the level.

## 4. THE SAVE PIPELINE (the anti-lag heart)

```
frame loop (render thread)                     background thread "strata-save"
-----------------------------                  --------------------------------
autosave tick (60s default)                        |
  submitAutosave() (938-971)                       |
    CAS writerBusy false->true  <-- coalescing gate: a save in flight
    capture <= 16 ChunkImages (919-936)  means new submissions return -1
    capturePlayerMeta() -> snapshot Map            |
    ledger/machine snapshot copies                 |
    submit ->  ----------------------------------> writeBatch() (973-1015)
    render thread NEVER blocks                        setAutoCommit(false)
    (capture cost only: memcpy of <=16x128KB             all chunk images
     + deflate happens OFF-thread)                       player meta (world +
    return: N queued, HUD shows "SAVING"                 seed-scoped twins)
                                                         machines, ledger
                                                         COMMIT
                                                         clear live.modified
                                                         (only if editVersion
                                                          still matches!)
                                                         finally -> autoCommit
                                                         writerBusy=false
```

Laws (each one is a past failure fixed and now a hard rule):

1. **No frame may block on disk.** The render thread only memcpy-s
   snapshots (946-958); every deflate + every fsync happens on the writer
   thread. This is the R21 frame-drop fix and it is load-bearing.
2. **Single-writer coalescing.** `writerBusy` CAS (941) — at most one
   batch in flight; faster ticks never queue up behind each other.
3. **Optimistic versioning.** The live chunk's `modified` flag clears only
   when `editVersion` still equals the captured version (1007-1011) — an
   edit that happened DURING the write keeps the chunk dirty, so the next
   autosave persists the newer image. No lost update.
4. **Budgeted fallback.** If the async writer is unavailable, autosave
   does NOT write every dirty chunk in one call: saveAllBudgeted
   (781-829) writes at most `maxChunks` per call and the caller retries 2s
   later — the same work spread across frames instead of one hitch.
5. **Drain on shutdown.** awaitWriter (1142-1171) spins on writerBusy,
   shuts down the executor, closes the writer connection. The R29/R30
   battery proves the round trip: submit -> drain -> CLOSE -> fresh JVM
   reopen -> chunk image + player profile intact.
6. **Unload enqueue.** Chunks leaving memory enqueue their image
   (saveIfModified -> enqueueImages, 1121-1140) so far edits survive
   without waiting for the autosave tick; null/fenced so a shutdown race
   can never kill the writer thread.

## 5. TRANSACTION CONTRACT

Every save path wraps: chunks + player meta + machines + ledger in ONE
transaction (982-1005, 838-857): the player never sees a half-save —
either the whole world state advanced or none of it did. Failure ->
rollback + lastError + an honest negative return; the HUD/PAUSE surface
that honestly ("SAVE UNAVAILABLE"), never "SAVED".

## 6. IDENTITY ISOLATION (R30 law, restated)

Player data is seed-scoped: `playerMetaKey(seed, k)` writes `p<seed>.k`
twins for every player key while world-level keys (day_time, weather...)
stay global per save slot (992-997). Proven by PersistenceProbe: two seeds
in ONE db keep independent position/health/inventory/selected-slot, and a
never-saved seed boots EMPTY (fresh spawn) instead of inheriting a foreign
profile. Selected-slot/position/inventory survive restart exactly.

## 7. WHAT THE PLAYER SEES

- HUD chip + pause row: SAVING (while writerBusy) / AUTOSAVE 60s /
  SAVED Ns ago — driven by the REAL writer state (writerBusy(), 915-917).
- SAVE & QUIT: full save -> drain -> quit.
- Manual SAVE (pause): saveNow -> honest chunk count or UNAVAILABLE toast.

## 8. SETTINGS.JSON — THE ONE HAZARD R31 CLOSES

The R30 audit found it and lived it: Settings.save()
(Settings.java:388-406) wrote `Files.writeString(FILE, json)` — a DIRECT
truncate+write. A kill between truncate and write leaves a corrupt
settings.json (the read path quarantines to `.corrupt` and defaults, so
the game still boots — SettingsRegistry.java:957-964 — but the staged
uiScale you just chose is gone and a settings window can die mid-write).

**R31 fix (implemented this round):**
1. Serialize to a string FIRST (the old failure could also happen during
   streaming).
2. Write to `settings.json.tmp` in the same directory.
3. `Files.move(tmp, FILE, ATOMIC_MOVE, REPLACE_EXISTING)` — POSIX rename:
   the swap is atomic at the filesystem level; a crash leaves either the
   old complete file or the new complete file. NEVER a torn file.
4. Fallback ladder: ATOMIC_MOVE unsupported (exotic FS) -> plain
   REPLACE_EXISTING move; any failure -> old file untouched + lastError.
5. Leftover `.tmp` files (crash between 2 and 3) are overwritten on the
   next save and ignored by the loader (the loader reads settings.json
   only). The R31 battery check proves: write -> no .tmp remains ->
   re-read is byte/semantics identical.

The same atomic write is applied to the SettingsRegistry persistence path
(the registry stages settings.json through the same file — one writer,
one law).

## 9. VERIFICATION MATRIX (all real, all re-run this round)

| Probe (bf.debug.PersistenceProbe, each in a FRESH temp cwd) | Proves |
|---|---|
| settings_roundtrip | 104/104 settings survive a REAL fresh-JVM re-read |
| corrupt_quarantine | a planted corrupt settings.json is quarantined + defaults boot |
| world_roundtrip | 20/20 chunk+player round trips + R30 seed-isolation checks |
| writer_drain | submit -> drain -> close -> reopen: image + profile intact |
| (R31 additions) | atomic write leaves no .tmp; re-read identical; failure path keeps the old file |

Plus GLGate live-UI proof: the pause row's SAVED state after a real save,
and HeadlessTest's end-to-end async autosave battery (submit -> drain ->
close -> REOPEN -> chunk image + player meta persisted).
