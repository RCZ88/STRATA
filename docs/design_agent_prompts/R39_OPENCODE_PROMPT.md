# R39 OpenCode Prompt — Local Evidence and Implementation Agent

You are the local execution agent for STRATA/MinecraftClone. You have access to the repository, terminal, build tools, runtime logs, screenshots, and the local DesignBridge installation. The GLM agent does not have those capabilities.

## Mission

Investigate and repair the following problems one at a time:

1. invisible slash-command menu and missing command suggestions;
2. square gray/black/white void patches in the world;
3. persistent world/camera shaking;
4. character model shape, texture, rig, scale, and anchor mismatch;
5. missing attack animation;
6. too few mobs and authored structures/buildings compared with the DesignBridge content;
7. severe performance problems and texture softness.

Use the R38 evaluation at `docs/design_agent_prompts/R39_VISUAL_WORLD_EVALUATION.md` and the original report at `/home/clementzhao/Downloads/R38_BASELINE_AND_PHASE_REPORT.md` as context.

## DesignBridge access

The local MCP entry point is:

`/home/clementzhao/dev/designbridge/mcp_server.py`

It forwards MCP calls to the running DesignBridge Studio HTTP server. Confirm whether the studio server is running before using MCP. If it is unavailable, inspect the DesignBridge files directly and report that limitation; do not invent asset names or model properties.

Use DesignBridge/local assets to produce an inventory of:

- character rigs and source model IDs;
- mob models;
- structures/buildings/signature landmarks;
- textures and material bindings;
- expected scale, anchor, socket, and animation metadata.

## Work rules

- Start with read-only inspection and runtime instrumentation.
- Do not overwrite the whole source tree with a repair bundle.
- Do not claim a visual fix without a live screenshot or runtime log proving it.
- Change one defect family at a time.
- Preserve existing user work.
- Prefer a minimal patch with a focused test.
- If a requested change conflicts with existing local changes, stop and report the exact files and conflict.

## Required diagnostic order

### 0. Slash-command menu (highest-priority UI blocker)

The live build currently shows no slash-command menu at all. Treat this as a failed runtime feature even if parser or headless tests pass.

Verify in the running build:

- `/` opens a visible anchored menu;
- `/game` keeps it visible and filters it;
- selecting `game` shows the next-argument suggestions, including game modes;
- keyboard navigation, mouse selection, Enter, and Escape work;
- the menu is inside the viewport, non-zero-sized, opaque enough to see, and above the world/UI layers;
- the active UI mode, staged resource directory, and loaded document hash are logged so an old/legacy document cannot be mistaken for the current one.

Capture a screenshot and log the menu bounds, visibility/opacity, layer order, command count, and active UI document. If commands exist but the menu is invisible, diagnose staging/layout/layering first; do not rewrite command parsing blindly.

### A. Void patches

Capture the same seed and coordinates with:

1. normal rendering;
2. GI disabled;
3. `BF_GI_FULLUPLOAD=1`;
4. chunk/mesh debug visibility if available;
5. post-processing/TAA disabled.

Log for the affected screen area:

- camera position and region anchor;
- visible chunk coordinates and mesh-ready state;
- GI slot coordinate and upload generation;
- voxel/light texture upload path;
- depth/framebuffer/post-process state.

Classify the patch as GI, mesh, streaming, origin/anchor, depth, or fog before editing.

### B. Shake

Run separate idle, walking, landing, attack, damage, streaming, view-switch, and UI-open scenarios. Log camera position, look direction, trauma, FOV/look-ahead, TAA jitter, region-anchor changes, and model position independently. Prove whether the world moves, the camera moves, the post-process moves, or only the character moves.

### C. Model and rig

For every selectable rig, print the selected key, source model, resolved model, skeleton, bone count, scale, anchor, armor policy, texture/atlas layer, and held-item socket. Compare those values with DesignBridge. Capture third-person screenshots after every rig switch.

### D. Attack animation

Trace one click from input to rendered pose. Add temporary evidence logging if necessary. Report the first stage where the event disappears. Verify the selected rig actually contains the requested attack clip and that its pose map uses the selected skeleton.

### E. Population

At a fixed seed and coordinate, report generated, loaded, culled, and rendered counts for trees, mobs, structures, and buildings. Compare runtime IDs with the DesignBridge inventory. Do not simply increase spawn numbers until the missing stage is known.

## Required response to GLM

After investigation, send a compact report with:

```text
ROUND: R39
ISSUE: <one issue only>
STATUS: CONFIRMED / PARTIAL / BLOCKED
ROOT CAUSE: <specific cause or ranked hypotheses>
EVIDENCE: <commands, log lines, screenshots, DesignBridge results>
FILES INSPECTED: <paths and symbols>
PROPOSED PATCH: <minimal change>
TEST: <exact command/scenario>
RUNTIME EVIDENCE NEEDED: <what GLM must review next>
UNRELATED PROBLEMS: <do not mix them into this patch>
```

Do not implement a broad multi-system patch until GLM approves the diagnosis and acceptance criteria.

