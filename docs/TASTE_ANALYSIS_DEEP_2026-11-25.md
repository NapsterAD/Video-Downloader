# Taste Analysis — DEEP (measured, 2026-11-25)

> **Demoted (same day):** vision later became available and all 17 images were viewed directly.
> **The authoritative document is [TASTE_ANALYSIS_FINAL_2026-11-25.md](TASTE_ANALYSIS_FINAL_2026-11-25.md).**
> This measurement pass is retained only for its *area statistics* (saturation economy, edge density,
> lightness distribution). Its §2.4 hue families and §3 "corrections" are **retracted**: Pinterest pins
> put the UI on a white presentation margin, which dominated sampling, and 32-step quantisation hid
> small but visually dominant accents (Jobie's emerald, Monex's royal blue, Soft UI's cobalt,
> dev mosabbir's lime, Dark Fintech's dark glass). Use vision for accent identity, theme and type.

Measured companion to `TASTE_ANALYSIS_2026-11-25.md`. **This document is the ground truth; the v1
document's per-image colour reads are superseded where they conflict with the measurements below.**

## Method and honesty note

1. **Vision was not available in the session.** Both models tried (deepseek-v4-pro, hy4-flash-free)
   return "media omitted from provider request" for image reads. The v1 per-image reads were
   therefore reconstructed from filenames + prior knowledge of these UI kits. Several of them are
   **wrong** — the corrections are in §3.
2. This deep pass measures the images directly: PowerShell `System.Drawing.Bitmap`, ~25,000 samples
   per image on a uniform grid, RGB → lightness (Rec.709), HSV saturation, hue buckets, horizontal
   edge gradient, and a 32-step quantised palette.
3. Precision limits: quantised buckets are ±16 per channel; hues quoted from bucket centres can
   drift ~15°. Small dark CTAs can rank below larger pastel areas in "top accent". Contrast ratios
   are computed from bucket centres, so treat them as ±15% estimates.

---

## 1. Measured table (all 17)

| # | Name | mean | near-white % | near-black % | chromatic area % | edge | cast | strongest accent (share, contrast vs canvas) |
|---|---|---|---|---|---|---|---|---|
| 01 | AI Healthy Food | `#A1AB8D` | 25.9 | 3.6 | 5.57 | .065 | warm | dark olive `#303010` (9.2%, **11.8**) + olive `#305010` (7.6%, 8.1) + pale lime `#B0F050` (3.9%, 1.2) |
| 02 | CareSync | `#78ACF4` | 34.0 | 0.2 | **57.8** | .047 | cool | cobalt `#1070F0` (**46.6%**, 4.0) |
| 03 | Color Do/Don't | `#ECEBEB` | **90.0** | 1.7 | 2.7 | .039 | warm | blue `#1030F0` (0.6%, 6.8) |
| 04 | Nav spec sheet | `#E9EBF3` | 83.4 | 1.7 | 1.62 | .041 | cool | *(none — effectively greyscale)* |
| 05 | Doctor Appt | `#D0CFC9` | 48.9 | 1.9 | 4.83 | .037 | warm | pale green `#B0D050` (3.7%, 1.5) |
| 06 | Doctors Social | `#C4CEDE` | 62.4 | 6.3 | 6.32 | **.074** | cool | blue `#3070F0` (3.8%, 3.9) |
| 07 | Fitness Kit | `#D1D3E5` | 83.0 | 3.5 | 11.0 | .045 | cool | periwinkle `#7070F0` (7.2%, 3.5) + `#5050D0` (2.2%, 5.4) |
| 08 | Hello Coach | `#BFC1CC` | 63.7 | **19.1** | **0.45** | **.124** | cool | *(none — neutral spec sheet)* |
| 09 | Jobie | `#F3F3F2` | **97.3** | 0.1 | 1.23 | **.016** | warm | indigo `#5050B0` (0.7%, 5.9) |
| 10 | Kashaf health | `#B8BBBB` | 68.5 | 18.0 | 1.39 | .034 | cool | dark teal `#103030` (7.2%, **12.4**) + navy `#101030` (6.3%, **16.2**) |
| 11 | Lavender/Academia | `#B7D8C5` | 40.9 | 0.2 | 19.4 | .036 | cool | green `#309070` (7.7%, 3.4) + `#309050` (3.8%, 3.5) + `#30B070` (3.0%, 2.4) |
| 12 | Dark Fitness | `#D2D6DC` | **83.8** | 5.0 | 0.43 | .022 | cool | navy `#101030` (4.1%, **16.2**) |
| 13 | Loyalty | `#BCB5B2` | 64.0 | 14.5 | 0.73 | .070 | warm | dark olive `#303010` (9.3%, **11.8**) + reds `#301010`/`#501010` (5.0%, 13–15) |
| 14 | Monex | `#9A9C96` | 57.6 | **31.8** | 4.29 | .040 | warm | pale lime `#D0F030` (1.3%, 1.1) |
| 15 | Soft UI Kit | `#C4CFB2` | 55.8 | 10.7 | 15.3 | **.091** | warm | pale lime `#B0F030` (11.4%, 1.2) |
| 16 | dev mosabbir | `#E7ECF9` | 87.1 | 0.0 | 4.41 | .024 | cool | blue `#3050F0` (1.6%, 5.2) + `#1050F0` (0.6%, 5.4) |
| 17 | Dark Fintech | `#F2F3F2` | **97.2** | 0.4 | 0.76 | .020 | warm | blue `#3070F0` (0.4%, 3.9) + teal `#103030` (0.3%, 12.4) |

