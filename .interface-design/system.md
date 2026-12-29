# Design System: Spacedash v1

Source of truth for Gleanmo's visual design. Follows the `DESIGN_SYSTEM_GUIDE.md` template.

- Decision record: `.decisions/ui-style-direction.json` (chosen 2026-11-21, roadmap 087 phase 1).
- Reference mockup: `mockups/2026-11-essential-redesign/claude-code/mockup-claude-code-34-spacedash-lieutenant.html`. Use its toolbar to see every screen in light, dark, phone, desktop, and each palette.
- Font samples: `mockups/2026-11-essential-redesign/claude-code/mockup-claude-code-35-spacedash-fonts.html`.
- When this file and a mockup disagree, this file wins. Record changes in the Decisions table at the end.

## Preset & Direction

**Base preset:** Custom.

**Identity:** A calm, readable app under a bold console frame: the frame carries the character, the content stays quiet, and bold color always means "you can press this".

Inspired by 1990s TV starship consoles. Keep out: the franchise's names, logos, insignia, commercial typeface, and traced screen layouts. The visual language (rounded bars, elbows, color blocks, condensed type) is a style. "Spacedash" is the working name of the theme.

### The three rules

1. **Bold color means pressable.** A solid color block or a solid color cap appears only on things you can press or edit. Information gets color as text, a thin mark, or an icon.
2. **Running blinks.** Anything active right now (a timer, a workout session) shows the blinking record mark in the warning color. Nothing else blinks.
3. **One look per kind of control.** Every primary action, secondary action, choice group, and input looks the same on every screen. Do not invent a variant for one screen.

## Tokens

All colors come from six palette tokens plus four ground tokens. Prefix: `--sd-`.

### Palette (accents)

The user picks a palette. Classic is the default.

| Token | Role | Classic | Ice | Rose |
|---|---|---|---|---|
| `--sd-a1` | Main accent: primary actions, focus, changed fields, page frame start | `#ff9c00` | `#5f97ff` | `#d86a7a` |
| `--sd-a2` | Frame segment, checked toggles, chips | `#cc99cc` | `#99ccff` | `#ff9e9e` |
| `--sd-a3` | Interactive outlines, selected choice, input caps | `#9b9bff` | `#b59bff` | `#f2c45c` |
| `--sd-a4` | Frame segment, clock segment | `#ffcc99` | `#bcd7ff` | `#ffc2b0` |
| `--sd-warn` | Running, behind, destructive, due today | `#e0665e` | `#ff7a5c` | `#ff5a4a` |
| `--sd-hl` | Highlight (reserved; rarely used in v1) | `#ffdd99` | `#dbeaff` | `#ffe0d4` |
| `--sd-on` | Text and icons on any accent fill | `#000` | `#000` | `#000` |

**Custom palette.** The user enters one hex color. Convert it to HSL `(h, s, l)`, let `S = max(s, 0.35)`, then:

```
a1 = hsl(h,       S,        67%)
a2 = hsl(h + 290, S × 0.45, 72%)
a3 = hsl(h + 200, S × 0.80, 74%)
a4 = hsl(h + 12,  S × 0.85, 80%)
hl = hsl(h + 15,  S,        88%)
warn stays the preset value.
```

**Text-safe variants.** Accent fills stay bright in both themes, with black text on them. When an accent is used as text or a thin mark on the light ground, use the darker variant. In dark mode the variant equals the accent.

```
--sd-a1t:   color-mix(in oklab, var(--sd-a1) 56%, #000)
--sd-a2t:   color-mix(in oklab, var(--sd-a2) 50%, #000)
--sd-a3t:   color-mix(in oklab, var(--sd-a3) 52%, #000)
--sd-a4t:   color-mix(in oklab, var(--sd-a4) 42%, #000)
--sd-warnt: color-mix(in oklab, var(--sd-warn) 78%, #000)
```

**Tint** (unselected choices): `--sd-tint: color-mix(in oklab, var(--sd-a3) 28%, var(--sd-bg))`. Hover: 42%.

### Ground (light and dark)

