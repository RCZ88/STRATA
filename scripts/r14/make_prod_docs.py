#!/usr/bin/env python3
"""R14: generates the production UiKit documents (ui_documents/prod/*.json).

Design system: the R13 'Ruined Solarpunk-Brutalist' tokens in
ui_kit_styles.json (panel, menu-btn, row-panel, slot, tab...). This script is
the authoring source of record - re-run to regenerate the documents.
"""
import json
import os

OUT = "/home/z/my-project/blockforge/src/main/resources/ui_documents/prod"
os.makedirs(OUT, exist_ok=True)

def doc(root, **kw):
    d = {"format": "strata.ui.doc.v1", "root": root}
    d.update(kw)
    return d

def el(t, **kw):
    e = {"type": t}
    e.update(kw)
    return e

def text(t, classes=None, style=None, bind=None, **kw):
    e = el("text", text=t)
    if classes: e["classes"] = classes
    if style: e["style"] = style
    if bind: e["bind"] = bind
    e.update(kw)
    return e

def btn(t, action, classes=("btn",), style=None, **kw):
    e = el("button", text=t, action=action)
    e["classes"] = list(classes)
    e["style"] = dict(style or {})
    e.update(kw)
    return e

def hstack(children, style=None, **kw):
    return el("row", children=children, style=dict(style or {}, dir="row"), **kw)

def screen(children, justify="center"):
    return el("column", classes=["screen"], children=children,
              style={"justify": justify})

# ============================================================ PAUSE
pause = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 520, "shrink": 0, "pad": [30, 44]}, children=[
        hstack([
            text("STRATA", classes=["display"], style={"letterSpacing": 8}),
            text("THE LIVING GRID", classes=["small"], style={"color": "poiseBrass"}),
        ], style={"justify": "between", "alignCross": "end"}),
        text("PAUSED", classes=["small"], style={"letterSpacing": 6}),
        el("spacer", style={"h": 18}),
        btn("CONTINUE", "nav.continue", classes=["menu-btn"]),
        el("spacer", style={"h": 6}),
        hstack([
            btn("INVENTORY", "nav.inventory", style={"w": 210}),
            btn("LOADOUT", "nav.armor", style={"w": 210}),
        ], style={"gap": 8}),
        el("spacer", style={"h": 6}),
        hstack([
            btn("CRAFTING", "nav.crafting", style={"w": 210}),
            btn("CHARACTER", "nav.character", style={"w": 210}),
        ], style={"gap": 8}),
        el("spacer", style={"h": 6}),
        hstack([
            btn("CODEX", "nav.codex", style={"w": 210}),
            btn("CONTROLS", "nav.controls", style={"w": 210}),
        ], style={"gap": 8}),
        el("spacer", style={"h": 6}),
        hstack([
            btn("SETTINGS", "nav.graphics", style={"w": 210}),
            btn("SAVE WORLD", "pause.save", style={"w": 210}),
        ], style={"gap": 8}),
        el("spacer", style={"h": 14}),
        btn("SAVE AND QUIT", "pause.savequit", classes=["menu-btn", "btn-primary"],
            style={"h": 40, "fontSize": 13}),
        el("spacer", style={"h": 6}),
        btn("QUIT WITHOUT SAVING", "pause.quit", classes=["menu-btn", "btn-danger"],
            style={"h": 40, "fontSize": 13}),
        el("spacer", style={"h": 12}),
        hstack([
            text("", classes=["small"], bind={"text": "pause.mode"}),
            text("", classes=["small"], bind={"text": "pause.gamepad"}),
        ], style={"justify": "between"}),
    ]),
]))

# ============================================================ INVENTORY
inv_slot_tmpl = el("slot", action="inv.hotbarSlot", classes=["slot"],
                   text="{count}",
                   bind={"icon": "item.icon"},
                   tooltip={"title": "{name}", "body": "HOTBAR SLOT {slotIndex}", "facts": [["COUNT", "{count}"]]})
pack_slot_tmpl = el("slot", action="inv.packSlot", classes=["slot"],
                    text="{count}",
                    bind={"icon": "item.icon"},
                    tooltip={"title": "{name}", "body": "PACK SLOT", "facts": [["COUNT", "{count}"]]})
