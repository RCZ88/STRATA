#!/usr/bin/env python3
"""R13: emits the ten UiKit JSON documents (strata.ui.doc.v1) for the UI
comparison. Content mirrors the RmlUi candidate's .rml screens one-to-one
so the comparison screenshots are like-for-like."""
import json
import os

OUT = "/home/z/my-project/blockforge/src/main/resources/ui_documents"
os.makedirs(OUT, exist_ok=True)


def el(type_, **kw):
    d = {"type": type_}
    d.update(kw)
    return d


def docs():
    d = {}

    d["main_menu"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("row", children=[
                el("column", classes=["voltage-rail"], children=[]),
                el("column", classes=["panel"], style={"basis": 440, "shrink": 0}, children=[
                    el("text", classes=["display"], text="STRATA"),
                    el("text", classes=["small"], text="RUINED SOLARPUNK-BRUTALIST SURVIVAL BUILD",
                        style={"letterSpacing": 3}),
                    el("spacer", style={"basis": 18}),
                    el("button", classes=["menu-btn"], id="btn-continue", text="CONTINUE"),
                    el("button", classes=["menu-btn"], id="btn-new", text="NEW WORLD"),
                    el("button", classes=["menu-btn"], id="btn-settings", text="SETTINGS"),
                    el("button", classes=["menu-btn"], id="btn-codex", text="CODEX"),
                    el("button", classes=["menu-btn"], id="btn-quit", text="QUIT"),
                    el("spacer", style={"basis": 12}),
                    el("row", style={"basis": 340, "justify": "between"}, children=[
                        el("text", classes=["hud-chip"], text="STRATA 1.0 R13"),
                        el("text", classes=["hud-chip"], bind={"text": "fpsLabel"}),
                    ]),
                ]),
            ]),
        ]),
    }

    d["pause_menu"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 420, "shrink": 0}, children=[
                el("text", classes=["h1"], text="PAUSED"),
                el("text", classes=["small"], text="SECTOR 4 · SLAG FLATS · DAY 12"),
                el("spacer", style={"basis": 12}),
                el("button", classes=["menu-btn"], id="btn-resume", text="RESUME"),
                el("button", classes=["menu-btn"], id="btn-psettings", text="SETTINGS"),
                el("button", classes=["menu-btn"], id="btn-keybinds", text="CONTROLS"),
                el("button", classes=["menu-btn"], id="btn-codex", text="CODEX"),
                el("button", classes=["menu-btn"], id="btn-savequit", text="SAVE AND QUIT"),
                el("spacer", style={"basis": 10}),
                el("row", classes=["row-panel"], children=[
                    el("text", classes=["hud-chip"], text="HP 18/20"),
                    el("text", classes=["hud-chip"], text="ARM 7"),
                    el("text", classes=["hud-chip"], text="GRID 312J"),
                ]),
            ]),
        ]),
    }

    def settings_row(label, control, help_text=None):
        children = [el("text", classes=["h2"], text=label, style={"w": 210, "shrink": 0, "fontSize": 14, "color": "#C9D1D9"})]
        children.append(control)
        if help_text:
            children.append(el("text", classes=["small"], text=help_text, style={"grow": 1}))
        return el("row", classes=["row-panel"], children=children, style={"gap": 8})

    d["graphics"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 740, "shrink": 0}, children=[
                el("row", style={"justify": "between"}, children=[
                    el("text", classes=["h1"], text="GRAPHICS", style={"w": 200}),
                    el("text", classes=["small"], text="quality tier:", style={"grow": 1, "align": "right"}),
                    el("text", classes=["accent"], bind={"text": "preset"}, style={"w": 90}),
                ]),
                el("row", style={"gap": 2}, children=[
                    el("tab", classes=["tab-selected"], text="GRAPHICS"),
                    el("tab", classes=["tab"], text="DISPLAY"),
                    el("tab", classes=["tab"], text="AUDIO"),
                ]),
                el("text", classes=["section-head"], text="QUALITY TIER"),
                el("row", style={"gap": 6}, children=[
                    el("button", classes=["btn"], id="tier-low", text="LOW"),
                    el("button", classes=["btn", "btn-primary"], id="tier-medium", text="MEDIUM"),
                    el("button", classes=["btn"], id="tier-high", text="HIGH"),
                    el("button", classes=["btn"], id="tier-ultra", text="ULTRA"),
                    el("button", classes=["btn"], id="tier-custom", text="CUSTOM"),
                ]),
                el("text", classes=["section-head"], text="LIGHT AND SURFACE"),
                settings_row("Shadows",
                    el("slider", style={"w": 220, "shrink": 0}, value=100, min=50, max=100,
                       bind={"value": "renderScale"},
                       tooltip={"title": "Shadow cascades",
                                "body": "Renders the scene from the light 1-4 times per frame.",
                                "facts": [["cost", "~1.4ms at 1080p HIGH"], ["iGPU", "turn OFF for stable 60"]]}),
                    "Render scale. 100% is native; lower it for stable frame time, it is not 'quality'."),
                settings_row("Shadow maps",
                    el("toggle", style={"w": 220, "shrink": 0}, on=True, bind={"value": "shadows"}),
                    "Cascaded shadow maps. Costs one shadow pass per frame."),
                settings_row("Screen-space reflections",
                    el("toggle", style={"w": 220, "shrink": 0}, on=True),
                    "Water and metal reflect the scene. Heavy at ULTRA."),
                settings_row("Ambient occlusion",
                    el("toggle", style={"w": 220, "shrink": 0}, on=True),
                    "Contact shadowing in corners and under props."),
                el("text", classes=["section-head"], text="POST PROCESSING"),
                settings_row("Bloom",
                    el("toggle", style={"w": 220, "shrink": 0}, on=True),
                    "Emissive glow. Keep OFF if the scene reads washed out."),
                settings_row("TAA + Sharpen",
                    el("toggle", style={"w": 220, "shrink": 0}, on=True),
                    "Smooths voxel edges. Test OFF if pixel art blurs."),
                settings_row("Parallax (POM)",
                    el("toggle", style={"w": 220, "shrink": 0}, on=False),
                    "Depth on 16x16 tiles. Changing this needs a world reload."),
                el("spacer", style={"basis": 8}),
                el("row", style={"justify": "between"}, children=[
                    el("text", classes=["small"], text="restart needed for: render distance, POM, texture atlas size",
                        style={"grow": 1}),
                    el("row", style={"gap": 6}, children=[
                        el("button", classes=["btn"], id="reset-defaults", text="RESET DEFAULTS"),
                        el("button", classes=["btn", "btn-primary"], id="apply-graphics", text="APPLY"),
                    ]),
                ]),
            ]),
        ]),
    }

    d["display"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 740, "shrink": 0}, children=[
                el("text", classes=["h1"], text="DISPLAY"),
                el("row", style={"gap": 2}, children=[
                    el("tab", classes=["tab"], text="GRAPHICS"),
                    el("tab", classes=["tab-selected"], text="DISPLAY"),
                    el("tab", classes=["tab"], text="AUDIO"),
                ]),
                el("text", classes=["section-head"], text="WINDOW"),
                settings_row("Resolution",
                    el("option", style={"w": 220, "shrink": 0}, options=["1280x720", "1920x1080", "2560x1440"], selected=1),
                    "Confirm within 12s or the previous mode is restored automatically."),
                settings_row("Window mode",
                    el("option", style={"w": 220, "shrink": 0}, options=["FULLSCREEN", "WINDOWED", "BORDERLESS"], selected=1),
                    "Borderless keeps the taskbar visible and alt-tab instant."),
                settings_row("VSync",
                    el("toggle", style={"w": 220, "shrink": 0}, on=False),
                    "Applies live. Prefer the frame cap if you want sub-refresh latency."),
                settings_row("Frame rate cap",
                    el("slider", style={"w": 220, "shrink": 0}, value=60, min=30, max=240),
                    "0 = uncapped. Cap adds stability on hybrid laptops."),
                el("text", classes=["section-head"], text="SCALING"),
                settings_row("UI scale",
                    el("option", style={"w": 220, "shrink": 0}, options=["100%", "125%", "150%", "175%"], selected=1),
                    "High-DPI laptops: keep 125% or larger for readable text."),
                el("spacer", style={"basis": 8}),
                el("row", style={"justify": "end", "gap": 6}, children=[
                    el("button", classes=["btn"], id="cancel-display", text="CANCEL"),
                    el("button", classes=["btn", "btn-primary"], id="apply-display", text="APPLY"),
                ]),
            ]),
        ]),
    }

    d["audio"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 740, "shrink": 0}, children=[
                el("text", classes=["h1"], text="AUDIO"),
                el("row", style={"gap": 2}, children=[
                    el("tab", classes=["tab"], text="GRAPHICS"),
                    el("tab", classes=["tab"], text="DISPLAY"),
                    el("tab", classes=["tab-selected"], text="AUDIO"),
                ]),
                el("text", classes=["section-head"], text="LEVELS"),
                settings_row("Master volume",
                    el("slider", style={"w": 240, "shrink": 0}, value=50, min=0, max=100, bind={"value": "masterVolume"})),
                settings_row("Music",
                    el("slider", style={"w": 240, "shrink": 0}, value=70, min=0, max=100)),
                settings_row("Effects",
                    el("slider", style={"w": 240, "shrink": 0}, value=80, min=0, max=100)),
                settings_row("UI ticks",
                    el("toggle", style={"w": 240, "shrink": 0}, on=True),
                    "Soft relay click on every menu action."),
                el("spacer", style={"basis": 8}),
                el("row", style={"justify": "end", "gap": 6}, children=[
                    el("button", classes=["btn"], id="reset-audio", text="RESET"),
                    el("button", classes=["btn", "btn-primary"], id="apply-audio", text="APPLY"),
                ]),
            ]),
        ]),
    }

    hotbar = [el("slot", classes=["slot", "slot-rare"] if i == 0 else
                 (["slot", "slot-epic"] if i == 2 else ["slot"]),
                 text=["PICK", "2", "GUN", "4", "5", "6", "7", "8", "9"][i]) for i in range(9)]
    pack_names = ["ore", "ore", "ingot", "st", "st", "st", "ce", "ce", "gear"] + [str(i) for i in range(10, 25)]
    pack = []
    for i, n in enumerate(pack_names):
        cls = ["slot", "slot-rare"] if n in ("ingot", "gear") else ["slot"]
        pack.append(el("slot", classes=cls, text=n))
    d["inventory"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 880, "shrink": 0}, children=[
                el("row", style={"justify": "between"}, children=[
                    el("text", classes=["h1"], text="INVENTORY"),
                    el("text", classes=["small"], text="TAB: INVENTORY · ARMOR · CRAFTING"),
                ]),
                el("spacer", style={"basis": 8}),
                el("row", style={"gap": 22}, children=[
                    el("column", children=[
                        el("text", classes=["section-head"], text="HOTBAR"),
                        el("row", style={"gap": 5}, children=hotbar),
                        el("text", classes=["section-head"], text="PACK"),
                        el("row", style={"gap": 5, "w": 569}, children=pack[:9]),
                        el("row", style={"gap": 5, "w": 569}, children=pack[9:18]),
                        el("row", style={"gap": 5, "w": 569}, children=pack[18:24]),
                    ]),
                    el("column", style={"basis": 250, "shrink": 0}, children=[
                        el("text", classes=["section-head"], text="SELECTED"),
                        el("column", classes=["panel"], style={"grow": 1}, children=[
                            el("text", classes=["h2"], text="Cedar Sluice Pickaxe"),
                            el("text", classes=["small"], text="RARE · FOUNDRY TOOL",
                                style={"color": "poiseBrass"}),
                            el("spacer", style={"basis": 8}),
                            el("text", classes=["body"], text="Mk II head, brass-clamped. Ore yields +20%."),
                            el("spacer", style={"basis": 8}),
                            el("text", classes=["mono"], text="Reach           4.2m",
                                style={"align": "left"}),
                            el("text", classes=["mono"], text="Durability       184/200",
                                style={"align": "left", "color": "runningOk"}),
                            el("text", classes=["mono"], text="Grid draw       0.8 J/swing",
                                style={"align": "left", "color": "abyssalCryo"}),
                            el("spacer", style={"basis": 8}),
                            el("bar", style={"w": 240, "shrink": 0}, value=92, min=0, max=100),
                        ]),
                    ]),
                ]),
            ]),
        ]),
    }

    d["armor"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 800, "shrink": 0}, children=[
                el("row", style={"justify": "between"}, children=[
                    el("text", classes=["h1"], text="ARMOR AND LOADOUT"),
                    el("text", classes=["small"], text="TAB: INVENTORY · ARMOR · CRAFTING"),
                ]),
                el("spacer", style={"basis": 10}),
                el("row", style={"gap": 26}, children=[
                    el("column", style={"alignCross": "center", "gap": 6}, children=[
                        el("slot", classes=["slot", "slot-rare"], style={"w": 84, "h": 84}, text="HEAD"),
                        el("row", style={"gap": 6}, children=[
                            el("slot", classes=["slot"], style={"w": 84, "h": 84}, text="L"),
                            el("slot", classes=["slot", "slot-rare"], style={"w": 84, "h": 84}, text="CHEST"),
                            el("slot", classes=["slot"], style={"w": 84, "h": 84}, text="R"),
                        ]),
                        el("slot", classes=["slot"], style={"w": 84, "h": 84}, text="HAND"),
                        el("row", style={"gap": 6}, children=[
                            el("slot", classes=["slot", "slot-epic"], style={"w": 84, "h": 84}, text="LEGS"),
                            el("slot", classes=["slot"], style={"w": 84, "h": 84}, text="BOOTS"),
                        ]),
                    ]),
                    el("column", style={"grow": 1}, children=[
                        el("text", classes=["section-head"], text="EQUIPPED SET"),
                        el("row", classes=["row-panel"], children=[
                            el("text", classes=["h2"], text="Charter Shift Mk II", style={"basis": 210}),
                            el("text", classes=["hud-chip"], text="RARE"),
                            el("text", classes=["hud-chip"], text="ARC HARDENED"),
                        ]),
                        el("row", classes=["row-panel"], children=[
                            el("text", classes=["h2"], text="Armor value", style={"basis": 210, "fontWeight": "normal"}),
                            el("text", classes=["accent"], text="7 / 12"),
                        ]),
                        el("row", classes=["row-panel"], children=[
                            el("text", classes=["h2"], text="Kinetic defense", style={"basis": 210, "fontWeight": "normal"}),
                            el("text", classes=["accent"], text="+18%", style={"color": "runningOk"}),
                        ]),
                        el("row", classes=["row-panel"], children=[
                            el("text", classes=["h2"], text="Thermal defense", style={"basis": 210, "fontWeight": "normal"}),
                            el("text", classes=["accent"], text="+6%", style={"color": "warnFull"}),
                        ]),
                        el("row", classes=["row-panel"], children=[
                            el("text", classes=["h2"], text="Move penalty", style={"basis": 210, "fontWeight": "normal"}),
                            el("text", classes=["accent"], text="-0.2 m/s", style={"color": "critJammed"}),
                        ]),
                        el("text", classes=["section-head"], text="PAPER DOLL"),
                        el("row", classes=["row-panel"], children=[
                            el("text", classes=["h2"], text="Preview", style={"basis": 210, "fontWeight": "normal"}),
                            el("text", classes=["small"], text="live third-person mannequin renders in this pane",
                                style={"grow": 1}),
                        ]),
                    ]),
                ]),
            ]),
        ]),
    }

    d["confirm"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 480, "shrink": 0}, children=[
                el("text", classes=["h1"], text="DISCARD CHANGES?"),
                el("spacer", style={"basis": 8}),
                el("text", classes=["body"],
                    text="Unapplied graphics settings will be lost. The live renderer keeps its current state."),
                el("spacer", style={"basis": 12}),
                el("row", style={"justify": "end", "gap": 8}, children=[
                    el("button", classes=["btn"], id="confirm-cancel", text="KEEP EDITING"),
                    el("button", classes=["btn", "btn-danger"], id="confirm-discard", text="DISCARD"),
                ]),
            ]),
        ]),
    }

    d["tooltip"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 580, "shrink": 0}, children=[
                el("text", classes=["h1"], text="TOOLTIP DEMO"),
                el("text", classes=["small"], text="Hover an element to inspect it. Gamepad: move focus with the stick."),
                el("spacer", style={"basis": 10}),
                settings_row("Shadows",
                    el("text", classes=["hud-chip"], text="HOVER ME",
                       style={"w": 220, "align": "center"}),
                    None),
                settings_row("Render scale",
                    el("text", classes=["hud-chip"], text="HOVER ME",
                       style={"w": 220, "align": "center"}), None),
                settings_row("TAA + Sharpen",
                    el("text", classes=["hud-chip"], text="HOVER ME",
                       style={"w": 220, "align": "center"}), None),
            ]),
        ]),
    }

    def kb_row(action, key):
        return el("row", classes=["row-panel"], children=[
            el("text", classes=["h2"], text=action,
                style={"basis": 210, "shrink": 0, "fontWeight": "normal", "color": "#C9D1D9"}),
            el("text", classes=["hud-chip"], id="kb-" + key.lower(), text=key,
               style={"w": 140, "align": "center"}),
        ])

    d["keybind"] = {
        "format": "strata.ui.doc.v1",
        "root": el("column", classes=["screen"], children=[
            el("column", classes=["panel-elevated"], style={"basis": 740, "shrink": 0}, children=[
                el("row", style={"justify": "between"}, children=[
                    el("text", classes=["h1"], text="CONTROLS"),
                    el("text", classes=["small"], text="click a key chip to rebind · GAMEPAD: A select · B back"),
                ]),
                el("spacer", style={"basis": 8}),
                kb_row("Move forward", "W"),
                kb_row("Jump", "SPACE"),
                kb_row("Sprint", "RIGHT CTRL"),
                kb_row("Inventory", "E"),
                kb_row("Pause", "ESC"),
                kb_row("Third person", "F5"),
                el("spacer", style={"basis": 10}),
                el("row", style={"justify": "between"}, children=[
                    el("text", classes=["small"],
                        text="CONFLICTS ARE REJECTED: rebinding to an in-use key keeps the old bind.",
                        style={"grow": 1}),
                    el("row", style={"gap": 6}, children=[
                        el("button", classes=["btn"], id="reset-keybinds", text="RESET ALL"),
                        el("button", classes=["btn", "btn-primary"], id="close-keybinds", text="DONE"),
                    ]),
                ]),
            ]),
        ]),
    }

    return d


def fix_axis(node):
    """Element TYPE decides the axis: in this document format, a column's
    fixed SIZE is 'w' (CSS-like authoring), a row's is 'basis'/'h'."""
    st = node.get("style")
    if isinstance(st, dict) and "basis" in st and node.get("type", "column") not in ("row", "slider", "toggle", "button", "bar"):
        st["w"] = st.pop("basis")
    for c in node.get("children", []) or []:
        fix_axis(c)


for name, doc in docs().items():
    fix_axis(doc["root"])
    path = os.path.join(OUT, name + ".json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(doc, f, indent=1)
    print("wrote", path)
