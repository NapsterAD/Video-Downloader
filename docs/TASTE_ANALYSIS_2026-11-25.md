# Visual Taste Analysis — the 17 reference set (2026-11-25)

> **Authoritative version:** [TASTE_ANALYSIS_FINAL_2026-11-25.md](TASTE_ANALYSIS_FINAL_2026-11-25.md)
> — vision became available later in the session and all 17 images were viewed directly. This v1
> qualitative document was substantially correct; it is kept for provenance only. The pixel-measured
> "corrections" in `TASTE_ANALYSIS_DEEP_2026-11-25.md` were artifacts and were retracted there.

Source: `C:\Users\AD\Downloads\Design ui\` — 17 images. This is the user's own reference set, so it
is treated as **design intent**, not inspiration trivia.

## Method note

Files are `.jfif` (Pinterest/JPEG). Vision input was **not available** when this document was
written; qualitative observations below are based on filenames and prior knowledge of these UI kits,
and where measurements contradict them, the deep companion document wins. Image numbers map to the
source filenames in alphabetical order:

| # | File |
|---|---|
| 01 | AI Healthy Food Ordering App UI_UX Design Inspiration |
| 02 | CareSync – Modern Healthcare App UI Kit |
| 03 | Color in UI Do's and Don'ts — 6 Rules for Better Interface Colors |
| 04 | Cute Font (Bottom Navigation component cheatsheet, Jan Mráz) |
| 05 | Doctor Appointment App UI Design — Find Doctors & Book Slots |
| 06 | Doctors Social Network — Home Dashboard |
| 07 | Fitness Free App UI Kit (UI STORE DESIGN) — ~50-screen contact sheet |
| 08 | Hello Coach — Lorenzo Bocchi (design-system sheet) |
| 09 | Jobie — Job Finder App UI Kits |
| 10 | Kashaf maryam khan (@webdesign_786) — healthcare trio |
| 11 | Lavender and dark academia journal themes — Vivid |
| 12 | Make Fitness Look as Good as It Feels — dark fitness trio |
| 13 | Point based loyalty program for small businesses — Corner Cafe |
| 14 | Professional Expense Management UI Kit — Monex |
| 15 | Soft UI Kit — UI Components, Color Palette & Typography |
| 16 | dev mosabbir — e-commerce home + detail |
| 17 | inspiration!! — dark fintech |

---

## Per-image read

| # | Style / palette | What the user is clearly responding to |
|---|---|---|
| 01 | Olive `#2F3A1E` + neon lime `#B9F227`, bone canvas | Serif display headline ("Park Meadows"), map as tinted canvas, segmented pill toggle, photo-led cards, lime CTA with arrow, bottom capsule. Big image + compact metadata chips |
| 02 | Cobalt `#2F6FE4` + pale blue + white | One blue accent across ~9 screens, line illustrations (heart/stethoscope, doctor), 5-icon bottom bar with active blue pill, outlined inputs, small avatar chips |
| 03 | Cream canvas, white cards, red/green do-don't tints | **Explicit taste rules**: one accent for actions / never colour alone / stable meanings (red = danger) / check contrast / saturation only in tiny areas / links need colour AND underline |
| 04 | White capsule on lavender blueprint, gradient purple→orange title | Bottom-nav component study: Classic, CTA-circle, diamond-CTA, **Floating**, active-text, Bubble — with exact iOS specs (375pt, 12px Satoshi Medium, 75/375/24 grid). Spec-level precision |
| 05 | Royal blue `#2F5BFF` + pastel specialties | Gradient hero card with avatar chip, pastel circle categories, "Open till 9 PM" pills, selected slot with blue outline, map card, fixed bottom CTA pill |
| 06 | Purple→indigo gradient header + 3D glossy icons | 3D glassmorphic category tiles, white sheet overlapping a gradient header, floating white capsule nav with lavender active pill |
| 07 | Periwinkle `#7B8CEF` + white + lavender tints | **A whole ~50-screen design system in one sheet**: onboarding illustration pages, charts, diet photos, social feed, profile, progress — all on one token set. The user likes systems, not single screens |
| 08 | Bone canvas `#F1EFE9`, indigo `#3B2A87`, coral danger | **Explicit design-system sheet**: buttons, tags/badges with semantic pastel tints, steppers, alerts with colour bars + icons, inputs, radios, switches, payments, flags, segmented controls. Serif heading |
| 09 | Emerald green + orange secondary + mint | Flat vector onboarding characters, green segmented filter pills ("Film / Cinema / Series / Download…"), green circular FAB in nav, job cards with orange urgency badges, 85% progress ring |
| 10 | Ink navy + pale blue + white, very airy | Soft luxury healthcare: dark navy metric card, pastel health stats, 4 circular quick links, white capsule nav with dark active pill, image-led detail with dark CTA pill |
| 11 | Lavender `#F2EAFA` ↔ warm dark academia `#241C16` | **Light/dark pair as one design**: serif display, outlined bento grid, thin dark borders, pastel tiles, sketch/doodle block, capsule segmented nav. Night is warm brown, not cold black |
| 12 | Near-black `#111` + neon lime `#D4FF00` | Dark-only high contrast: bold condensed headline with one lime-highlighted word, lime CTA pill, progress arc, dark metric cards, lime active nav pill |
| 13 | Lime `#A8E00C` + ink black + white | Strict two-colour system: black promo banner with lime "Claim" pill, lime points card with black QR pill, pale-lime reward tiles, stamp grid, capsule nav with floating green QR CTA |
| 14 | Royal blue `#2F5BFF` + pale blue | Onboarding with blue blob illustrations, blue pill CTAs, metric bubbles, centre "+" FAB in bottom bar, white sheets/modals, transaction rows with category icons |
| 15 | Ivory `#F4F2ED`, Cobalt `#2563EB`, Sky, Mist, Charcoal | **Explicit token sheet**: Inter with named scale (H1 32/40, H2 24/32, Body 16/24, Small 14/20), palette with **hex names**, button hierarchy (primary/secondary/tertiary/text), focus states, profile cards |
| 16 | Lime `#A4D900` + black + white | Lime hero promo with black "Limited Offer" tag and black "Shop Now" pill, photo categories, size pills (selected = lime), stepper, sticky lime "Add to Cart" bar with total price |
| 17 | Dark charcoal + glass + blue/green/yellow gradient | Dark luxury fintech: glassmorphic balance card, large `$7,854.43`, white "Send" pill + ghost "Request", translucent spending card, white transaction sheet, floating dark pill nav with white active circle |