catalog_tmpl = el("slot", action="inv.slotCatalog", classes=["slot"],
                 text="{count}",
                 bind={"icon": "item.icon"},
                 tooltip={"title": "{name}", "body": "CREATIVE CATALOG - CLICK FOR A FULL STACK", "facts": []})

inventory = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 940, "shrink": 0, "pad": [22, 30]}, children=[
        hstack([
            text("INVENTORY", classes=["h1"]),
            el("textinput", id="inv.searchField", placeholder="SEARCH...",
               style={"w": 220, "h": 32}, bind={"text": "inv.search"}),
            text("", classes=["small"], bind={"text": "inv.held"}),
            btn("CLOSE", "nav.pause", style={"w": 100, "h": 32}),
        ], style={"justify": "between", "alignCross": "center"}),
        el("divider", style={"w": 880}),
        hstack([
            el("column", style={"w": 620, "gap": 14}, children=[
                text("HOTBAR", classes=["section-head"]),
                el("slotgrid", style={"cols": 9, "gap": 6},
                   bind={"list": "inv.hotbar"}, template=inv_slot_tmpl),
                text("PACK", classes=["section-head"]),
                el("slotgrid", style={"cols": 9, "gap": 6},
                   bind={"list": "inv.pack"}, template=pack_slot_tmpl),
                el("column", bind={"visible": "inv.creative"}, children=[
                    text("CREATIVE CATALOG", classes=["section-head"]),
                    el("slotgrid", style={"cols": 9, "gap": 6},
                       bind={"list": "inv.catalog"}, template=catalog_tmpl),
                ]),
            ]),
            el("column", classes=["panel"], style={"w": 280, "grow": 1, "gap": 8}, children=[
                text("SELECTED", classes=["section-head"]),
                hstack([
                    el("slot", id="inv.selIconSlot", classes=["slot", "slot-rare"],
                       style={"w": 64, "h": 64}, bind={"icon": "inv.selIcon"}),
                    el("column", style={"gap": 2}, children=[
                        text("", classes=["h2"], bind={"text": "inv.selName"}),
                        text("", classes=["small"], bind={"text": "inv.selCat"}),
                    ]),
                ], style={"gap": 10, "alignCross": "center"}),
                el("divider"),
                el("scroll-area", style={"grow": 1, "w": 240}, children=[
                    text("", classes=["mono"], bind={"text": "inv.selFacts"},
                         style={"align": "left"}),
                ]),
                el("column", bind={"visible": "inv.selIsArmor"}, children=[
                    btn("EQUIP", "inv.equipHeld", classes=["btn", "btn-primary"]),
                ]),
                btn("DROP HELD STACK", "inv.dropHeld", classes=["btn", "btn-danger"]),
                text("LMB MOVE - RMB SPLIT/PLACE ONE - SHIFT CLICK QUICK-MOVE",
                     classes=["small"], style={"align": "center"}),
            ]),
        ], style={"gap": 20, "alignCross": "start"}),
    ]),
]))

# ============================================================ CRAFTING
craft_tags = [("ALL", "craft.tag.all"), ("BASICS", "craft.tag.basics"),
              ("TOOLS", "craft.tag.tools"), ("LIGHT", "craft.tag.light"),
              ("GRID", "craft.tag.grid"), ("MACHINES", "craft.tag.machines"),
              ("SPECIAL", "craft.tag.special")]
recipe_tmpl = el("row", classes=["row-panel"], action="craft.make",
                 style={"w": 640, "h": 64, "alignCross": "center", "gap": 12},
                 children=[
                     el("slot", classes=["slot"], style={"w": 48, "h": 48},
                        bind={"icon": "item.icon"}),
                     el("column", style={"grow": 1, "gap": 2}, children=[
                         text("{name}", classes=["h2"], style={"fontSize": 14}),
                         text("{desc}", classes=["small"]),
                         text("{ingredients}", classes=["small"],
                              style={"color": "runningOk"}),
                     ]),
                     el("column", style={"w": 96, "gap": 2}, children=[
                         text("{state}", classes=["small"],
                              style={"align": "right", "fontSize": 10}),
                         text("{station}", classes=["small"],
                              style={"align": "right", "fontSize": 10}),
                     ]),
                 ])

