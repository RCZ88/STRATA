# R39 OpenCode ↔ GLM Back-and-Forth Protocol

## Roles

### OpenCode

OpenCode is the local field agent. It owns repository inspection, DesignBridge access, compilation, runtime execution, logs, screenshots, and implementation.

### GLM

GLM is the remote diagnosis and review agent. It owns hypothesis ranking, patch boundaries, acceptance criteria, and review of evidence supplied by OpenCode.

### Human/operator

The operator supplies the latest screenshot, confirms the exact reproduction steps, and decides whether an approved patch should be committed.

## One-loop workflow

```text
OpenCode collects evidence
        ↓
GLM diagnoses one issue and defines acceptance tests
        ↓
OpenCode implements only that approved scope
        ↓
OpenCode rebuilds and captures runtime evidence
        ↓
GLM reviews evidence and accepts or requests another loop
```

Never send all six defects to implementation at once. Use one issue per loop.

## Message 1 — OpenCode to GLM

OpenCode sends the required report format from `R39_OPENCODE_PROMPT.md`, including exact paths, symbols, commands, logs, screenshots, and DesignBridge results.

## Message 2 — GLM to OpenCode

GLM returns the approval format from `R39_GLM_PROMPT.md`. GLM must explicitly state whether it is approving more diagnosis or an implementation patch.

## Message 3 — OpenCode implementation result

OpenCode reports:

```text
IMPLEMENTATION RESULT: R39
ISSUE: <one issue>
FILES CHANGED: <paths>
CODE CHANGE: <short summary>
BUILD: PASS/FAIL + exact command
HEADLESS TEST: PASS/FAIL + exact result
LIVE TEST: PASS/FAIL/BLOCKED
LOG EVIDENCE: <relevant lines>
SCREENSHOTS: <before/after descriptions>
REGRESSIONS: <known or suspected>
REQUEST: REVIEW / MORE DIAGNOSTICS
```

## Required live proof matrix

| Issue | Minimum proof |
|---|---|
| Void patches | Same seed/position with normal GI, GI off, and `BF_GI_FULLUPLOAD=1`; visible result plus chunk/GI logs |
| Shake | Idle, walking, attack, damage, streaming, and TAA/post-off runs with camera/trauma/jitter traces |
| Character | DesignBridge asset identity plus third-person captures for every selectable rig |
| Attack | One click traced through input, action, clip, animation time, pose, and rendered result |
| Population | Fixed-seed counts for generated/loaded/culled/rendered mobs and structures, compared with DesignBridge inventory |
| Texture/performance | GL vendor/renderer, sampler proof, FPS/1% low, and same-position texture captures |

## Stop conditions

Stop and return to diagnosis if:

- a patch changes multiple unrelated systems;
- the agent cannot identify the first failing stage;
- DesignBridge data is unavailable but model/structure behavior is being changed;
- screenshots contradict the claimed fix;
- the build uses stale `build/classes` instead of rebuilding from source;
- a visual claim has no live evidence.

