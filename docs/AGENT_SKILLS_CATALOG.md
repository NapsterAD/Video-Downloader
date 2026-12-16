# Agent Skills Catalog — Design, Backend, Research, Audit

Compiled: **2026-11-24** · Additions **2026-11-25**: anthropics/skills full 19-skill listing, `Leonxlnx/taste-skill`, `mengto/skills` · Additions **2026-11-29**: 10 design/motion/craft repos inventoried from shallow clones (§1.7) · Additions **2026-11-30**: 12 UI component libraries + `pick-ui-library` skill from one video (§1.8), then a second video's 14 links (§1.9) · Source: GitHub search API + repo pages, then verified per-repo.

Scope: `SKILL.md`-format agent skills (Claude Code / Codex / Cursor / Copilot / Gemini CLI / ZCode-compatible).
Star counts are as reported by the GitHub API on the compile date — treat them as popularity, not quality.

> **Trust note.** A skill is instructions plus, often, executable scripts. Installing one is closer to
> installing a package than to reading a blog post. Every entry below is third-party unless marked
> official. Read the `SKILL.md` and any `scripts/` before adding it to a global skills directory.

---

## 0. TL;DR — what to actually install for Nova Downloader

| # | Skill | Category | Why this one |
|---|---|---|---|
| 1 | `plugin87/ux-ui-agent-skills` | Design system + a11y gate | 52 objective gates that fail the build; DTCG tokens; WCAG 2.2 AA–AAA. Directly applicable to `core/designsystem`. |
| 2 | `nextlevelbuilder/ui-ux-pro-max-skill` | Visual direction | Only high-popularity skill that explicitly ships a **Jetpack Compose** stack profile. |
| 3 | `supabase/agent-skills` *or* `OtterMind/Nubase` | App backend | Official Supabase is the safest; Nubase if you want a self-hostable AI-native BaaS. |
| 4 | `199-biotechnologies/claude-deep-research-skill` | Researcher | 8-phase pipeline + source-credibility scoring; the most structured of the deep-research skills. |
| 5 | `cdmx-in/security-review` | Auditor | Runs real scanners (Semgrep, gitleaks, TruffleHog, Trivy, osv-scanner, ZAP) and re-verifies findings against source. |
| 6 | `aldefy/compose-skill` + `skydoves/compose-performance-skills` | Android ground truth | androidx source receipts + recomposition/perf rules; complements your existing audit docs. |

Skip-everything-else is a defensible default: six well-chosen skills beat sixty canned prompts, and each
extra skill costs context in every session.

---

## 1. Designer / Design / UI-UX skills

### 1.1 Full design-intelligence skills (process + direction)