crafting = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 980, "shrink": 0, "pad": [22, 30]}, children=[
        hstack([
            text("CRAFTING", classes=["h1"]),
            el("textinput", id="craft.searchField", placeholder="SEARCH RECIPES...",
               style={"w": 220, "h": 32}, bind={"text": "craft.search"}),
            text("", classes=["small"], bind={"text": "craft.era"}),
            btn("CLOSE", "nav.pause", style={"w": 100, "h": 32}),
        ], style={"justify": "between", "alignCross": "center"}),
        hstack([btn(t, a, style={"w": 86, "h": 28}) for t, a in craft_tags],
               style={"gap": 4}),
        hstack([
            text("", classes=["small"], bind={"text": "craft.bench"}),
            text("CLICK A RECIPE TO CRAFT - INGREDIENTS ARE CONSUMED BY THE AUTHORITATIVE CRAFTER",
                 classes=["small"]),
        ], style={"justify": "between"}),
        el("scroll-area", style={"w": 900, "h": 420, "grow": 1},
           bind={"list": "craft.recipes"}, template=recipe_tmpl),
    ]),
]))

# ============================================================ ARMOR / LOADOUT
armor_slot_tmpl = el("column", style={"w": 120, "gap": 4, "alignCross": "center"}, children=[
    el("slot", action="armor.unequip", classes=["slot", "slot-rare"], style={"w": 72, "h": 72},
       bind={"icon": "item.icon"},
       tooltip={"title": "{name}", "body": "CLICK TO UNEQUIP BACK TO THE PACK",
                "facts": [["SLOT", "{label}"]]}),
    text("{label}", classes=["small"], style={"align": "center"}),
])
socket_tmpl = el("column", style={"w": 120, "gap": 4, "alignCross": "center"}, children=[
    el("slot", classes=["slot"], style={"w": 56, "h": 56},
       bind={"icon": "item.icon"},
       tooltip={"title": "{name}", "body": "WEAPON LOADOUT SOCKET - CANON DECISION PENDING (TRACK F)",
                "facts": [["SOCKET", "{label}"]]}),
    text("{label}", classes=["small"], style={"align": "center"}),
])

armor = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 900, "shrink": 0, "pad": [22, 30]}, children=[
        hstack([
            text("ARMOR AND LOADOUT", classes=["h1"]),
            text("", classes=["small"], bind={"text": "armor.held"}),
            btn("CLOSE", "nav.pause", style={"w": 100, "h": 32}),
        ], style={"justify": "between", "alignCross": "center"}),
        el("divider"),
        hstack([
            el("column", style={"w": 330, "gap": 10}, children=[
                text("EQUIPPED PIECES", classes=["section-head"]),
                el("row", style={"gap": 8, "shrink": 0}, bind={"list": "armor.slots"},
                   template=armor_slot_tmpl),
                el("divider"),
                text("PAPER DOLL", classes=["section-head"]),
                el("column", id="armor.dollArea", classes=["panel"],
                   style={"h": 260, "grow": 1}, children=[]),
                btn("EQUIP HELD PIECE", "armor.equipHeld", classes=["btn", "btn-primary"]),
            ]),
            el("column", classes=["panel"], style={"w": 300, "grow": 1, "gap": 10}, children=[
                text("SUIT", classes=["section-head"]),
                el("column", style={"gap": 4}, children=[
                    text("DAMAGE REDUCTION", classes=["small"]),
                    text("", classes=["h2"], bind={"text": "armor.dr"}),
                    text("FLAT DEFENSE", classes=["small"]),
                    text("", classes=["h2"], bind={"text": "armor.defense"}),
                    text("POISE RESIST", classes=["small"]),
                    text("", classes=["h2"], bind={"text": "armor.poise"}),
                    text("DOMINANT SET", classes=["small"]),
                    text("", classes=["h2"], bind={"text": "armor.set"}),
                    text("PIECES WORN", classes=["small"]),
                    text("", classes=["h2"], bind={"text": "armor.setPieces"}),
                ]),
                el("divider"),
                text("WEAPON LOADOUT (3-SOCKET)", classes=["section-head"]),
                el("row", style={"gap": 8, "shrink": 0}, bind={"list": "armor.sockets"},
                   template=socket_tmpl),
                text("MODULAR VS MK-LADDER RULING PENDING - DISPLAY ONLY",
                     classes=["small"]),
            ]),
        ], style={"gap": 22, "alignCross": "start"}),
    ]),
]))