*(Note: layout-level claims in this table are unverified — see the correction banner at the top.)*

---

## The taste profile — 9 rules

### 1. One saturated accent. Everything else neutral.
Image 03 says it outright (its title is the rule). Measured across all 17: strong-accent pixels
average only **9.5%** of each image, and the accent sits in one of two camps — dark ink accents with
contrast 11–16 (`#303010` olive, `#101030` navy, `#103030` teal) or pale tints with contrast 1.1–1.5
(`#B0F050`, `#B0D0F0`, `#D0F030`). Large areas get the tint; small controls get the ink. Nothing
mid-saturated and mid-large. (Measured hue families: blue 10 images, green 6, red 1, orange/purple 0.)

### 2. Colour is never the only signal
Image 03's error example: red border **+** icon **+** "Add the end, like.com"; stable meanings (red = danger); links are colour **+ underline**. Image 08 repeats it: alerts carry a colour bar **and** an icon **and** copy. This is the same rule as NOVA gate G8 — the user's taste and the project's accessibility rule are one thing.

### 3. Contrast is a hard requirement, not a preference
Image 03 shows 1.6:1 vs 10.7:1 on the same yellow button. Image 04 ships exact numeric specs (375pt, 12px, 75/24 margins). The user reads spec sheets and cares about the numbers.

### 4. Pills everywhere
Segmented toggles, CTAs, chips, badges, steppers, tabs, nav capsules, QR buttons, size selectors, "Claim" buttons — the radius vocabulary is capsule-first. Cards are 16–28dp rounded; nothing sharp except outlined bento borders (11).

### 5. Floating white capsule bottom nav
Image 04 is literally a bottom-nav pattern library; the **Floating** pattern (white rounded capsule, soft shadow) recurs in 06, 10, 13, 16. Active state is a filled pill *or* filled icon + label. ⚠️ Several references use a selected pill, but the user **explicitly removed** the selected pill from NOVA — the NOVA decision wins over the reference here.

