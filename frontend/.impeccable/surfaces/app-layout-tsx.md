---
version: 1
slug: "app-layout-tsx"
primary_target: "app/layout.tsx"
related_targets: []
---

# Grove Salons site restyle (staff area + public home)

Scope: whole frontend look (globals.css shared classes, SiteShell header/menus, public home). Mode: operate (staff); public home shares the world.
Audience: ~15 salon staff on phones and the back-office desktop; customers on the public page.
Constraints: steel blue + medium gray (pinned by user); solid headers, no gradients; no icons/emoji/arrows; site dialogs only; print stays black on white.

## Direction contract

THESIS: The site reads like the salon's own professional-only product line: a labeled, numbered, exact tool, refusing the rounded pill-and-floating-card staff app default.

OWN-WORLD: Steel-blue cap band header with a darker bottom rule; cool gray ground; white label panels with a 1px gray edge and a 2px ink rule under each panel title; square corners everywhere; Archivo (width axis): condensed uppercase for brand, panel titles and figures, normal width for reading; ink-black primary buttons with uppercase tracked labels, outlined secondary buttons; no shadows.

STORY: Staff open Home, see the one leading panel (Business or their week) first, scan ruled rows, and act with plain-word buttons.

FIRST VIEWPORT: Cap band (brand, grouped menus, account links) across the top; one full-width leading label panel with large condensed figures; supporting panels in a ruled column beside or below it.

FORM: Pro bottle label, position 5 of 7 grounded candidates, seed:af4ad06c0cd81798.

FINISH: "unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance"