# ============================================================ CHARACTER
char_slot_tmpl = el("slot", classes=["slot"], style={"w": 52, "h": 52},
                    bind={"icon": "item.icon"},
                    tooltip={"title": "{name}", "body": "HOTBAR SLOT {slotIndex}", "facts": []})
character = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 820, "shrink": 0, "pad": [22, 30]}, children=[
        hstack([
            text("CHARACTER", classes=["h1"]),
            text("", classes=["small"], bind={"text": "char.mode"}),
            btn("CLOSE", "nav.pause", style={"w": 100, "h": 32}),
        ], style={"justify": "between", "alignCross": "center"}),
        el("divider"),
        hstack([
            el("column", classes=["panel"], style={"w": 360, "grow": 1, "gap": 8}, children=[
                text("VITALS", classes=["section-head"]),
                hstack([text("HEALTH", classes=["body"]), text("", classes=["h2"], bind={"text": "char.hp"})],
                       style={"justify": "between"}),
                hstack([text("STAMINA", classes=["body"]), text("", classes=["h2"], bind={"text": "char.stamina"})],
                       style={"justify": "between"}),
                hstack([text("POISE", classes=["body"]), text("", classes=["h2"], bind={"text": "char.poise"})],
                       style={"justify": "between"}),
                el("divider"),
                text("DEFENSE", classes=["section-head"]),
                hstack([text("DAMAGE REDUCTION", classes=["body"]),
                        text("", classes=["h2"], bind={"text": "char.dr"})],
                       style={"justify": "between"}),
                hstack([text("FLAT DEFENSE", classes=["body"]),
                        text("", classes=["h2"], bind={"text": "char.defense"})],
                       style={"justify": "between"}),
                hstack([text("ARMOR SET", classes=["body"]),
                        text("", classes=["h2"], bind={"text": "char.set"})],
                       style={"justify": "between"}),
                el("divider"),
                text("SUIT REPORT", classes=["section-head"]),
                text("", classes=["mono"], bind={"text": "char.describe"}),
            ]),
            el("column", classes=["panel"], style={"w": 330, "grow": 1, "gap": 8}, children=[
                text("HOTBAR", classes=["section-head"]),
                el("slotgrid", style={"cols": 3, "gap": 6},
                   bind={"list": "char.hotbar"}, template=char_slot_tmpl),
                el("divider"),
                text("IN HAND", classes=["section-head"]),
                text("", classes=["h2"], bind={"text": "char.heldName"}),
            ]),
        ], style={"gap": 20, "alignCross": "start"}),
    ]),
]))

# ============================================================ CONTROLS
kb_tmpl = el("row", classes=["row-panel"], action="kb.rebind",
             style={"w": 780, "h": 44, "alignCross": "center"},
             children=[
                 text("{action}", classes=["body"], style={"w": 180, "fontSize": 13}),
                 text("{key}", classes=["mono"], style={"w": 140, "align": "center"}),
                 text("CLICK TO REBIND", classes=["small"],
                      style={"grow": 1, "align": "right", "fontSize": 10}),
             ])
controls = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 920, "shrink": 0, "pad": [22, 30]}, children=[
        hstack([
            text("CONTROLS", classes=["h1"]),
            text("", classes=["small"], bind={"text": "kb.gamepad"}),
            btn("RESET DEFAULTS", "kb.reset", style={"w": 140, "h": 32}),
            btn("CLOSE", "nav.pause", style={"w": 100, "h": 32}),
        ], style={"justify": "between", "alignCross": "center"}),
        text("", classes=["small"], bind={"text": "kb.rebindHint"}, style={"color": "powerArc"}),
        text("", classes=["small"], bind={"text": "kb.conflicts"}, style={"color": "critJammed"}),
        el("scroll-area", style={"w": 840, "h": 430, "grow": 1},
           bind={"list": "kb.rows"}, template=kb_tmpl),
    ]),
]))

# ============================================================ CODEX
topic_tmpl = el("tab", action="codex.topic", classes=["tab"],
                style={"w": 170, "h": 30, "fontSize": 12}, text="{title}")
