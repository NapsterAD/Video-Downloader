# NOVA — UI Revamp Direction (Dribbble reference study)

Senior UX review of five references, mapped to NOVA's actual surfaces. Principle:
**patterns transfer, not paint** — a banking hero card pattern is a "status summary"
pattern, not a finance feature.

## Reference → transferable pattern → NOVA surface

### 1 · Banking Mobile App — Ronas IT (light + acid green #90D31F on #E7E9EC/#080808)
What it does well: *data-first minimalism*. One glanceable "balance hero", then a
strict transaction list; exactly one action accent; numbers aligned and legible.
Take:
- **Hero stat card** → Downloads gets a glanceable summary card (active count,
  aggregate speed, storage) like a balance card — scan before you scroll.
- **Transaction-list rigor** → queue rows: leading identity (name), status pill,
  right-aligned tabular numbers (speed/size), progress as a thin confident bar.
- **Accent discipline** → one brand accent for action (orange), one for success
  (NovaSuccess), one for warning (amber), one for failure (terracotta). Nothing else.

### 2 · Vogueon — Phenomenon Studio (muted sage/stone/charcoal editorial)
What it does well: *imagery-first minimalism* and honest statistics ("outfits
curated & saved" dashboard stats). Distraction-free product focus.
Take:
- **Media is the hero** → Home/Library cards lead with the thumbnail surface,
  metadata overlaid or below, never competing decorations.
- **Stat strip** → Library gets "N videos · M audio · Z GB" (their wardrobe-stats
  pattern → library-stats pattern).
- **Muted editorial palette** → replace candy pastels with stone/sage/clay tones
  (light), keeping the existing dark palette.

### 3 · Zest — Phenomenon Studio (near-black + amber #FC9A05, live widgets)
What it does well: *live progress widgets with color-coded state* ("visual fasting
timer… nudges when almost done").
Take:
- **Live progress widget** → the active-transfer card is NOVA's "timer": animated
  progress, live speed, and a completion cue.
- **State color language** → QUEUED neutral, DOWNLOADING brand, PAUSED amber,
  COMPLETED green, FAILED terracotta — identical in queue rows, badges, and
  notifications.

### 4 · Learning OS (modular home / bento)
What it does well: *an operating-system home* — glanceable widgets over feeds.
Take:
- **Widget home** → NOVA Home becomes real modules: "Continue downloading"
  (active transfers), "Recent grabs" (last completed, tap-to-play), site
  shortcuts. The current feed is hardcoded `example.com` placeholders — an
  honest app cannot ship a fake feed; widgets replace it with real data.
- Calm hierarchy, no visual fatigue: fewer, larger modules; generous air.

### 5 · Student Portal Dashboard — Ronas IT (calm tones, status accents)
What it does well: *task cards with filterable statuses + progress bars*, status
color to speed list scanning, "few clicks to the detail".
Take:
- **Queue = task board** → NOVA's filter chips + status-coded cards are already
  this pattern; the revamp aligns colors and adds the row→detail hierarchy.

## Concrete revamp (what ships)

| Surface | Change |
|---|---|
| Home | Fake feed removed → real widget home: active-transfers card, recent-grabs row, shortcuts, search. Empty states when idle. |
| Downloads | Hero stat card (active · queued · storage), status color system, tabular numbers. |
| Library | Stat strip, editorial muted light tints, imagery-forward rows. |
| Tokens | New: NovaAmber (paused), NovaAlert (failed); light thumb palette → muted editorial. |
| Player | Focus mode with in-app controls, background audio and resume support. |

Everything stays theme-aware (light + dark), token-driven, strings in
strings.xml, and all 108 tests green.