| Token | Role | Light | Dark |
|---|---|---|---|
| `--sd-bg` | Page and content background | `#f7f4ee` | `#141413` |
| `--sd-ink` | Main text | `#1f1b16` | `#ece8e1` |
| `--sd-sub` | Secondary text, meta, empty track | `#73695e` | `#9a948b` |
| `--sd-row` | Dividers, zebra rows, wells, empty heatmap cells | `#ebe5da` | `#242320` |

### Spacing

Base: 4px. Scale: 4, 8, 12, 16, 20, 24, 32, 48.

- Content padding: 24px top, 32px sides on desktop; 16px top, 12px sides on phone.
- Section header: 24px above, 8px below.
- List rows: 8px vertical padding, 1px `--sd-row` divider.
- Gap between joined segments (frame, button bar): 4px.

In Tailwind, use named sizes, never `px` values in class names (AGENTS.md).

### Typography

| Role | Family | Size | Weight | Case and tracking |
|---|---|---|---|---|
| Page title | Saira Condensed | 34px (phone 28px), line-height 1 | 600 | As written |
| Section header | Saira Condensed | 15px | 600 | Uppercase, 0.10em |
| Button, nav, chip | Saira Condensed | 15px (small 13px) | 600 | Uppercase, 0.08em |
| Field label, column header, status tag | Saira Condensed | 13px | 600 | Uppercase, 0.10em |
| Big number (timer, score, KPI) | Saira Condensed | 40–44px (KPI 30px) | 500 | Tabular numerals |
| Body (user text) | System sans | 15px, line-height 1.45 | 400 | As written |
| Input value (typed, selected, searched) | System sans | 16px, line-height 1.3125 (21px line box) | 400 | As written |
| Meta, detail line | System sans | 13px | 400 | As written |

- Saira Condensed is SIL OFL. Bundle weights 500 and 600 as Latin-subset WOFF2 served by the app. No webfont CDN.
- System sans stack: `-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif`.
- **Saira** is for UI chrome: titles, headers, nav, buttons, labels, chips, tags, placeholders, big numbers, the frame's brand and clock.
- **System sans** is for what a person wrote or reads at length: entry titles, notes, detail lines, list rows, goal names, input values, timeline times.
- Use `font-variant-numeric: tabular-nums` on any number that updates or aligns in a column.

### Radius

Strategy: soft pills with square joins.

- Pills (buttons, inputs, toggles, end of a button bar): `999px`, or half the element height.
- Inner joins between segments: 4px.
- Frame outer corner: equal to the top bar height (32px desktop, 28px phone).
- Frame inner corner (concave fillet where content meets the frame): 20px.
- Content cards and table rows: 10px when a radius is needed.

### Depth

Strategy: borders-only. No shadows. Separation comes from color fills, 2px outlines, 1px row dividers, and the frame.

## Layout: the frame

The frame is a bold bar along the **top** and **left** of the page, joined by one rounded elbow. There is no frame on the right or bottom.

| Part | Desktop | Phone (≤720px container) |
|---|---|---|
| Top bar height | 32px | 28px |
| Left bar width | 22px | 10px |
| Outer padding | 10px | 6px |
| Inner fillet | 20px radius, color of the top-left segment | same |

- **Segments.** Both bars are split into segments with 4px gaps. Top bar, left to right: brand tab "GLEANMO" (a1, rounded top-left) → long a1 segment → short a2 (64px) → a4 holding the clock → short a3 end cap (44px, rounded right). Left bar, top to bottom: a1 (grows) → a4 (56px) → a2 (grows, rounded bottom).
- **Solid option.** A user setting can render the whole frame in a1 with no gaps. Segmented is the default.
- **Clock.** The a4 segment shows the current date and time ("SAT 21 NOV · 13:14") in the browser's local time on desktop and phone.
- **Phone nav.** The left bar drops into an elbow at the bottom of the viewport: a 26px a2 block with a 25px bottom-left radius, a stub that continues the left bar upward, a concave fillet, and a 6px `--sd-bg` break above the stub so the scrolling frame passes behind it. The bottom nav (a button bar) grows out of the elbow. It is sticky at the bottom of the viewport on every screen, including short ones.
- **More page.** The phone nav links to `/app/more`. It uses the same destinations and account controls as the desktop sidebar.
- **Page header.** Inside the content area: page title, then the subtitle in `--sd-sub`, then the desktop nav aligned right.