entry_tmpl = el("column", style={"w": 520, "gap": 6}, children=[
    text("", classes=["h2"], bind={"text": "item.text", "visible": "item.isHeader"}),
    text("", classes=["body"], bind={"text": "item.text", "visible": "item.isPara"},
         style={"align": "left"}),
    text("", classes=["mono"], bind={"text": "item.text", "visible": "item.isKeys"}),
    el("column", classes=["row-panel"], bind={"visible": "item.isCard"}, children=[
        text("{title}", classes=["h2"], style={"fontSize": 15}),
        text("{desc}", classes=["small"]),
        text("{text}", classes=["mono"], style={"fontSize": 11}),
    ]),
    el("column", classes=["row-panel"], bind={"visible": "item.isMob"}, children=[
        text("{title}", classes=["h2"], style={"fontSize": 15, "color": "critJammed"}),
        text("{desc}", classes=["small"]),
        text("{text}", classes=["mono"], style={"fontSize": 11}),
    ]),
    el("spacer", style={"h": 10, "w": 10}, bind={"visible": "item.isGap"}),
])
codex = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 980, "shrink": 0, "pad": [22, 30]}, children=[
        hstack([
            text("CODEX", classes=["h1"]),
            text("", classes=["small"], bind={"text": "codex.topicCount"}),
            btn("CLOSE", "nav.pause", style={"w": 100, "h": 32}),
        ], style={"justify": "between", "alignCross": "center"}),
        el("divider"),
        hstack([
            el("column", style={"w": 180, "gap": 4}, children=[
                el("scroll-area", style={"w": 180, "h": 470, "grow": 1},
                   bind={"list": "codex.topics"}, template=topic_tmpl),
            ]),
            el("column", classes=["panel"], style={"w": 640, "grow": 1, "pad": [18, 20]}, children=[
                text("", classes=["h1"], bind={"text": "codex.title"}),
                el("divider"),
                el("scroll-area", style={"w": 600, "h": 420, "grow": 1},
                   bind={"list": "codex.entries"}, template=entry_tmpl),
            ]),
        ], style={"gap": 18, "alignCross": "start"}),
    ]),
]))

# ============================================================ SETTINGS SCREENS
def settings_screen(title, rows_id, note_id, w=960):
    children = [
        hstack([
            text(title, classes=["h1"]),
            text("", classes=["small"], bind={"text": "set.dirty"}, style={"color": "powerArc"}),
            btn("APPLY", "set.apply", classes=["btn", "btn-primary"]),
            btn("REVERT", "set.revert", style={"w": 100}),
            btn("RESET", "set.reset", style={"w": 100}),
            btn("CLOSE", "nav.pause", style={"w": 100}),
        ], style={"justify": "between", "alignCross": "center"}),
        el("tabs", children=[
            el("tab", classes=["tab"], action="nav.graphics", text="GRAPHICS"),
            el("tab", classes=["tab"], action="nav.display", text="DISPLAY"),
            el("tab", classes=["tab"], action="nav.audio", text="AUDIO"),
        ]),
    ]
    panel = el("column", classes=["panel-elevated"],
               style={"w": w, "shrink": 0, "pad": [22, 30]}, children=children)
    return panel

# graphics
graphics_panel = settings_screen("GRAPHICS", "graphics.rows", "graphics.note")
graphics_panel["children"].insert(2, text("TIER PRESETS: LOW / MEDIUM / HIGH / ULTRA ROWS LIVE IN THE REGISTRY BELOW",
                                          classes=["small"]))
graphics_panel["children"].append(el("scroll-area", id="graphics.rows",
                                     style={"w": 900, "h": 430, "grow": 1}))
graphics_panel["children"].append(text("", classes=["small"], id="graphics.note"))
graphics = doc(screen([graphics_panel]))

# display
display_panel = settings_screen("DISPLAY", "display.rows", "display.note")
display_panel["children"].insert(2, hstack([
    text("CURRENT:", classes=["small"]),
    text("", classes=["mono"], bind={"text": "disp.current"}),
    text("", classes=["small"], bind={"text": "disp.monitors"}),
    btn("TRY CANDIDATE MODE", "set.applyDisplay", classes=["btn", "btn-primary"],
        style={"h": 28, "fontSize": 11}),
], style={"gap": 14, "alignCross": "center"}))
display_panel["children"].append(el("scroll-area", id="display.rows",
                                    style={"w": 900, "h": 400, "grow": 1}))
