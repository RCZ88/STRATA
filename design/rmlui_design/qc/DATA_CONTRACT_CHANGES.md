# Data Contract & .ui.json Changes

1. confirm.json: enforce isDisplay = !isGeneric; Esc on generic resets pendingConfirm; optional confirm.progress01/tone/busy/displayLine.
2. Notifications: add tone (info/success/warn/error) + icon/ttlMs; route GameState.toast through KitApp when a production screen is active; HUD line reserved for in-world.
3. Tooltips: keyboard-focus trigger; anchor + placement flip data; long-content max-height.
4. Settings rows: expose dirty/restart/disabledReason to RML; footer Apply busy state.
5. Machine header: machine.wattsLabel; hide inherited slots per machine (screenId-reuse fix); empty-standby dropdown state.
6. HUD: wire full 6-status mask (only DIMMED today); compute gloomStripProgress01; move PRESS>20m off hotbar; publish top-center/above-hotbar slot offsets used here.
7. Add templates/player_inventory_pane.ui.json (designed in 15_machines/_framework).
8. Fonts: bundle ChakraPetch/Barlow/IBMPlexMono weights (OFL, same faces as repo bundle). Icon atlas export from icons.svg/items.svg at 16/24/32/48 @1x/@2x.

Proposed new actions: world.begin, set.applyClose/discardClose, ctx.* (inventory real actions only), machine extras per BINDINGS_ACTIONS_MATRIX — agent wires or rejects consciously.