## Components

### Action hierarchy

| Kind | Look | Use for |
|---|---|---|
| **Primary** | Filled a1 pill, black text, icon left | The one main action in an area: Save, Add, New book, Start |
| **Running** | Filled warn pill, black text, stop icon | The control of something running: Stop |
| **Secondary** | Transparent pill, 2px a3 outline, ink text | Cancel, Add from backlog, Move to tomorrow |
| **Icon-only secondary** | Same as secondary, square padding, `aria-label` and `title` | Row actions in dense lists |
| **Destructive** | Transparent, warn-colored text with icon; 2px warn outline on hover only | Delete, Remove permanently |

- One primary per area. If you want two primaries, one of them is secondary.
- Destructive actions are never filled.
- Pill height: 32px (small: 26px). Padding: 4px 18px. Icon 16px (small 14px), 7px gap.
- Hover: `filter: brightness(1.08)` on fills; a 16% a3 tint on outlined pills.

### Button bar (choose one of a set)

Use the button bar for navigation, view modes (List / Table / Cards), and any segmented choice. It follows the console grouping rule: buttons in a group are joined, not separate.

- Segments joined with a 4px gap. Only the two outer ends are rounded (16px). Inner corners 4px.
- Unselected segment: `--sd-tint` fill, ink text. Hover: 42% tint.
- Selected segment: a3 fill, black text.
- Icon before the label. On phone, view modes show icons only.
- A standalone pill is a single action; a joined bar is a choice. Do not use outlines for choices.

### Inputs

All text inputs, textareas, date and time inputs, and Choices.js widgets share one shape.

- 2px a3 outline, transparent fill, pill radius (18px at 36px height; textarea keeps 18px corners).
- Value text: system sans, 16px. iOS WebKit zooms the page when a focused control is under 16px. Line-height 1.3125 keeps a 21px line box, the height the controls had at 15px.
- **Left cap:** the left border is thick and solid. With a field icon: 36px, the icon (18px, solid, black) sits in the cap. Without an icon: 18px, a plain half-disc.
- **Selects** (Choices.js single): also a 24px right cap holding a black chevron. The chevron flips when open.
- Multi-select chips: a2 fill, black Saira text, 12px radius, × button.
- Focus: whole outline and caps turn a1.
- **Changed field** (`data-original-value` differs): whole outline and caps turn a1, and the label turns a1 and gains " · changed". This replaces the old `border-neon-cyan` class. The mechanism in `main.js` stays the same.
- Placeholder: Saira, uppercase, `--sd-sub`.
- Dropdown panel: `--sd-bg` fill, 2px a1 outline, 18px radius. Highlighted option: a1 fill, black text.
- Choices.js is restyled through its own class names. Do not replace it (AGENTS.md).

### Toggles (checkbox)

- 44×24px pill: 2px a3 outline, 14px a3 left cap, transparent fill.
- Checked: a2 fill and outline, black check mark.

### Running indicator

- **Card:** an 8px-wide warn bar, 4px radius, the full height of the running card, blinking.
- **Inline:** a 9px warn dot before a live duration, blinking.
- Blink: `animation: sd-blink 1.6s steps(2, start) infinite`, with `@keyframes sd-blink { to { opacity: .35 } }`.
- With `prefers-reduced-motion: reduce`, show the mark without animation.
- The running item's times and live duration use `--sd-warnt`.

### Information (never color blocks)

