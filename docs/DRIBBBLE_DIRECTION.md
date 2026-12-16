# Dribbble-inspired direction for NOVA (measured, 2026-11-20)

User-approved reference shots, analyzed quantitatively (dominant-palette + tone stats via PIL).
Use as PATTERN inspiration — do not copy pixel compositions or assets; keep NOVA's orange brand.

## Measured design languages

| Shot | Canvas | Accent (measured) | Feel |
|---|---|---|---|
| Banking Mobile App (Ronas IT) | near-white #F0F0F0, 84% light | lime #C0E454 | light fintech, list+summary discipline |
| Vogueon ecommerce (Phenomenon) | light warm-gray | vivid lime #B4FC3C | media tiles, warm light canvas |
| Zest healthcare (Phenomenon) | mid-gray, 21% dark surfaces | amber/gold #FCC018 | premium, moody dark cards on light |
| Learning OS (Tino) | light #F0F0F0 + soft blue #90B0F0 | orange #F08424 | playful, modular cards, roadmap |
| Student Portal (Ronas IT) | light | peach #D89C6C + violet #9C84F0 | dashboard stats, pastel category cards |

NOVA today: ultra-light canvas (lum 242) + single orange accent #FC6024 — the same
"one-accent on light canvas" discipline all five shots use. Learning OS's accent
(#F08424) is the closest brand sibling; its style transfers 1:1.

## What to borrow, per NOVA screen (pattern-level only)

- **Home** (Learning OS + Vogueon): modular media tiles with rounded 20-24dp corners,
  generous canvas whitespace, category chips ABOVE the grid (not beside), a single
  hero search that spans full width with subtle border. Playful = tile hover/press scale.
- **Downloads** (Banking): a summary header like a balance card — "Storage used /
  active transfers / total MB" in one elevated card — then transfer rows with leading
  icon tile, two-line text, trailing status pill. Section chips under the header.
- **Library** (Student Portal): dashboard stats row (Videos / Audio / Total size) as
  three compact stat cards, then filter chips, then grid of media tiles (Vogueon style).
- **Player + Browser dark surfaces** (Zest): dark cards #242630-family on light canvas
  look premium only with raised contrast; muted text on dark must be >= #B9BEC7.
  Zest-style amber highlight maps to NOVA's deep-orange #B84A12 / fill #F05E1E.
- **Settings** (Banking): grouped list sections with 18dp-radius group cards, leading
  icon in tinted circle, trailing chevron/state — already NOVA's pattern; refine spacing.

## Tokens consistent with the references

- Canvas stays #F7F8FA (all five refs use a near-white canvas; NOVA matches).
- Elevated card: pure white with 1dp #E4E6EA border on #F7F8FA (Banking/Zest style),
  or Zest-style dark card #242630 for media/player surfaces.
- Corner radii: cards 18-24dp, chips/scroll pills 12-14dp, FAB 24dp.
- One accent only: NOVA orange #FC6024 (fills/icons/large text), #B84A12 small text,
  #F05E1E pressed. No second accent — references win by restraint.
- Progress/stats color-coding: use accent for active, #16806A for complete.

## Do NOT copy
- Exact layouts, illustrations, logos, icon sets, or pixel compositions of the shots.
- Their accent hues (lime/gold/violet) — NOVA keeps orange.
