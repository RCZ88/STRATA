# Responsive QA

All 21 screens + 32 machines captured at 1280x720, 1920x1080, 2560x1440, 3440x1440 + UI scale 80/140 (zoom emulation; production = KitApp uiScale). Evidence: screenshots per folder.

- 720p: settings controls wrap below labels if needed; machine workspace scales (1440x780 design); HUD hotbar law (slot 30*max(1,H/540), capped (W*0.96-28)/9); codex rail >=220px with internal scroll.
- Ultrawide: content caps (settings 1060px, workspaces ~1700px, codex 1640px, machine anchored center 1440x780); world breathes at edges; no stretched rows.
- No horizontal scroll; nested scroll areas hit-test isolated (crafting, codex, machines).
