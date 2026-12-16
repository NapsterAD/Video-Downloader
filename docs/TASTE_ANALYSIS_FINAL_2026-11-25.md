# NOVA Taste — FINAL, vision-verified (2026-11-25)

**This is the authoritative document.** Vision became available on the final pass, so all 17 images
were viewed directly. Earlier documents are demoted: `TASTE_ANALYSIS_2026-11-25.md` (v1, qualitative)
was substantially right; `TASTE_ANALYSIS_DEEP_2026-11-25.md` (area measurement) is useful only for
*area statistics* — its "accent identity" corrections were artifacts and are retracted in §4.

## 1. Verified per-image read

| # | Source | What is actually there |
|---|---|---|
| 01 | AI Healthy Food | Olive `#2F3A1E` map canvas + neon lime `#B9F227` CTA; **serif display** "Park Meadows"; white segmented pill; photo cards; bottom capsule nav with green selected pill |
| 02 | CareSync | Cobalt `#2F6FE4` on white/pale blue; line illustrations (heart/stethoscope, doctor); 9 screens; active blue nav pill; outlined inputs, small avatar chips |
| 03 | Color Do's/Don'ts | Cream canvas, white rounded cards, black grotesk heading; **six explicit rules**: one accent / never colour alone / stable meanings / check contrast / saturation in tiny areas / links underlined. Do-Don't panels with pale red-green tints |
| 04 | Nav cheatsheet (Jan Mráz) | Six bottom-nav patterns; **Floating** = white capsule; "Active text" variant with lavender active pill; exact spec diagram: 375pt, Satoshi 12 Med, 75/24/134, 5px top / 34px bottom |
| 05 | Doctor Appointment | Royal blue `#2F5BFF` gradient hero; pastel specialty circles (pink/mint/peach/lavender); photo clinic cards with "Open till 9 PM" pills; selected blue-outlined slot; fixed blue CTA pill |
| 06 | Doctors Social | Purple gradient header, **glossy 3D icons**; white sheet overlapping header; floating white capsule nav with lavender active pill |
| 07 | Fitness kit (~50 screens) | Periwinkle `#7B8CEF` + white + lavender; flat vector people illustrations; charts, food photos, social feed, profile — one token set across the whole kit |
| 08 | Hello Coach — Design System | Bone canvas, **serif** "Design System"; indigo `#3B2A87` primary, coral danger; pastel semantic badge tints; every button/stepper/alert/input/radio/switch state laid out |
| 09 | Jobie | **Emerald green** `#2E9B5F` on pale mint; green segmented pills; flat vector onboarding; green circular FAB in nav; orange urgency badges on job cards; 85% progress ring |
| 10 | Kashaf healthcare | Ink navy + pale blue + white; navy metric card "08", pale stat tiles, circular quick links; floating white capsule nav with dark active pill; dark navy CTA on detail |
| 11 | Vivid journal | **Lavender day / warm dark-academia night, shown side by side**; serif display; thin-outlined bento grid; pastel tiles, doodle sketch; green habit ring; capsule segmented nav (Today/Calendar/Settings) |
| 12 | Dark fitness | Near-black `#111` + neon lime `#D4FF00`; condensed bold headline "PUSH YOUR LIMITS **EVERY DAY**" with lime word; lime CTA pill, lime progress arc; dark metric cards; lime active nav pill |
| 13 | Corner Cafe loyalty | Lime `#A8E00C` + ink black + white; black promo banner with lime Claim pill; lime points card with black QR pill; stamp grid; capsule nav with floating lime QR button |
| 14 | Monex | **Royal blue `#2F5BFF`** on white/pale blue; blue blob illustrations; blue pill CTAs; metric bubbles; centre "+" FAB; white sheets and transaction rows |
| 15 | Soft UI Kit | Ivory `#F4F2ED`, **Cobalt `#2563EB`**, Sky `#60A5FA`, Mist `#E0E7FF`, Charcoal `#1F2937`; Inter scale H1 32/40, H2 24/32, Body 16/24, Small 14/20; button hierarchy + focus states |
| 16 | dev mosabbir | **Lime + ink black**; lime promo hero with black "Limited Offer" tag + black Shop Now pill; size pills (selected lime); sticky lime Add-to-Cart bar; floating white nav with lime active pill. Price text at bottom is visibly clipped by the nav — a flaw in the reference |
| 17 | Dark fintech | Dark glass card with green-yellow-blue gradient bar; `$7,854.43` giant numeral; white Send pill + ghost Request; dark translucent spending card; **white transaction sheet** with rounded top; dark floating pill nav with white active circle |

