# States & Input QA

- Buttons: default/hover/focus-visible (2px amber ring+glow)/pressed/disabled-with-reason.
- Toggles ON/OFF + focus ring on track; sliders default-tick/drag/focus/live readout; dropdown closed/open/selected/hover; slots hover/focus/selected/drag-ok/drag-bad/ghost/rarity/count/durability/enhancement.
- Menu rows hover rail + focus ring + primary variant. Modals: focus trap, scrim, Esc semantics (display->revert), countdown ring+seconds, critical <=3s.
- Toasts 4 severities (icon+label+accent) TTL 4s; HUD line 2.6s; dedupe rule documented.
- Machine: power LED/no-power dim+zeroed metrics/idle/brownout+debt/overheat warn; title edit (caret/max28/Esc); port cycling 6 modes; hardware slots; recipe dropdown; overclock 25-200%.
- Dead-control audit: every control maps to a real action ID or is explicitly marked PROPOSED in NOTES. Zero unlabeled dead controls.
- Keyboard/gamepad: Tab order, arrows adjust, Enter/Space activate, Esc layered (tooltip->modal->screen), F-key workspaces, gamepad A/B/shoulders documented per screen.