- **Section header:** a solid icon (16px) and the label in the section's accent text color, with optional right-aligned meta in `--sd-sub`. No caps, bars, or rules.
- **Timeline row:** time (sans, `--sd-sub`) · type icon (18px, solid, in the type's accent) · title (sans, ink) with a detail line (13px, `--sd-sub`) · duration right-aligned.
- **Home timeline groups:** static weekday and date headings with extra space between days. Weekdays use `--sd-sub`. Dates and timestamps use the secondary accent `--sd-a3t`.
- **Home, Timers, Log, Today, and Goals lists:** use spacing and alignment to distinguish rows. Keep the existing controls and their focus styles.
- **Goals list:** place the icon-only pin on the right. On narrow screens, progress and figures span the row below the title and details.
- **List row:** text only, 1px divider, `--sd-row` background on hover.
- **Status tag:** Saira 13px uppercase in an accent text color (`reading` a1t, `finished` a3t, `queued` a2t, `abandoned` `--sd-sub`).
- **KPI:** a label with an icon (13px Saira, accent text) over a big number.
- **Progress track:** segmented bar, 12px high, 3px gaps, filled segments a3, empty `color-mix(--sd-sub 22%, transparent)`, rounded only at the ends. Pace marker: 3px ink line.
- **Life event colors:** a user can give a life event one of eight named colors (red, orange, yellow, green, cyan, blue, violet, pink). Tokens `--sd-ev-*` have a light and a dark shade, each at least 3:1 against `--sd-bg`, and do not follow the palette. Use them only for life event marks in the life-in-weeks grid and its lists.
- **Heatmap:** square cells, 2px radius, a1 at 35% / 65% / 100% opacity for low, medium, high; `--sd-row` for empty; today outlined in ink.

## Theming

- Mode: light and dark.
- Toggle: follows `prefers-color-scheme`, with a manual override.
- Palette: Classic, Ice, Rose, or Custom (one hex). Palette changes colors only. There are no layout themes.
- Implementation: set `data-theme` and `data-palette` on `<html>`. A custom palette writes the derived values as inline custom properties on `<html>`.

### Candidate dark palette

These swatches were sampled from the supplied terminal screenshot on 2026-11-22.
The token assignments are proposed for an optional preset.

| Screenshot color | Hex | Proposed Spacedash token |
|---|---|---|
| Near-black background | `#0A0A0A` | `--sd-bg` |
| Charcoal panel | `#1E1E1E` | `--sd-row` |
| Off-white text | `#EEEEEE` | `--sd-ink` |
| Gray secondary text | `#808080` | `--sd-sub` |
| Amber | `#F6A742` | `--sd-a1` |
| Violet | `#9D7CD8` | `--sd-a2` |
| Blue | `#5C9CF5` | `--sd-a3` |
| Peach | `#FAB283` | `--sd-a4` |

The screenshot provides a dark ground only. Start with the existing Spacedash
light ground and warning color, then check contrast in both modes before
adding the preset to Appearance.

## Icons

- Library: **Lucide** (roadmap/archived/083), inline SVG from `src/tech/jgood/gleanmo/ui/icons.clj`. No icon font, CDN, or JS runtime.
- Grid: 24×24, stroke 2, round caps and joins, `currentColor`.
- **Style: solid by default.** Each icon has a line rendering and a solid rendering, both from one geometry:
  - *Body* shapes: stroked in line, filled in solid.
  - *Inner details*: stroked in line, cut out of the fill in solid (SVG mask).
  - *Free lines*: stroked in both (2.3px in solid).
- Draw the solid variant for each Lucide glyph the app uses. Method and examples: the Icon set screen in the reference mockup.
- Sizes: 14px (small pills), 16px (buttons, section headers), 18px (timeline type, input caps, phone nav), 20px (desktop nav blocks), 24px (empty states).
- One icon per entity type everywhere (083). Entity icons take the entity's accent color as text.

## Density

Mode: single, comfortable. Touch targets are at least 44px tall on phone (phone nav 50px, list rows ≥ 44px).

## Motion

- Default transition: 120ms ease-out, for hover and opacity only.
- Blink: running indicator only (see above).
- Loading: no spinner by default; keep the previous content until the new content arrives (HTMX swap).
- Scroll: phone nav is sticky at the bottom of the viewport.
- Respect `prefers-reduced-motion`.

## Token Format

- Export: CSS custom properties with the `--sd-` prefix, defined once in the shared stylesheet. Tailwind config maps semantic names to these variables (for example `bg-sd-a1`, `text-sd-sub`).
- Responsive rules use container queries on the app shell at 720px, so the same component works in a narrow column and on a phone.

## Component Overrides

Restyle these shared components; do not replace them:

- **Choices.js:** restyle through its class names (`.choices__inner`, `.choices__list--dropdown`, `.choices__item--choice`, `is-highlighted`, `is-focused`).
- **Changed-field highlighting:** keep `data-original-value` and the `main.js` comparison; swap the applied class for the a1 outline and label rule.
- **ECharts:** use the palette tokens for series (a3 bars, a1 for the current period), `--sd-sub` for axis text, `--sd-row` for grid lines.

## Applying v1 to a screen

1. Wrap the page in the frame shell. Put the page title and subtitle in the header.
2. Find the area's one primary action. Make every other action secondary, destructive, or a button bar.
3. Make every input the input shape. Add a field icon where the field has a natural one.
4. Remove color blocks from anything that is not pressable.
5. Add the running indicator to anything that is running.
6. Check phone and desktop, light and dark, and the Ice palette. Check that changed-field highlighting still works.

## Decisions

| Decision | Rationale | Date |
|---|---|---|
| Spacedash v1 (Lieutenant level) is the app-wide style | Frame carries character, content stays readable; see `.decisions/ui-style-direction.json` | 2026-11-21 |
| Frame on top and left only | Full border felt boxed in | 2026-11-21 |
| Bold color only on pressable things | Color blocks on information read as noise (Admiral) | 2026-11-21 |
| Running items blink in the warning color | User loves the record-light cue; it must mean "active now" | 2026-11-21 |
| One look per control kind; button bar for choice groups | Separate outlined pills and a segmented nav were two ways to do one thing | 2026-11-21 |
| Inputs: outline plus bold left cap holding the field icon; selects add a right chevron cap | Draws the eye to editable areas; the right cap only where it has a job | 2026-11-21 |
| Destructive actions are quiet text | Delete was too prominent | 2026-11-21 |
| Saira Condensed for UI chrome, system sans for user text | Readable with a hint of sci-fi; show-like faces were too hard to read | 2026-11-21 |
| Lucide with hand-drawn solid variants, solid by default | Keeps the 083 icon system; user prefers solid | 2026-11-21 |
| Segmented frame by default; solid frame as a setting | User preference | 2026-11-21 |
| Palette-only customization (presets plus custom hex) | Layout theme swapping is too costly to maintain | 2026-11-21 |
| Legacy class names (gray, white, neon-*, dark-*, red/green/yellow) redirect to Spacedash tokens | Lets the whole app switch at once; screens move to sd-* names in their pass (roadmap 109) | 2026-11-21 |
| Phone breakpoint is 767px (media query), not a 720px container query | Every page already uses Tailwind `md:` (768px); a different shell breakpoint left 720–767px with no nav | 2026-11-21 |
| Desktop keeps the menu column; primary surfaces render there as a vertical button bar | The column holds the full layered nav and e2e relies on it; a header bar would duplicate it. Revisit in the Home in-depth pass | 2026-11-21 |
| Appearance stored per device (localStorage), not on the user record | No data model change in the first pass; a phone and desktop can differ | 2026-11-21 |
| Saira WOFF2 files are full fonts, not Latin subsets | Converted with woff2_compress (no subsetting); about 35 KB each | 2026-11-21 |
| Loading skeletons are static; `animate-pulse` is disabled app-wide | Rule 2: only running items blink | 2026-11-21 |
| `bg-neon-*` fills use the bright accent | They are pressable blocks with black text; the text-safe variant was too dark in light mode | 2026-11-21 |
| Show the date beside the time on phone | The frame clock also gives the date at a glance | 2026-11-22 |
| Home timeline is unfiltered with static day headings and no rules between entries | The user scans the full feed and leaves days open | 2026-11-22 |
| Open the phone menu as a More page | The menu has a URL and works with browser Back and reload | 2026-11-22 |
| Place goal pins on the right and stack progress below the title on narrow screens | Gives titles and figures room to wrap beside a full-size touch control | 2026-11-22 |
| Form control text is 16px on every viewport | iOS WebKit zooms any focused control under 16px, and the zoom snaps back on the next full page load | 2026-11-30 |
| Life events can override their color with eight fixed named colors (`--sd-ev-*`) | The user picks colors for personal meaning, so they must not shift with the palette; names allow a readable shade per mode, which a free hex would not | 2026-12-28 |
