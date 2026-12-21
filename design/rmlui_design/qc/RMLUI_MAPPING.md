# RmlUi 6 Implementation Map

## Native RCSS
Flexbox - colors/rgba - linear+radial gradients - borders + border-radius (<=6px) - box-shadow incl. inset - text styling/tracking/caps - :hover/:focus/:active/:disabled - transitions (transform/opacity/color/border-color) - scroll areas.

## Custom decorators / textures
Chamfered panels (ninepatch @1x/@2x) - grain/grid/hazard/scanline tiles (provided) - strata-bands + wordmark textures - glass = FBO-dimmed world + alpha glass (no backdrop-filter assumption) - arc/ring gauges (SVG texture + mask or segmented-bar fallback) - 26 machine motifs (texture sheets or GL redraw).

## Fonts
RmlUi faces from bundled TTFs (Chakra Petch 400/600/700, Barlow 400/500/600, IBM Plex Mono 400/500/600); Plex Mono tabular for all numerics.

## Binding strategy
Shared partials (header/footer/inventory pane/F-keys); data-bind-* for all view-model fields; list repeaters for rows/slots/recipes/topics/toasts; class toggles for states; gauge fills via width/transform only; HUD stays GL/command-ring (zero-alloc) with these designs as spec.

## Performance
Dirty-mask updates; 45-slot inventory updates on events; machine canvases <=3 animated elements; toasts capped 5; ambient loops pause when inactive/reduced-motion.