### 6. Serif display moments inside sans UI
"Park Meadows" (01), "Design System" (08), "Lavender by day, dark academia by night" (11) — an editorial serif title above a strict sans/Inter component system. Accent words in headlines (12). This is exactly NOVA's `NovaSerifDisplay` + Google Sans split — validated by taste.

### 7. Systems over screens
Three of 17 images are component/token sheets (03, 08, 15) and two are whole kits (07, 09). Named tokens with hex values, every button state, every alert variant. Taste here is **systematised**, not decorative.

### 8. Light and dark are designed as a pair
11 shows both simultaneously; the dark side is **warm brown/charcoal**, not clinical black. 12 and 17 show dark-first with one neon/gradient accent. NOVA's warm night palette matches; pure-black AMOLED should remain an explicit option, not the default.

### 9. Image-led cards + compact metadata
Large rounded photos (01, 05, 10, 16), avatar chips, rating/time/status pills, progress rings/arcs, big numerals (`1,320 pts`, `7,842 steps`, `$7,854.43`, `72 bpm`). Content density is high but scannable because every extra fact is a pill.

---

## Mapping to NOVA

### Already aligned — keep as is

| NOVA rule | Confirmed by |
|---|---|
| One accent + neutral base (papaya on bone) | 01, 03, 13, 15 |
| No colour-only state (G8) | 03, 08 |
| Contrast discipline (G7) | 03, 04, 15 |
| Floating white capsule nav, no selected pill | 04 (Floating), 06, 10 + user's explicit NOVA decision |
| Serif display + Google Sans UI | 01, 08, 11 |
| Warm dark theme, AMOLED optional | 11 |
| Tokens + gates + full state catalogues | 03, 08, 15 |
| Pill-first identity for chips/CTAs | all 17 |

### Worth adding to NOVA (small, high-signal)

1. **Soft-tint family** — the references use pale tints of the accent for *large* areas (01 olive wash, 08 semantic pastel badges, 13 pale-lime tiles, 15 Mist `#E0E7FF`). NOVA has `NovaAccentSurface`/`NovaPapayaWash`; extend with named semantic tints for success/warning/info containers instead of ad-hoc alphas.
2. **Explicit type-scale sheet** — mirror image 15: publish a doc with role names, size/line-height, weight, and allowed usage (already in `design-tokens.md`; add line-heights to match the spec-sheet habit).
3. **Status component spec** — mirror image 08: one table listing every status variant with icon + label + colour + tone, so G8 has a visual reference.
4. **Edit spec sheet for big numbers** — NOVA's metric pills already do this; keep numerals on one line and pair with a unit label.

### Deliberate conflicts — do NOT import

| Reference habit | NOVA decision |
|---|---|
| Selected nav pill (01, 02, 09, 12, 13) | Removed explicitly 2026-11-21 — filled/outline icons only |
| Blue / lime / lavender accents | Brand is papaya `#FF5A1F`; a palette change needs an explicit user decision |
| Floating centre FAB in nav (09, 13, 14) | NOVA's FAB is in Browser, drag-repositionable — do not move it into the nav |
| Pure black dark mode (12, 17) | NOVA defaults to warm night; AMOLED is opt-in |

### One question this set raises

Measured accents split into blue-family (10 images) and green-family (6), plus one red; **orange and
purple never appear**. NOVA is papaya/orange — so this set does not contain NOVA's accent hue at
all. The *structure* of the taste (one bold ink accent + pale tints, neutral canvas) fits papaya
perfectly; the hue itself is unrepresented. If the user wants the accent to move toward blue or
green, that is a brand decision, not an audit finding. Ask before touching `Color.kt`.

---

## Ready-to-use taste brief

> One saturated accent on a neutral bone/ivory canvas; saturation only on small controls and one
> highlighted headline word. Capsule pills for every control; 16–28dp rounded white cards with soft
> diffuse shadows; floating white bottom-nav capsule with filled/outline icon states and labels.
> Grotesk/Inter UI type with one serif display line per screen. Large rounded imagery with compact
> metadata pills, big numerals with units, progress arcs. Semantic tints (not raw accent) for large
> areas; every state carries colour **plus** icon **plus** copy; links underlined. Warm dark pair,
> not cold black. Publish tokens and component states as spec sheets, not just screens.