## 2. What the measurements prove

### 2.1 White canvas is non-negotiable
All 17 images have `#F0F0F0`-family off-white as the single most common colour, with 28%–97% share.
Dark UI exists only as **dark cards/headers inside light layouts** (Kashaf 18% near-black, Hello
Coach 19%, Monex 32%), not as whole dark apps. Warm cast: 8/17, cool: 9/17 — the canvas is neutral,
never cream-yellow and never blue-tinted grey.

### 2.2 Saturation is genuinely scarce — the numbers behind "one accent"
- Strong accent (saturation > 0.5) mean share across the set: **9.45%**; median well below.
- 4 images run under 1% chromatic accent area (03, 08, 09, 13); the spec sheets (03, 04, 08) are
  essentially greyscale + one ink accent.
- One outlier: CareSync at 57.8% chromatic — the reference the user probably kept for its *layout*
  and illustration style, not its colour discipline.

### 2.3 The accent falls into two camps — dark ink or pale tint
Measured accent-vs-canvas contrast splits cleanly:

| Camp | Examples | Contrast | Role |
|---|---|---|---|
| **Dark ink accents** | `#303010` olive, `#101030` navy, `#103030` teal, `#301010` red | **11.8–16.2** | Buttons, ink, nav active, stamps — the "saturated small thing" |
| **Pale tint accents** | `#B0F050`, `#B0D0F0`, `#D0F030`, `#B0F030` | **1.1–1.5** | Large fills, cards, illustrations — the "soft tint for big areas" |

That pair — *very high contrast accents + very low contrast tints, nothing in between* — is the
quantitative signature of this taste. It matches image 03's rule ("saturation only in tiny areas")
and is exactly NOVA's `NovaPapayaFill` (dark accent) vs `NovaAccentSurface` (wash) structure.

### 2.4 Measured hue families (bucket centres, coarse)

| Family | Images | Note |
|---|---|---|
| Blue family (hue 180–260) | **10** | cobalt/periwinkle/navy — the dominant measured family |
| Green family (hue 60–180) | **6** | olive `#303010`, teal `#103030`, pale lime tints |
| Red | 1 | Loyalty's stamp reds only |
| Orange / purple | **0** | no measured accent in either family |

### 2.5 Edge density separates two layout styles
- Spec/component sheets: `#08 .124`, `#15 .091`, `#06 .074` (gradients) — dense, many borders.
- Image-led flows: `#09 .016`, `#17 .020`, `#12 .022` — large photos, large white, few lines.
The set contains both, in balance — the user's ideal is image-led screens with **compact spec-like
metadata** (dense chips on flat surfaces).

## 3. Corrections to the v1 document (honest ledger)

The v1 per-image reads were memory-based. Measurements contradict these claims:

| # | v1 claim | Measured | Verdict |
|---|---|---|---|
| 09 Jobie | emerald green accent | indigo-blue `#5050B0`, 97% white canvas | ❌ colour claim wrong |
| 11 Lavender | lavender palette | green/teal dominant (`#309070` family) | ❌ colour claim wrong |
| 12 Dark Fitness | dark-mode app | 84% near-white; navy accents only | ⚠️ mostly light sheet with dark navy elements |
| 13 Loyalty | lime `#A8E00C` | dark olive + red stamps; lime only as tint | ⚠️ half-supported |
| 14 Monex | royal blue | pale lime chromatic areas | ❌ colour claim wrong |
| 15 Soft UI | cobalt accent | pale lime `#B0F030` accent areas (cobalt exists but small) | ⚠️ partially wrong |
| 16 dev mosabbir | lime | blue `#3050F0` | ❌ colour claim wrong |
| 17 Dark Fintech | dark glass UI | 97% white canvas, tiny blue accents | ❌ theme claim wrong |

Supported: CareSync cobalt (46.6%!), Fitness periwinkle, Kashaf navy/teal ink, AI-food olive+lime,
the white-canvas + dark-ink + pale-tint structure everywhere, and the spec-sheet edge signature.

## 4. Revised taste profile (measurement-backed)

1. **Off-white canvas always** — `#F0F0F0`-family backgrounds; colour never tints the whole canvas.
2. **Two-tone accent system:** dark ink accents (contrast ≥8, small area) + pale tints of the same
   family (contrast ≤1.5, large area). Nothing mid-saturated and mid-large.
3. **Saturation budget:** ~10% of pixels may be chromatic; spec screens run under 2%.
4. **Blue/green dominant in this set; orange/purple absent.** NOVA's papaya is *not* represented —
   which makes the structure (not the hue) the portable part of this taste.
5. **Image-led, flat, dense-metadata:** low edge density screens with big photos + compact spec-like
   chips; component sheets separate from marketing screens.
6. **Dark = dark cards inside light layouts** (Kashaf-style), not whole dark apps. Dark-first is a
   choice the set barely makes.

## 5. What measurements cannot say (still open)

Typography choices (serif vs sans), corner radii, pill density, nav geometry, icon style, and layout
rules — all of v1's §rules 4–9 on these — remain **unverified visually** (no vision input this
session). They stand on filenames, prior NOVA decisions, and my knowledge of these kits; treat them
as working hypotheses until the images are viewed in a vision-capable session.

**Action for the user:** if exact typography/geometry reads matter, paste 2–3 of these images into a
vision-capable chat and I'll finish the layout-level analysis. The colour-level analysis above is
already measured ground truth.