## 2. The taste — verified rules

1. **One saturated accent, neutral base.** Lime+ink (01, 12, 13, 16), cobalt/royal blue (02, 05, 14, 15), lavender/indigo (04, 06, 08, 11), navy+pale blue (10), periwinkle (07). Never a rainbow.
2. **Colour never alone** — img 03's explicit rules: error = border + icon + words; red means danger; links = colour + underline; check button contrast (1.6:1 vs 10.7:1). This is NOVA gate G8 verbatim.
3. **Saturation in small areas; soft tint for large.** img 03 rule 05 — the visual signature of the whole set: tiny vivid pills/CTAs on big neutral or pastel surfaces.
4. **Pill-first vocabulary** — segmented controls, CTAs, chips, badges, toggles, nav capsules; cards 16–28dp rounded.
5. **Floating white capsule bottom nav** with soft shadow — img 04's "Floating" pattern recurs in 06, 10, 11, 13, 16. Active state varies (filled pill, filled icon, or active text), but the capsule is constant.
6. **Serif display + sans UI** — 01, 08, 11; NOVA's `NovaSerifDisplay` + Google Sans split is validated.
7. **Systems over screens** — 03, 08, 15 are spec sheets; 07, 09, 14 are full kits. Named tokens, hex values, every state.
8. **Light/dark designed as a pair** — 11 is the clearest: lavender day, warm brown night (not cold black). 12/17 show dark-first variants with neon/gradient accents.
9. **Image-led cards + compact metadata** — big rounded photos, avatar chips, status/rating pills, big numerals with units, progress arcs/rings (01, 05, 10, 17).
10. **Spec precision** — measured diagrams with pt/sp/hex values (04, 15) are part of the taste, not noise.

## 3. Mapping to NOVA

**Already aligned — protect:** papaya-on-bone single accent; pill language; floating white capsule nav;
serif display + Google Sans; warm night; token/gate culture; no-colour-only rule.

**Worth adding (small):** semantic pastel tint family for large areas (08, 11); explicit type-scale
sheet with line-heights (15); a status component spec table with icon+label+colour (08 + 03).

**Deliberate conflicts — do not import:** selected nav pill (several refs, removed from NOVA);
centre FAB inside bottom nav (09, 13, 14 — NOVA's FAB lives in Browser and is draggable); pure-black
default dark (12 — NOVA uses warm night, AMOLED opt-in); blue/lime/lavender accents as brand change.

## 4. Reconciliation — why the pixel "corrections" were wrong

The deep measurement pass sampled ~25k pixels/image and reported "orange/purple 0, blue 10, green 6",
"17/17 white canvas", and claimed the v1 colour reads for 09/11/12/13/14/15/16/17 were wrong.
**Direct viewing disproves that:** 09 is emerald, 11 is lavender/brown, 12 is dark+lime, 13/16 are
lime+ink, 14 is royal blue, 15 is cobalt, 17 is dark glass. Two causes:

1. Pinterest pins present the actual phone UI on a **white/light page margin**, which dominated the
   pixel sample — "white canvas" often measured the *presentation background*, not the app screen.
2. 32-step quantisation plus `[int]` rounding produced bucket centres that mis-assigned hue and hid
   small but visually dominant accents (e.g. Jobie's emerald pills).

Area statistics that still hold: saturation is scarce in most pins; component sheets are denser
than image-led screens. **Accent identity, theme and typography must come from vision — not from
area histograms.** This document is the ground truth for those.