| Repo | ★ | What it is |
|---|---|---|
| [nextlevelbuilder/ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) | 153,555 | Design intelligence for professional UI/UX; 22 stack profiles incl. **Jetpack Compose**; styles, colour, typography, effects, anti-patterns. Site: uupm.cc. Install: `npx ui-ux-pro-max-cli` → `uipro init --ai <assistant> [--global]` |
| [Leonxlnx/taste-skill](https://github.com/Leonxlnx/taste-skill) | 121,176 | Gives coding agents taste: art direction + reference images + a browser screenshot check, targeting "figma.com / x.ai level" instead of generic pages. `skills/taste-skill/` ships start/deal scripts, photos, icons, effects, consistency, perf, screenshots, a fail **gate**, and copy linting. Install: `npx skills add https://github.com/Leonxlnx/taste-skill --skill "design-taste-frontend"`; Codex: `codex plugin marketplace add` + `codex plugin add`. Ships `.claude-plugin` + `.codex-plugin` metadata |
| [mengto/skills](https://github.com/mengto/skills) | 8,269 | Meng To's portable designer/builder playbooks for Codex, Claude, Cursor and other agents: `agent-skills/{ui, web-design, 3d, illustration, media, video-editing, workflow, game-development, game-combat, codex}`. Folder-based `SKILL.md` workflows with optional references, scripts, demos and assets — "portable by default", load a folder into context and it runs |
| [oil-oil/oil-ui](https://github.com/oil-oil/oil-ui) | 3,946 | Explore distinct design directions, compare side-by-side, refine against real screenshots |
| [plugin87/ux-ui-agent-skills](https://github.com/plugin87/ux-ui-agent-skills) | 3,225 | 26 skills: `design-tokens`, `design-component`, `design-code`, `design-review`, `a11y-audit`, `apply-aesthetic`, `data-dashboard`. DTCG tokens, WCAG 2.2 AA–AAA, 2,144 design systems, any-framework codegen, 52 gates. Install: `/plugin marketplace add plugin87/ux-ui-agent-skills` |
| [superdesigndev/superdesign-skill](https://github.com/superdesigndev/superdesign-skill) | 1,061 | "Stop shipping AI-slop UI" — tasteful frontend. `npx skills add superdesigndev/superdesign-skill` |
| [dominikmartn/hue](https://github.com/dominikmartn/hue) | 954 | Learns any brand, emits a complete design system; Claude Code + Codex |
| [joeseesun/qiaomu-design](https://github.com/joeseesun/qiaomu-design) | 695 | Opinionated anti-generic design advisor; "style fitting room"; 58 real-site design systems |
| [educlopez/ui-craft](https://github.com/educlopez/ui-craft) | 473 | Design-engineering system — craft-level UI quality |
| [madebymustafa/design-taste](https://github.com/madebymustafa/design-taste) | 232 | 24 skills, 10 genre identities, each with same-brief before/after proofs |
| [dembrandt/dembrandt-skills](https://github.com/dembrandt/dembrandt-skills) | 227 | Senior-level UX + design-system knowledge packaged for automatic application |
| [phazurlabs/sumi](https://github.com/phazurlabs/sumi) | 60 | UX/UI design intelligence — 43 skills |
| [Moddingflow/better-design](https://github.com/Moddingflow/better-design) | 53 | UI/UX + frontend design skill for Codex etc. |
| [DonkeyKing01/tasteful-ui-skill](https://github.com/DonkeyKing01/tasteful-ui-skill) | 26 | Taste-first: references → executable design docs → implementation grounded in project context |

### 1.2 Mobile / Android / Compose specific

| Repo | ★ | What it is |
|---|---|---|
| [new-silvermoon/awesome-android-agent-skills](https://github.com/new-silvermoon/awesome-android-agent-skills) | 1,008 | 17 Android skills: Compose UI, Navigation, Coil, **Accessibility**, Compose perf audit, architecture, ViewModel/state, offline-first, Gradle |
| [AThevon/genjutsu](https://github.com/AThevon/genjutsu) | 861 | Motion + micro-interactions + design systems for Web, **Compose / Compose Multiplatform**, SwiftUI. Proposes an interaction thesis you approve first. Caveat: `bunshin` is web-only; author has no recorded Android run |
| [aldefy/compose-skill](https://github.com/aldefy/compose-skill) | 606 | Jetpack Compose guidance with actual androidx source citations |
| [ceorkm/mobile-app-ui-design](https://github.com/ceorkm/mobile-app-ui-design) | 591 | Mobile UI/UX: 5-step process, industry conventions, emotional design, patterns, anti-patterns. `npx skills add ceorkm/mobile-app-ui-design` |
| [skydoves/compose-performance-skills](https://github.com/skydoves/compose-performance-skills) | 534 | Compose performance / recomposition skills (by the author of Landscapist/Orbital) |
| [Meet-Miyani/compose-skill](https://github.com/Meet-Miyani/compose-skill) | 307 | Compose + CMP: MVI, Koin, Navigation 3, Ktor, Room; benchmarked across 5 models / 120 agentic runs |
| [Drjacky/claude-android-ninja](https://github.com/Drjacky/claude-android-ninja) | 142 | Modular architecture, Nav3, Gradle conventions, dependency mgmt, testing |
| [Ludi-Herry/mobile-design-system-skill](https://github.com/Ludi-Herry/mobile-design-system-skill) | 58 | iOS HIG vs **Material 3**, 48dp touch targets, safe areas, soft keyboard, bottom sheets, i18n typography, anti-AI-slop minimalism |
| [Ludi-Herry/b-end-design-system-skill](https://github.com/Ludi-Herry/b-end-design-system-skill) | 124 | Same author, B2B/enterprise ("B端") design systems + component specs |
| [awesome-skills/mobile-app-design](https://github.com/awesome-skills/mobile-app-design) | 92 | Comprehensive mobile UI/UX skill, iOS-leaning |
| [mmiani/kotlin-kmp-claude-agent-skills](https://github.com/mmiani/kotlin-kmp-claude-agent-skills) | 95 | KMP-grounded in official Android/Kotlin docs |
| [felipechaux/kmp-compose-multiplatform-skill](https://github.com/felipechaux/kmp-compose-multiplatform-skill) | 83 | KMP + CMP: clean architecture, Koin, Ktor, Room, based on NowInAndroid |
| [Appllama/appllama-skills](https://github.com/Appllama/appllama-skills) | 5,655 | Turns top-grossing app patterns into native-quality mobile screens (builder, not just researcher) |

### 1.3 Design systems, tokens, colour

| Repo | ★ | What it is |
|---|---|---|
| [kwakseongjae/oh-my-design](https://github.com/kwakseongjae/oh-my-design) | 630 | One command installs 500+ quality-graded company `DESIGN.md` references. MIT, zero AI calls |
| [meodai/skill.color-expert](https://github.com/meodai/skill.color-expert) | 672 | Colour science: colour spaces, APCA + WCAG, palette generation, pigment mixing, colour theory |
| [arvindrk/extract-design-system](https://github.com/arvindrk/extract-design-system) | 295 | Scrape tokens (colour/type/spacing/radius/shadow) from any public site → JSON + CSS vars. Also a standalone CLI |
| [fatihaydost/brand-identity-skill](https://github.com/fatihaydost/brand-identity-skill) | 469 | Logo + type + palette as one system from one brief; delivers a brand-guidelines kit |
| [ancoleman/ai-design-components](https://github.com/ancoleman/ai-design-components) | 535 | UI/UX + backend component design skills |
| [arumwu/design-md-skill](https://github.com/arumwu/design-md-skill) | 53 | 74 real-world brand design systems (Claude, Linear, Stripe, Apple, Tesla, Spotify…) as a pick-and-build library |
| [originaleric/dig-ui-skill](https://github.com/originaleric/dig-ui-skill) | 230 | Prompt-as-code design system: catalogs, layouts, blocks, workflows, personal UI customisation |
| [vxcozy/jobs-ive-design-architect](https://github.com/vxcozy/jobs-ive-design-architect) | 6 | Steve Jobs / Jony Ive philosophy — audits every screen, delivers a phased design plan |

### 1.4 Aesthetics / taste libraries (vocabulary, not process)

| Repo | ★ | What it is |
|---|---|---|
| [bergside/awesome-design-skills](https://github.com/bergside/awesome-design-skills) | 3,788 | 67 `DESIGN.md`/`SKILL.md` aesthetic skills: Brutalism, Claymorphism, Glassmorphism, Neumorphism, Bento, Editorial, Riso, Retro, Vibrant… For Claude Design, Stitch, Codex, Cursor |
| [rohitg00/awesome-claude-design](https://github.com/rohitg00/awesome-claude-design) | 1,248 | DESIGN.md prompts by aesthetic family + remix recipes + video teardowns |
| [yzfly/awesome-design-html](https://github.com/yzfly/awesome-design-html) | 197 | 115 brand-themed HTML designs as a skill (93 web + 22 iOS); "do a Linear-style page" |
| [frankxai/awesome-motion-design-agent-skills](https://github.com/frankxai/awesome-motion-design-agent-skills) | 131 | GSAP, Motion, Remotion, Lottie, Rive motion skills + motion QA |

### 1.5 UX evaluation / critique

| Repo | ★ | What it is |
|---|---|---|
| [Ashutos1997/claude-design-auditor-skill](https://github.com/Ashutos1997/claude-design-auditor-skill) | 96 | Audits designs against 19 professional design rules |
| [uxuiprinciples/agent-skills](https://github.com/uxuiprinciples/agent-skills) | 35 | 5 SKILL.md files: evaluate interfaces, detect UX smells, audit AI interfaces, check flows |
| [Anionex/agent-vision-toolkit](https://github.com/Anionex/agent-vision-toolkit) | 1,269 | Vision toolkit for text-only models — image Q&A, long-screenshot OCR, frontend UI restoration |
| [erenthedeveloper0/form-and-force](https://github.com/erenthedeveloper0/form-and-force) | 5 | Creative direction, Awwwards-style UI, motion engineering, browser-based design audits |

### 1.6 Official — Anthropic

| Repo | ★ | Notes |
|---|---|---|
| [anthropics/skills](https://github.com/anthropics/skills) | — | Official. 19 skills in `skills/` (full listing via GitHub API, 2026-11-25). **Design-relevant:** `frontend-design`, `brand-guidelines`, `canvas-design`, `theme-factory`, `web-artifacts-builder`. **Documents:** `docx`, `pdf`, `pptx`, `xlsx`. **Creative:** `algorithmic-art`, `slack-gif-creator`. **Meta/tooling:** `skill-creator`, `mcp-builder`, `claude-api`, `webapp-testing`, `internal-comms`, `doc-coauthoring`, `academy-guide`, `discernment-nudge`. *Correction:* an earlier revision of this catalog listed only `docx/pdf/pptx/xlsx` and claimed no UI/UX skill — the GitHub page fetch was truncated; `frontend-design` exists |

Notes on the design-relevant ones:
- **`frontend-design`** — the official one to actually try for NOVA-quality work: production frontend patterns, distinct aesthetics, one-clean-approach output, no slop.
- **`theme-factory`** — generates complete visual themes (10 themes with fonts/colours as artefacts).
- **`brand-guidelines`** — applies Anthropic's own brand kit when asked.
- **`canvas-design`** — visual design with distinct aesthetics for PNG/PDF canvas artefacts.

### 1.7 Additions — 2026-11-29 inventory (verified from shallow clones)

These ten sources were requested for the catalog. Counts below are **unique skill names after
de-duplicating mirrored copies** (several repos ship the same skill into every agent directory).
Star counts are from the GitHub API on 2026-11-29.

| Repo | ★ | License | Unique skills | Canonical path | What it adds | Verdict |
|---|---:|---|---:|---|---|---|
| [pbakaus/impeccable](https://github.com/pbakaus/impeccable) | 118.6k | Apache-2.0 | 1 core skill (27 mirrored copies incl. tests) | `.agents/skills/impeccable/` | `polish` / `bolder` / `critique` / `audit` vocabulary; catches AI-slop before ship | **Best single-skill try** |
| [emilkowalski/skills](https://github.com/emilkowalski/skills) | 61.0k | MIT | 20 | `skills/*` | Motion & interaction craft: `animate`, `gestures`, `choreograph`, `review-animations`, `animation-performance`, `mobile-native`, Apple design | **Curated pick — motion** |
| [vercel-labs/agent-skills](https://github.com/vercel-labs/agent-skills) | 35.1k | **none** | 9 | `skills/*` | React/Next best practices, composition patterns, view transitions, Vercel deploy/optimize | Web-only for NOVA; **no license → reference only** |
| [ConardLi/garden-skills](https://github.com/ConardLi/garden-skills) | 16.0k | MIT | 6 | `skills/*` | `web-design-engineer`, `motion-showreel`, `web-video-presentation`, article, image-gen, KB retrieval | Reference — web/video |
| [elayadesign/ai-design-skills](https://github.com/elayadesign/ai-design-skills) | 16.9k | MIT | 2 | `skills/*` | `figma-designer`, `landing-page-design` | Reference — Figma/web |
| [jakubkrehel/skills](https://github.com/jakubkrehel/skills) | 13.0k | MIT | 16 | `skills/*` | `better-ui/layout/typography/colour/motion/accessibility`, `interface-review`, `state-machine` | **Curated pick — craft & a11y** |
| [ibelick/ui-skills](https://github.com/ibelick/ui-skills) | 11.5k | MIT | 12 | `skills/*` | `baseline-ui`, `component-canvas`, `improve-ui`, `fixing-accessibility`, `fixing-metadata`, `fixing-motion-performance`, `create-design-md` | **Curated pick — design engineering** |
| [MengTo/Skills](https://github.com/MengTo/Skills) | 8.6k | MIT | **231** | `agent-skills/{ui,web-design,3d,illustration,media,video-editing,workflow,game-development,game-combat,codex}` | Huge portable designer/builder playbook | **Catalogued, do not bulk-install** |
| [Owl-Listener/designer-skills](https://github.com/Owl-Listener/designer-skills) | 3.5k | MIT | **111** | `{design-research,ux-strategy,interaction-design,ui-design,design-systems,prototyping-testing,design-ops,designer-toolkit}/skills/*` | Full design discipline from research → systems → UI → delivery | **Reference library; install per discipline** |
| [codeswithroh/tastemaker](https://github.com/codeswithroh/tastemaker) | 637 | MIT | 2 | `skills/tastemaker/` | Reference-image-grounded taste profile, persistent per-developer | Reference — niche |

Already catalogued above: [anthropics/skills](https://github.com/anthropics/skills) (§1.6, 19 real
skills + template), [nextlevelbuilder/ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill)
(§1.1, 7 skills), [MengTo/Skills](https://github.com/MengTo/Skills) (§1.1).

**Inventory totals:** 10 newly-inventoried repos = **~438 unique skills**. This is a catalog, not an
install list — bulk-installing them would put hundreds of descriptions into every session and make
skill routing worse. Install only the named skill you need.

**Vetting notes**

- **Script density** (review before running anything): impeccable ~450 script files, MengTo ~322,
  ui-ux-pro-max ~188, vercel ~164, ibelick ~113, garden ~89, anthropics ~79, tastemaker ~33.
  jakubkrehel and emilkowalski ship **zero** scripts — prose-only and the lowest-risk picks.
- **No license file** on `anthropics/skills` and `vercel-labs/agent-skills`: usable as provided, but
  do not repackage/redistribute them inside NOVA.
- **Mirrored copies** are not extra skills: impeccable repeats one SKILL.md across 20 agent dirs;
  always take the canonical path in the table.
- The catalog's context-cost rule still applies (§0): six well-chosen skills beat sixty. The new
  catalogue entries do not change that default.

**Install one skill (ZCode global)**

```bash
# from the shallow clone
cp -r <repo>/<canonical-path>/<skill-name> /c/Users/AD/.agents/skills/<skill-name>
ln -s /c/Users/AD/.agents/skills/<skill-name> /c/Users/AD/.zcode/skills/<skill-name>
# restart/reload the client; discovery is cached per session
```

For NOVA specifically the highest-signal additions are `impeccable`, plus the motion subset from
`emilkowalski/skills` (`animate`, `gestures`, `choreograph`, `review-animations`,
`animation-performance`, `mobile-native`) and the craft/a11y subset from `jakubkrehel/skills`
(`better-ui`, `interface-review`, `better-accessibility`, `better-motion`).

### 1.8 UI component libraries from the linked video (2026-11-30)

These are the libraries named in the video. Stars/licences below come from the GitHub API on
2026-11-30; site-only curators have no repo row. **Every entry is React/web** (except the
`pick-ui-library` skill) — for NOVA's Jetpack Compose UI they are **pattern references only**, not
drop-in dependencies. No code was copied into the app.

| Resource | URL | Source repo (★ / licence) | What it is | NOVA relevance / verdict |
|---|---|---|---|---|
| shadcn/ui | https://ui.shadcn.com | `shadcn-ui/ui` (129.4k / MIT) | Copy-paste composable accessible components; you own the code | Reference for pill/card/sheet structure; Compose M3 already covers it |
| Base UI | https://base-ui.com | `mui/base-ui` (11.5k / MIT) | Unstyled accessible primitives from the Radix/Floating UI/MUI team | Reference for a11y-first primitives (focus, keyboard) |
| Radix | https://www.radix-ui.com | `radix-ui/primitives` (19.7k / MIT) | Accessible unstyled primitives + state machines | Reference for dialog/menu/switch semantics; map to Compose semantics |
| Sonner | https://sonner.emilkowal.ski | `emilkowalski/sonner` (13.3k / MIT) | Opinionated React toast component | Reference for NOVA's banners/toasts (already native `LinkGrabBanner` style) |
| Vaul | https://vaul.emilkowal.ski | `emilkowalski/vaul` (8.8k / MIT) | React drawer component | Reference for bottom-sheet drag/dismiss behaviour (`DownloadOptionsSheet`) |
| cmdk | https://cmdk.paco.me | `pacocoursey/cmdk` (13.3k / MIT) | Fast unstyled command menu | Reference for command/filter palette ideas (Settings search already exists) |
| NumberFlow | https://number-flow.barvian.me | `barvian/number-flow` (7.8k / MIT) | Animated number component (React/Vue/Svelte) | Reference for NOVA's byte/speed counters; respect reduced-motion |
| **pick-ui-library skill** | https://github.com/emilkowalski/skills | `emilkowalski/skills` (61.3k / MIT) | Skill that helps choose a UI library for a brief; path: `skills/pick-ui-library/SKILL.md` | **Catalogued skill** (already in §1.7's 20); install on demand if a web frontend is added |
| Beautiful UI | https://beautifului.dev | site-only | Curated visual UI reference gallery | Inspiration only; verify license per component before reuse |
| RareUI | https://rareui.in | site-only | Curated component/effect gallery | Inspiration only |
| Magic UI | https://magicui.design | `magicuidesign/magicui` (23.7k / MIT) | Copy-paste animated components/effects | Inspiration only; web animations ≠ Compose |
| Aceternity UI | https://ui.aceternity.com | site-only | Animated Tailwind components | Inspiration only |
| 21st.dev | https://21st.dev | `21st-dev/magic-mcp` (6.7k / ISC) | MCP for searching/generating React/Tailwind components from the editor | Optional MCP, web-only; not needed for this Android project |

**Decision:** catalogued as references, **not installed**, not added to `app/build.gradle.kts`.
The reusable ideas for NOVA are Radix/Base UI's accessibility contract, Vaul's sheet semantics,
Sonner's receipt-style feedback and NumberFlow's restrained number transitions — all already
covered natively by Compose M3 + `core/designsystem` + NOVA's reduced-motion token.

### 1.9 Second video — 14 links (2026-11-30)

Truncated URLs in the source list were resolved via the GitHub API: `awesome-...` →
`VoltAgent/awesome-design-md`, `blender-to...` → `cth9191/blender-to-web`. Stars/licences/SKILL.md
counts are from the GitHub API on 2026-11-30. Everything here is **web / React / 3D**; for NOVA's
Compose UI these are references, not dependencies.

| Source | URL | Repo (★ / licence / SKILL.md) | What it is | Verdict for NOVA |
|---|---|---|---|---|
| Master Claude Code | https://chaseai.io/plus | site (course) | Paid/plus course, not a skill or library | Reference only; no install |
| Chase AI website | https://www.chaseai.io | site | Author's site | Reference only |
| Impeccable | https://github.com/pbakaus/impeccable | 119.0k / Apache-2.0 / 1 core | Already in §1.7 — critique/audit/polish vocabulary | **Already catalogued** |
| Taste Skill | https://github.com/Leonxlnx/taste-skill | 123.1k / MIT | Already in §1.1 — art direction + browser check + fail gate | **Already catalogued** |
| Hallmark | https://github.com/Nutlope/hallmark | 63.0k / MIT / 1 | Anti-AI-slop design skill for Claude Code/Cursor/Codex | Reference; overlaps `impeccable`/`taste-skill` |
| /awwwards + /jury | https://github.com/juliobsz/skills | 1.5k / MIT / 2 | Builds award-calibre websites from one line + jury review | Reference; web-only |
| Site Clone | https://github.com/cth9191/site-clone | 170 / MIT / 5 | URL → teardown + verified near-pixel-identical rebuild with evidence tags | Useful method: evidence-tagged rebuild; web-only |
| React Bits | https://github.com/DavidHDev/react-bits | 53.0k / NOASSERTION | Large React/Next animated component library | Reference only; no licence clarity |
| Awesome DESIGN.md | https://github.com/VoltAgent/awesome-design-md | 129.8k / MIT | Brand DESIGN.md analysis files to drop into a project | Reference; could inform `core/designsystem` docs, not code |
| Oil Motion | https://github.com/oil-oil/oil-motion | 3.0k / MIT / 1 | Web scroll/mouse animation skill | Reference; NOVA already has reduced-motion gate |
| Animate | https://github.com/cth9191/animate | 2.4k / MIT / 1 | Procedural single-file canvas animation videos | Reference; not app UI |
| AnyMachine | https://github.com/apekshik/anymachine | 1.3k / MIT / 0 SKILL.md | Mechanical rigs from a generated mesh (hinges/legs/soft goods) | Out of scope for NOVA |
| Blender to Web | https://github.com/cth9191/blender-to-web | 113 / none / 1 | Blender → browser workflow + Three.js heroes | Web/3D only; no licence |
| Blueprint | https://github.com/Nyxera0x/blueprint | 209 / MIT / 1 | Sketch/floor-plan/references → generated 3D house | Out of scope for NOVA |

**Decision:** 12 new entries catalogued (Impeccable + Taste Skill were already present). No global
installs, no new Gradle deps. The only reusable ideas for NOVA are Hallmark/Taste Skill's
"one system, no slop" gate and Site Clone's evidence-tagged verification — both already encoded in
`nova-app-craft` and `docs/UI_UX_SKILLS_AUDIT_2026-11-25.md`.

---

## 2. App backend skills

### 2.1 Backend-as-a-service (the "app backend" shortcut)

| Repo | ★ | What it is |
|---|---|---|
| [supabase/agent-skills](https://github.com/supabase/agent-skills) | 3,131 | **Official Supabase.** Postgres, auth, RLS, edge functions, storage — teaching agents to use Supabase correctly |
| [mikehasa/golive-skill](https://github.com/mikehasa/golive-skill) | 1,611 | Takes an agent-built product live: hosting, database, domain, email, payments, on your own accounts. detect → plan → approve → apply → verify. Zero-dep Node CLI |
| [TencentCloudBase/CloudBase-AI-Toolkit](https://github.com/TencentCloudBase/CloudBase-AI-Toolkit) | 1,168 | Tencent CloudBase backend via plugin, skills and MCP: DB, auth, functions, storage, hosting |
| [OtterMind/Nubase](https://github.com/OtterMind/Nubase) | 623 | Open-source AI-native BaaS: memory, database, storage, auth; self-hostable |
| [PolarCoding85/convex-agent-skillz](https://github.com/PolarCoding85/convex-agent-skillz) | 16 | Convex: queries, mutations, AI agents, components, auth patterns |
| [fireact-dev/main](https://github.com/fireact-dev/main) | 561 | React + Firebase + Stripe SaaS framework with built-in Claude Code skills (auth, billing, teams, i18n) |
| [GipityAI/skills](https://github.com/GipityAI/skills) | 3 | Full-stack apps on Gipity: hosting, Postgres, serverless functions, auth, storage, realtime |
| [kumaran-is/claude-code-onboarding](https://github.com/kumaran-is/claude-code-onboarding) | 37 | Team kit preconfigured for Java 21/Spring WebFlux, Angular, Flutter, PostgreSQL, Firebase |

### 2.2 Backend engineering craft (language/DB level)

| Repo | ★ | What it is |
|---|---|---|
| [globalmpc/backendskills](https://github.com/globalmpc/backendskills) | 62 | Explicitly about backend code that passes the demo and breaks in production: **25/150 critical mistakes without it vs 2/150 with** |
| [waybarrios/opencode-power-pack](https://github.com/waybarrios/opencode-power-pack) | 558 | 55 rigorous skills: code review, security audit, feature dev, frontend design, MCP, ML |
| [reddygopalkrishna/developer-agent-skills](https://github.com/reddygopalkrishna/developer-agent-skills) | 11 | 61 plain-markdown skills: frontend, backend, databases, DevOps, security, AI engineering |
| [bovinphang/backend-craft](https://github.com/bovinphang/backend-craft) | 1 | Rust, Go, Java, Python, C/C++ — specialised skills + commands + best practices |
| [Dankosik/fastify-backend-skills](https://github.com/Dankosik/fastify-backend-skills) | 1 | Idiomatic TypeScript + Fastify |
| [Dankosik/java-backend-skills](https://github.com/Dankosik/java-backend-skills) | 0 | Idiomatic Java + Spring |
| [Dankosik/golang-backend-skills](https://github.com/Dankosik/golang-backend-skills) | 0 | Idiomatic Go |
| [matejformanek/postgres-claude](https://github.com/matejformanek/postgres-claude) | 2 | PostgreSQL internals: cited knowledge corpus, slash commands, task-shaped scenarios |
| [jonfdag-dot/postgres-claude-skills-generator](https://github.com/jonfdag-dot/postgres-claude-skills-generator) | 5 | Connects to your DB, generates re-exportable per-employee SKILL.md with verified queries |
| [robhowley/py-pit-skills](https://github.com/robhowley/py-pit-skills) | 5 | Opinionated Python API development |
| [GipityAI/skills](https://github.com/GipityAI/skills) | 3 | (also above) |
| [maxyeh0817/Forge](https://github.com/maxyeh0817/Forge) | 32 | Turns one Claude Code CLI into a dev team: PM, Architect, Frontend, Backend, QA, DevOps |
| [Dev-Toolbelt/dev-team-agents](https://github.com/Dev-Toolbelt/dev-team-agents) | 8 | Stack-agnostic multi-agent harness: planning, building, reviewing, documenting |
| [tshelianthus/product-dev-agents](https://github.com/tshelianthus/product-dev-agents) | 0 | Contract-driven orchestration across PM, data, backend, frontend, QA |

### 2.3 Note for this project

Nova Downloader's "backend" is on-device: Room, DataStore, WorkManager, Media3, the sniffer engine.
Server-backend skills above are mostly irrelevant **except** `backendskills` (production-failure
patterns are portable) and `supabase/agent-skills` if a sync/account feature ever lands. Your real
backend-equivalent skills are `aldefy/compose-skill`, `skydoves/compose-performance-skills`, and
`Drjacky/claude-android-ninja`.

---

## 3. Researcher skills

### 3.1 General deep research

| Repo | ★ | What it is |
|---|---|---|
| [mvanhorn/last30days-skill](https://github.com/mvanhorn/last30days-skill) | 73,798 | Researches any topic across Reddit, X, YouTube, HN, Polymarket and the web, then synthesises a grounded summary. Recency-focused |
| [alirezarezvani/claude-skills](https://github.com/alirezarezvani/claude-skills) | 30,400 | 410 skills + 120 agents across engineering, marketing, product, compliance, research, finance |
| [wanshuiyin/Auto-claude-code-research-in-sleep](https://github.com/wanshuiyin/Auto-claude-code-research-in-sleep) | 19,701 | ARIS: markdown-only autonomous ML research — cross-model review loops, idea discovery, experiment automation. No framework, no lock-in |
| [Orchestra-Research/AI-Research-SKILLs](https://github.com/Orchestra-Research/AI-Research-SKILLs) | 14,789 | Library of AI research + engineering skills; packages skills so the agent becomes a research agent |
| [Weizhena/Deep-Research-skills](https://github.com/Weizhena/Deep-Research-skills) | 2,602 | Structured deep research with **human-in-the-loop** control (Claude Code / OpenCode / Codex) |
| [199-biotechnologies/claude-deep-research-skill](https://github.com/199-biotechnologies/claude-deep-research-skill) | 1,230 | Enterprise deep research: 8-phase pipeline, source-credibility scoring, automated validation; claims to outperform OpenAI/Gemini/Claude Desktop on quality + verification |
| [Leonxlnx/unlazy](https://github.com/Leonxlnx/unlazy) | 4,461 | Anti-laziness: "Depth Tree" splits a task N layers deep, each leaf gets the full time budget. Grounded in 2025–26 research on model laziness / underthinking |
| [staruhub/ClaudeSkills](https://github.com/staruhub/ClaudeSkills) | 741 | 13 curated skills: research, product decisions, decks, publishing, audits |
| [affaan-m/ECC](https://github.com/affaan-m/ECC) | 309,869 | Agent harness performance system: skills, instincts, memory, security, research-first development. (Star count far outside the norm — verify before trusting) |

### 3.2 Web / search-grounded research

| Repo | ★ | What it is |
|---|---|---|
| [mixelpixx/Nimrod](https://github.com/mixelpixx/Nimrod) | 263 | Quality-scored Google search + clean extraction + deep research over MCP; hosted connector + desktop toolkit |
| [youdotcom-oss/agent-skills](https://github.com/youdotcom-oss/agent-skills) | 108 | You.com search, content extraction, research, finance, integration discovery |
| [kunal12203/webify-mcp](https://github.com/kunal12203/webify-mcp) | 84 | Adaptive web research MCP skill; `pip install webify-mcp` |
| [h4444433333/net-deep-research](https://github.com/h4444433333/net-deep-research) | 71 | Live web research, source-reputation checks, safer URL fetches, structured evidence feedback |
| [lainXXX/multi-ai-chat-skill](https://github.com/lainXXX/multi-ai-chat-skill) | 37 | Consults 6 top web AIs in parallel, cross-validates, emits a decision doc. No API keys |
| [SeoToolkit/web-analytics-agent-skill](https://github.com/SeoToolkit/web-analytics-agent-skill) | 50 | GSC/GA4/Bing APIs: SEO automation, traffic diagnosis, keyword research |

### 3.3 Social / market / academic

| Repo | ★ | What it is |
|---|---|---|
| [ScrapeCreators/social-media-research-skills](https://github.com/ScrapeCreators/social-media-research-skills) | 7,747 | Outlier posts, comment mining, competitor teardowns, ad libraries, trends across TikTok, IG, YouTube, Reddit, X, LinkedIn |
| [Jakeschincariol/instagram-agent-skill](https://github.com/Jakeschincariol/instagram-agent-skill) | 8,792 | 13 skills that run an IG account: Reels off 26 scored hook formulas, viral research, caption linter, humaniser |
| [rohunvora/x-research-skill](https://github.com/rohunvora/x-research-skill) | 1,251 | X/Twitter: agentic search, thread following, deep dives, sourced briefings |
| [lingzhi227/agent-research-skills](https://github.com/lingzhi227/agent-research-skills) | 477 | Systematic academic literature review |
| [zsyggg/paper-craft-skills](https://github.com/zsyggg/paper-craft-skills) | 1,536 | Academic paper deep analysis, comics, summaries |
| [917Dhj/DeepPaperNote](https://github.com/917Dhj/DeepPaperNote) | 1,431 | Dense paper → Obsidian note read the way its field reads it, linked to the vault |
| [liangdabiao/Claude-Code-Deep-Research-main](https://github.com/liangdabiao/Claude-Code-Deep-Research-main) | 290 | Step-by-step deep-research implementation walkthrough + simplified skill variant |

---

## 4. Auditor skills

### 4.1 Security / code audit

| Repo | ★ | What it is |
|---|---|---|
| [cdmx-in/security-review](https://github.com/cdmx-in/security-review) | 31 | Runs **real scanners** (Semgrep, gitleaks, TruffleHog, Trivy, osv-scanner, ZAP), verifies every finding against source, tags to **OWASP Top 10 2025**. Also checks Supabase/Firebase RLS |
| [califio/skills](https://github.com/califio/skills) | 87 | Security research + code auditing plugins/skills |
| [sssmmmwww/wxmini-security-audit](https://github.com/sssmmmwww/wxmini-security-audit) | 426 | Runtime mini-program audit: 7 collaborating agents, sensitive-info / API / crypto / vuln dimensions; scripts for coverage, LLM for accuracy |
| [AlexZio00/sovereign-skills](https://github.com/AlexZio00/sovereign-skills) | 159 | 22 skills: code review, security, governance, ops, quality audits — eval-leakage, doc-drift, single-source-of-truth, skill-routing |
| [dagoSte/squadra](https://github.com/dagoSte/squadra) | 979 | Multi-window coordination with source-bound proofs, independent review, verified security audits, local dashboard |
| [aiskillstore/marketplace](https://github.com/aiskillstore/marketplace) | 497 | Marketplace of **security-audited**, quality-verified skills (useful as a safer source) |
| [HelpCode-ai/anythingmcp](https://github.com/HelpCode-ai/anythingmcp) | 835 | Enterprise MCP gateway with SSO/RBAC and **audit log** + governance |

### 4.2 Code quality / architecture review

| Repo | ★ | What it is |
|---|---|---|
| [hyhmrright/brooks-lint](https://github.com/hyhmrright/brooks-lint) | 1,589 | Six skills for architecture, technical debt, tests and remediation; portable to Codex/Cursor/Copilot |
| [backnotprop/plannotator](https://github.com/backnotprop/plannotator) | 14,797 | Stay in the loop: shape, decide, plan, annotate, **review code**, share with team, send feedback to agents |
| [waybarrios/opencode-power-pack](https://github.com/waybarrios/opencode-power-pack) | 558 | (also backend) code review + security audit among 55 skills |
| [martinholovsky/SOTA-skills](https://github.com/martinholovsky/SOTA-skills) | 29 | 40+ engineering best-practice skills with **BUILD + AUDIT modes**; measured coverage 59% → 98% vs unguided model |
| [Wunderlandmedia/launchworthy](https://github.com/Wunderlandmedia/launchworthy) | 95 | Audits AI-built apps across 5 domains, returns a scored punchlist with copy-paste fixes |
| [gentleman-programming/gentle-ai](https://github.com/Gentleman-Programming/gentle-ai) | 9,523 | Configures your agents with curated skills, personas, bounded review (not an audit skill per se, but review-capable) |

### 4.3 UI / accessibility / design audit

| Repo | ★ | What it is |
|---|---|---|
| [Community-Access/accessibility-agents](https://github.com/Community-Access/accessibility-agents) | 456 | WCAG 2.2 AA review + an **edit gate** + accessibility scanners for Claude Code, Copilot, Gemini CLI, Codex |
| [plugin87/ux-ui-agent-skills](https://github.com/plugin87/ux-ui-agent-skills) | 3,225 | (also design) `a11y-audit` + `design-review` + 52 build-failing gates |
| [Ashutos1997/claude-design-auditor-skill](https://github.com/Ashutos1997/claude-design-auditor-skill) | 96 | 19 professional design rules as an audit |
| [albertomf1979/wcag-accessibility-agent](https://github.com/albertomf1979/wcag-accessibility-agent) | 6 | WCAG 2.1 audit + fix, installable skill + CLI with PDF/DOCX export |
| [uxuiprinciples/agent-skills](https://github.com/uxuiprinciples/agent-skills) | 35 | Detect UX smells, audit AI interfaces, check flows |

### 4.4 Performance / SEO / content audit

| Repo | ★ | What it is |
|---|---|---|
| [conorbronsdon/avoid-ai-writing](https://github.com/conorbronsdon/avoid-ai-writing) | 6,212 | Audits and rewrites text to remove AI-writing patterns |
| [JeffLi1993/seo-audit-skill](https://github.com/JeffLi1993/seo-audit-skill) | 791 | Beginner SEO audits + advanced technical SEO reports for any page |
| [nexscope-ai/Amazon-Skills](https://github.com/nexscope-ai/Amazon-Skills) | 895 | Listing audit, keyword research, competitor analysis |
| [brunnocarpena/performance-audit-skill](https://github.com/brunnocarpena/performance-audit-skill) | 1 | PageSpeed/Lighthouse/Core Web Vitals; preserves layout, tracking, UTMs |
| [HenryYannis/lighthouse-performance-skills](https://github.com/HenryYannis/lighthouse-performance-skills) | 1 | Push Lighthouse scores to 95+ |
| [mauricio2093/lighthouse-audit-skill](https://github.com/mauricio2093/lighthouse-audit-skill) | 0 | Lighthouse perf/a11y/SEO/best-practices → structured report |
| [kgelster/ecom-cwv-audit](https://github.com/kgelster/ecom-cwv-audit) | 2 | CrUX-first Core Web Vitals triage for Shopify |
| [nicholasxdavis/playhouse-audit-skill](https://github.com/nicholasxdavis/playhouse-audit-skill) | 1 | Lighthouse + compression + copy for ship-ready web audits |
| [billylui/wordpress-performance-skills](https://github.com/billylui/wordpress-performance-skills) | 2 | WordPress/Core Web Vitals |

### 4.5 Domain audit (contract / brand / compliance)

| Repo | ★ | What it is |
|---|---|---|
| [zubair-trabzada/ai-legal-claude](https://github.com/zubair-trabzada/ai-legal-claude) | 1,860 | Contract review, risk analysis, NDA generation, compliance auditing; 14 skills, 5 parallel agents |
| [arnabbagxd/Brand-building-skills](https://github.com/arnabbagxd/Brand-building-skills) | 914 | Strategy, naming, identity, voice, positioning, messaging, **auditing**, launch |

---

## 5. Install mechanics

### ZCode (this machine)

Global, available in every project:

```
C:\Users\AD\.zcode\skills\<skill-name>\SKILL.md      (plus references/, scripts/)
C:\Users\AD\.agents\skills\<skill-name>\SKILL.md
```

Project-scoped: `.zcode/skills/` or `.agents/skills/` inside the repo (trusted on open).

Restart the client or reload skills after adding a folder — skill discovery is cached per session.

### Claude Code / generic

```bash
npx skills add <owner>/<repo>        # most repos document this
# or copy the folder to ~/.claude/skills/<name>/
```

### Plugin-marketplace style

```
/plugin marketplace add plugin87/ux-ui-agent-skills
/plugin install ux-ui-agent-skills@ux-ui-agent-skills
```

### Package-manager style

```bash
npm i -g ui-ux-pro-max-cli && uipro init --ai claude --global
npx ux-ui-agent-skills@3.1.1 init
pip install webify-mcp
```

---

## 6. Vetting checklist before installing

1. `SKILL.md` readable end-to-end in under ~5 minutes? If not, the agent won't follow it reliably either.
2. Any `scripts/*.sh`, `*.py`, `*.js` — do they `curl | bash`, read `~/.ssh`, `~/.aws`, or POST your code anywhere?
3. Does it demand network/browser/credential access it doesn't need for its job?
4. Does it have gates that fail (good — `plugin87`, `cdmx-in`, `Community-Access`) or just prose advice (weaker)?
5. Star count vs. age vs. commit history — several entries above are days old with six-figure stars, which is a signal to inspect, not a reason to install.
6. Does it conflict with `AGENTS.md` / `CLAUDE.md` conventions already in this repo? Load order matters; two design skills with different token naming will fight.

---

## 7. Recommended stack for this repo

| Slot | Pick | Reason |
|---|---|---|
| Design direction | `nextlevelbuilder/ui-ux-pro-max-skill` | Compose stack profile + style/colour/type guidance |
| Design review / polish | `pbakaus/impeccable` | One skill; `critique`/`audit`/`polish` vocabulary, anti-AI-slop |
| Motion | `emilkowalski/skills` (subset) | `animate`, `gestures`, `choreograph`, `review-animations`, `mobile-native` — concepts port to Compose |
| Craft / a11y | `jakubkrehel/skills` (subset) | `better-ui`, `interface-review`, `better-accessibility`, `better-motion`; zero scripts |
| Design engineering | `ibelick/ui-skills` (subset) | `improve-ui`, `fixing-accessibility`, `component-canvas` |
| Design enforcement | `plugin87/ux-ui-agent-skills` | Tokens + WCAG + build-failing gates over `core/designsystem` |
| Mobile rules | `ceorkm/mobile-app-ui-design` | Already referenced by `docs/MOBILE_APP_UI_DESIGN_REVIEW.md` (commit `915d4ae`) |
| Compose ground truth | `aldefy/compose-skill` | androidx source citations beat vibes |
| Perf | `skydoves/compose-performance-skills` | Complements `docs/PERFORMANCE_STABILITY_AUDIT.md` |
| Audit | `cdmx-in/security-review` | Real scanners, source-verified, OWASP-tagged |
| Research | `199-biotechnologies/claude-deep-research-skill` | 8-phase + credibility scoring; use for competitor/engine research like `SNAPTUBE_*` docs |
| Backend | *(none yet)* | On-device only; revisit if sync/accounts land |

Deliberately excluded: 400-skill megapacks (`alirezarezvani/claude-skills`, `borghei/Claude-Skills`) —
the per-session context cost outweighs the hit rate, and `plugin87` already covers the design slice.