display_panel["children"].append(text("", classes=["small"], id="display.note"))
display_panel["children"].append(text(
    "A DISPLAY MODE CHANGE OPENS A 12-SECOND CONFIRMATION AND AUTO-RESTORES THE PREVIOUS MODE",
    classes=["small"], style={"align": "center"}))
display = doc(screen([display_panel]))

# audio
audio_panel = settings_screen("AUDIO", "audio.rows", "audio.note")
audio_panel["children"].insert(2, hstack([
    text("LIVE FADERS:", classes=["small"]),
    text("MASTER", classes=["small"], style={"fontSize": 10}),
    text("", classes=["mono"], bind={"text": "audio.masterLive"}),
    text("SFX", classes=["small"], style={"fontSize": 10}),
    text("", classes=["mono"], bind={"text": "audio.sfxLive"}),
    text("AMBIENT", classes=["small"], style={"fontSize": 10}),
    text("", classes=["mono"], bind={"text": "audio.ambientLive"}),
    text("UI", classes=["small"], style={"fontSize": 10}),
    text("", classes=["mono"], bind={"text": "audio.uiLive"}),
], style={"gap": 8, "alignCross": "center"}))
audio_panel["children"].insert(3, hstack([
    text("LAST DISPATCH:", classes=["small"]),
    text("", classes=["mono"], bind={"text": "audio.lastDispatch"}),
    btn("AUDIO TEST", "audio.test", style={"h": 28, "fontSize": 11, "w": 110}),
    btn("MUTE ALL", "audio.mute", style={"h": 28, "fontSize": 11, "w": 110}),
], style={"gap": 10, "alignCross": "center"}))
audio_panel["children"].append(el("scroll-area", id="audio.rows",
                                  style={"w": 900, "h": 390, "grow": 1}))
audio_panel["children"].append(text("", classes=["small"], id="audio.note"))
audio = doc(screen([audio_panel]))

# ============================================================ CONFIRM
confirm = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 480, "shrink": 0, "pad": [26, 34, 30, 34]}, children=[
        text("", classes=["h1"], bind={"text": "confirm.title"}),
        text("", classes=["body"], bind={"text": "confirm.body"}, style={"align": "center"}),
        el("spacer", style={"h": 12}),
        el("column", bind={"visible": "confirm.isDisplay"}, children=[
            hstack([
                btn("KEEP", "confirm.keep", classes=["btn", "btn-primary"], style={"grow": 1}),
                btn("REVERT", "confirm.revert", classes=["btn", "btn-danger"], style={"grow": 1}),
            ], style={"gap": 10}),
        ]),
    ]),
]))

# ============================================================ MAIN MENU
main_menu = doc(screen([
    el("column", classes=["panel-elevated"], style={"w": 520, "shrink": 0, "pad": [34, 48]}, children=[
        text("STRATA", classes=["display"], style={"letterSpacing": 12, "fontSize": 44}),
        text("THE LIVING GRID", classes=["small"], style={"letterSpacing": 6}),
        el("spacer", style={"h": 24}),
        btn("CONTINUE", "nav.continue", classes=["menu-btn"]),
        el("spacer", style={"h": 6}),
        btn("NEW WORLD", "pause.new", classes=["menu-btn"]),
        el("spacer", style={"h": 6}),
        btn("CODEX", "nav.codex", classes=["menu-btn"]),
        el("spacer", style={"h": 6}),
        btn("CONTROLS", "nav.controls", classes=["menu-btn"]),
        el("spacer", style={"h": 6}),
        btn("SETTINGS", "nav.graphics", classes=["menu-btn"]),
        el("spacer", style={"h": 6}),
        btn("SAVE AND QUIT", "pause.savequit", classes=["menu-btn", "btn-primary"],
            style={"h": 40, "fontSize": 13}),
    ]),
]))

docs = {
    "pause": pause,
    "inventory": inventory,
    "crafting": crafting,
    "armor": armor,
    "character": character,
    "controls": controls,
    "codex": codex,
    "graphics": graphics,
    "display": display,
    "audio": audio,
    "confirm": confirm,
    "main_menu": main_menu,
}
for name, d in docs.items():
    path = os.path.join(OUT, name + ".json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(d, f, indent=1, ensure_ascii=False)
    print("wrote", path)
print("total:", len(docs), "documents")
