# **NOVA — Android Video Downloader Development Blueprint**

> **Palette note (2026-12-05):** The orange/white values in this planning document
> are the original baseline. The shipped app uses Graphite + Lime, dark by default;
> see [design/DESIGN.md](design/DESIGN.md). Architecture and engine decisions here
> still apply.

**Goal:** Ek production-quality Android app build karna jisme SnapTube-style browsing aur media detection ho, lekin UI Swiggy-inspired minimal Material 3 ho.

Recommended stack: **Kotlin, Jetpack Compose, Android WebView, yt-dlp integration, OkHttp, Media3, Room, DataStore aur Hilt**.

Development ko feature-based modules mein divide karenge, taaki browser, extraction aur download engine independently test aur maintain ho saken.

## **1. Final product scope**

| Module               | Core responsibility                         | Priority |
| -------------------- | ------------------------------------------- | -------- |
| Browser              | Tabs, URL navigation, history, private mode | P0       |
| Media detection      | HTML5 video, direct URLs, supported streams | P0       |
| Download engine      | Queue, progress, pause/resume, retries      | P0       |
| Background execution | Foreground service, notifications, recovery | P0       |
| Download options     | Format, resolution, file size               | P0       |
| Library              | Offline files, search, file actions         | P0       |
| Settings             | Network, storage, concurrency, permissions  | P0       |
| Video player         | Local playback, seek, fullscreen            | P1       |
| Advanced extraction  | yt-dlp, HLS, DASH, FFmpeg                   | P1       |
| Privacy              | Incognito, cookie controls, data clearing   | P1       |

**Release strategy:** Pehle direct MP4 downloader ko end-to-end working banao. Uske baad yt-dlp, HLS/DASH aur advanced media extraction add karo. Isse debugging ka scope manageable rahega.

## **2. Architecture**

**Presentation Layer**

Jetpack Compose · Navigation · ViewModels · StateFlow

**Domain Layer**

Use cases · Repository interfaces · Business rules

Browser

WebView · Tabs · Cookies

Extractor

Direct · yt-dlp · HLS/DASH

Download engine

Queue · HTTP · Resume

Player

Media3 · Local playback

**Persistence & Android Platform**

Room · DataStore · SAF · Foreground Service · Notifications

Use **MVVM + Clean Architecture (pragmatic)**. Har small class ke liye unnecessary abstractions mat banana. Download engine aur extractor ke interfaces clear rakho, kyunki future mein inka implementation change hoga.

### **Suggested project structure**

```
nova/
├── app/
│   ├── MainActivity.kt
│   ├── NovaApplication.kt
│   └── navigation/
├── core/
│   ├── common/
│   ├── designsystem/
│   ├── database/
│   ├── datastore/
│   ├── network/
│   └── model/
├── feature/
│   ├── browser/
│   ├── detection/
│   ├── download/
│   ├── library/
│   ├── player/
│   ├── settings/
│   └── onboarding/
├── engine/
│   ├── extraction/
│   │   ├── MediaExtractor.kt
│   │   ├── DirectMediaExtractor.kt
│   │   ├── YtDlpExtractor.kt
│   │   └── ExtractorRegistry.kt
│   ├── downloader/
│   │   ├── DownloadCoordinator.kt
│   │   ├── HttpDownloadWorker.kt
│   │   ├── DownloadScheduler.kt
│   │   └── ResumeValidator.kt
│   └── streaming/
│       ├── HlsHandler.kt
│       └── DashHandler.kt
└── benchmark/
```

For the first milestone, these can be Gradle modules or packages within fewer modules. Split into additional Gradle modules only when the codebase justifies it.

## **3. Design system specification**

NOVA ka UI approved orange/white design follow karega. Browser-first navigation recommended hai.

Primary

Surface

Background

Text

Secondary

Accent surface

| Element            | Specification                               |
| ------------------ | ------------------------------------------- |
| UI framework       | Jetpack Compose + Material 3                |
| Font               | Inter, with Android fallback                |
| Spacing            | 4dp grid; primary screen margin 20dp        |
| Cards              | 16–20dp corner radius                       |
| Search/address bar | 52–56dp height                              |
| Download FAB       | 48dp circle, icon-only                      |
| Bottom navigation  | 3 destinations: Browser, Downloads, Library |
| Touch targets      | Minimum 48 × 48dp                           |
| Download sheet     | Modal bottom sheet, draggable               |
| Themes             | Light first, dark and dynamic color later   |

The Home shortcuts should appear on the Browser's new-tab page rather than taking a fourth bottom navigation destination.

### **Navigation flow**

\#chatgpt-mermaid-\_r_r3\_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-\_r_r3\_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_r3\_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_r3\_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-\_r_r3\_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-\_r_r3\_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-\_r_r3\_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-\_r_r3\_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-\_r_r3\_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-\_r_r3\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_r3\_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_r3\_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-\_r_r3\_ p{margin:0;}#chatgpt-mermaid-\_r_r3\_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ .cluster-label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ .cluster-label span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ .cluster-label span p{background-color:transparent;}#chatgpt-mermaid-\_r_r3\_ .label text,#chatgpt-mermaid-\_r_r3\_ span{fill:rgb(237, 237, 237);color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ .node rect,#chatgpt-mermaid-\_r_r3\_ .node circle,#chatgpt-mermaid-\_r_r3\_ .node ellipse,#chatgpt-mermaid-\_r_r3\_ .node polygon,#chatgpt-mermaid-\_r_r3\_ .node path{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ .rough-node .label text,#chatgpt-mermaid-\_r_r3\_ .node .label text,#chatgpt-mermaid-\_r_r3\_ .image-shape .label,#chatgpt-mermaid-\_r_r3\_ .icon-shape .label{text-anchor:middle;}#chatgpt-mermaid-\_r_r3\_ .node .katex path{fill:#000;stroke:#000;stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ .rough-node .label,#chatgpt-mermaid-\_r_r3\_ .node .label,#chatgpt-mermaid-\_r_r3\_ .image-shape .label,#chatgpt-mermaid-\_r_r3\_ .icon-shape .label{text-align:center;}#chatgpt-mermaid-\_r_r3\_ .node.clickable{cursor:pointer;}#chatgpt-mermaid-\_r_r3\_ .root .anchor path{fill:rgb(175, 175, 175)!important;stroke-width:0;stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_r3\_ .arrowheadPath{fill:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_r3\_ .edgePath .path{stroke:rgb(175, 175, 175);stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ .flowchart-link{stroke:rgb(175, 175, 175);fill:none;}#chatgpt-mermaid-\_r_r3\_ .edgeLabel{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_r3\_ .edgeLabel p{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_r3\_ .edgeLabel rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_r3\_ .labelBkg{background-color:rgba(0, 0, 0, 0.5);}#chatgpt-mermaid-\_r_r3\_ .cluster rect{fill:rgb(48, 48, 48);stroke:rgba(255, 255, 255, 0.15);stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ .cluster text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ .cluster span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ div.mermaidTooltip{position:absolute;text-align:center;max-width:200px;padding:2px;font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:12px;background:rgb(48, 48, 48);border:1px solid rgba(255, 255, 255, 0.15);border-radius:2px;pointer-events:none;z-index:100;}#chatgpt-mermaid-\_r_r3\_ .flowchartTitleText{text-anchor:middle;font-size:18px;fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_r3\_ rect.text{fill:none;stroke-width:0;}#chatgpt-mermaid-\_r_r3\_ .icon-shape,#chatgpt-mermaid-\_r_r3\_ .image-shape{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_r3\_ .icon-shape p,#chatgpt-mermaid-\_r_r3\_ .image-shape p{background-color:rgb(0, 0, 0);padding:2px;}#chatgpt-mermaid-\_r_r3\_ .icon-shape .label rect,#chatgpt-mermaid-\_r_r3\_ .image-shape .label rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_r3\_ .label-icon{display:inline-block;height:1em;overflow:visible;vertical-align:-0.125em;}#chatgpt-mermaid-\_r_r3\_ .node .label-icon path{fill:currentColor;stroke:revert;stroke-width:revert;}#chatgpt-mermaid-\_r_r3\_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].node rect,#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].cluster rect,#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-\_r_r3\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-\_r_r3\_-gradient);stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-\_r_r3\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-\_r_r3\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_r3\_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-\_r_r3\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_r3\_ .node text{font-size:14px;font-weight:600;letter-spacing:normal;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_r3\_ .edgeLabels text{font-size:13px;font-weight:600;letter-spacing:-0.08px;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_r3\_ .node tspan[font-weight="normal"],#chatgpt-mermaid-\_r_r3\_ .edgeLabels tspan[font-weight="normal"]{font-weight:600;}#chatgpt-mermaid-\_r_r3\_ .edgeLabel .label rect{opacity:1;rx:13px;ry:13px;fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ .node rect,#chatgpt-mermaid-\_r_r3\_ .node circle,#chatgpt-mermaid-\_r_r3\_ .node ellipse,#chatgpt-mermaid-\_r_r3\_ .node polygon,#chatgpt-mermaid-\_r_r3\_ .node path{fill:rgb(0, 40, 77);stroke:rgba(255, 255, 255, 0.1);stroke-width:1px;}#chatgpt-mermaid-\_r_r3\_ .node rect{rx:16px;ry:16px;}#chatgpt-mermaid-\_r_r3\_ .mermaid-decision .label-container{fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-dasharray:2,2;}#chatgpt-mermaid-\_r_r3\_ .edgePaths .flowchart-link{stroke:rgb(175, 175, 175);stroke-width:1px;stroke-linecap:round;stroke-linejoin:round;}#chatgpt-mermaid-\_r_r3\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_r3\_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}Launch NOVABrowser / New tabOpen websiteMedia detected?Show circular download FABMedia options sheetChoose format and qualityCreate download taskDownloads screenDownload resultOffline libraryResume or retryMedia3 playerYesNoCompletedPaused or failed

## **4. Browser implementation**

Use Android `WebView` for the first version.

Browser functionality should include address/search input, back/forward, reload, new tabs, tab switching, site permissions, fullscreen video, share page and download detection.

The browser must not assume that every observed media request is downloadable.

**Media detection strategy:**

1. Observe HTML5 `<video>` elements and their `src` or `source` URLs.
2. Handle `WebView.setDownloadListener` for conventional downloads.
3. Observe supported media responses and manifests where feasible.
4. Send candidate URLs to an extractor registry.
5. Validate candidates and deduplicate them before showing the FAB.
6. Display available formats only after metadata extraction succeeds.

Avoid treating arbitrary JavaScript network traffic as safe download URLs. Validate schemes, origins and redirects. JavaScript bridges should be tightly scoped and should never expose unrestricted native functionality to untrusted websites.

The FAB should appear only when valid media candidates exist. It stays above the browser toolbar and system gesture inset, without covering essential page controls.

## **5. Download engine — the most important module**

The engine must operate independently of the browser UI.

### **Download state machine**

\#chatgpt-mermaid-\_r_ra\_{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;fill:rgb(237, 237, 237);}@keyframes edge-animation-frame{from{stroke-dashoffset:0;}}@keyframes dash{to{stroke-dashoffset:0;}}#chatgpt-mermaid-\_r_ra\_ .edge-animation-slow{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 50s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_ra\_ .edge-animation-fast{stroke-dasharray:9,5!important;stroke-dashoffset:900;animation:dash 20s linear infinite;stroke-linecap:round;}#chatgpt-mermaid-\_r_ra\_ .error-icon{fill:rgb(48, 48, 48);}#chatgpt-mermaid-\_r_ra\_ .error-text{fill:rgb(237, 237, 237);stroke:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ .edge-thickness-normal{stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ .edge-thickness-thick{stroke-width:3.5px;}#chatgpt-mermaid-\_r_ra\_ .edge-pattern-solid{stroke-dasharray:0;}#chatgpt-mermaid-\_r_ra\_ .edge-thickness-invisible{stroke-width:0;fill:none;}#chatgpt-mermaid-\_r_ra\_ .edge-pattern-dashed{stroke-dasharray:3;}#chatgpt-mermaid-\_r_ra\_ .edge-pattern-dotted{stroke-dasharray:2;}#chatgpt-mermaid-\_r_ra\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_ra\_ .marker.cross{stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_ra\_ svg{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:16px;}#chatgpt-mermaid-\_r_ra\_ p{margin:0;}#chatgpt-mermaid-\_r_ra\_ .label{font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ .cluster-label text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ .cluster-label span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ .cluster-label span p{background-color:transparent;}#chatgpt-mermaid-\_r_ra\_ .label text,#chatgpt-mermaid-\_r_ra\_ span{fill:rgb(237, 237, 237);color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ .node rect,#chatgpt-mermaid-\_r_ra\_ .node circle,#chatgpt-mermaid-\_r_ra\_ .node ellipse,#chatgpt-mermaid-\_r_ra\_ .node polygon,#chatgpt-mermaid-\_r_ra\_ .node path{fill:rgb(9, 23, 44);stroke:rgb(31, 78, 148);stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ .rough-node .label text,#chatgpt-mermaid-\_r_ra\_ .node .label text,#chatgpt-mermaid-\_r_ra\_ .image-shape .label,#chatgpt-mermaid-\_r_ra\_ .icon-shape .label{text-anchor:middle;}#chatgpt-mermaid-\_r_ra\_ .node .katex path{fill:#000;stroke:#000;stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ .rough-node .label,#chatgpt-mermaid-\_r_ra\_ .node .label,#chatgpt-mermaid-\_r_ra\_ .image-shape .label,#chatgpt-mermaid-\_r_ra\_ .icon-shape .label{text-align:center;}#chatgpt-mermaid-\_r_ra\_ .node.clickable{cursor:pointer;}#chatgpt-mermaid-\_r_ra\_ .root .anchor path{fill:rgb(175, 175, 175)!important;stroke-width:0;stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_ra\_ .arrowheadPath{fill:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_ra\_ .edgePath .path{stroke:rgb(175, 175, 175);stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ .flowchart-link{stroke:rgb(175, 175, 175);fill:none;}#chatgpt-mermaid-\_r_ra\_ .edgeLabel{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_ra\_ .edgeLabel p{background-color:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_ra\_ .edgeLabel rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_ra\_ .labelBkg{background-color:rgba(0, 0, 0, 0.5);}#chatgpt-mermaid-\_r_ra\_ .cluster rect{fill:rgb(48, 48, 48);stroke:rgba(255, 255, 255, 0.15);stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ .cluster text{fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ .cluster span{color:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ div.mermaidTooltip{position:absolute;text-align:center;max-width:200px;padding:2px;font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";font-size:12px;background:rgb(48, 48, 48);border:1px solid rgba(255, 255, 255, 0.15);border-radius:2px;pointer-events:none;z-index:100;}#chatgpt-mermaid-\_r_ra\_ .flowchartTitleText{text-anchor:middle;font-size:18px;fill:rgb(237, 237, 237);}#chatgpt-mermaid-\_r_ra\_ rect.text{fill:none;stroke-width:0;}#chatgpt-mermaid-\_r_ra\_ .icon-shape,#chatgpt-mermaid-\_r_ra\_ .image-shape{background-color:rgb(0, 0, 0);text-align:center;}#chatgpt-mermaid-\_r_ra\_ .icon-shape p,#chatgpt-mermaid-\_r_ra\_ .image-shape p{background-color:rgb(0, 0, 0);padding:2px;}#chatgpt-mermaid-\_r_ra\_ .icon-shape .label rect,#chatgpt-mermaid-\_r_ra\_ .image-shape .label rect{opacity:0.5;background-color:rgb(0, 0, 0);fill:rgb(0, 0, 0);}#chatgpt-mermaid-\_r_ra\_ .label-icon{display:inline-block;height:1em;overflow:visible;vertical-align:-0.125em;}#chatgpt-mermaid-\_r_ra\_ .node .label-icon path{fill:currentColor;stroke:revert;stroke-width:revert;}#chatgpt-mermaid-\_r_ra\_ .node .neo-node{stroke:rgb(31, 78, 148);}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].node rect,#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].cluster rect,#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].node polygon{stroke:url(#chatgpt-mermaid-\_r_ra\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].swimlane.cluster rect{filter:none;}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].node path{stroke:url(#chatgpt-mermaid-\_r_ra\_-gradient);stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].node .outer-path{filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].node .neo-line path{stroke:rgb(31, 78, 148);filter:none;}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].node circle{stroke:url(#chatgpt-mermaid-\_r_ra\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].node circle .state-start{fill:#000000;}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].icon-shape .icon{fill:url(#chatgpt-mermaid-\_r_ra\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_ra\_ [data-look="neo"].icon-shape .icon-neo path{stroke:url(#chatgpt-mermaid-\_r_ra\_-gradient);filter:drop-shadow( 1px 2px 2px rgba(185,185,185,1));}#chatgpt-mermaid-\_r_ra\_ .node text{font-size:14px;font-weight:600;letter-spacing:normal;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_ra\_ .edgeLabels text{font-size:13px;font-weight:600;letter-spacing:-0.08px;fill:rgb(153, 206, 255);}#chatgpt-mermaid-\_r_ra\_ .node tspan[font-weight="normal"],#chatgpt-mermaid-\_r_ra\_ .edgeLabels tspan[font-weight="normal"]{font-weight:600;}#chatgpt-mermaid-\_r_ra\_ .edgeLabel .label rect{opacity:1;rx:13px;ry:13px;fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ .node rect,#chatgpt-mermaid-\_r_ra\_ .node circle,#chatgpt-mermaid-\_r_ra\_ .node ellipse,#chatgpt-mermaid-\_r_ra\_ .node polygon,#chatgpt-mermaid-\_r_ra\_ .node path{fill:rgb(0, 40, 77);stroke:rgba(255, 255, 255, 0.1);stroke-width:1px;}#chatgpt-mermaid-\_r_ra\_ .node rect{rx:16px;ry:16px;}#chatgpt-mermaid-\_r_ra\_ .mermaid-decision .label-container{fill:rgb(0, 14, 26);stroke:rgb(26, 62, 95);stroke-dasharray:2,2;}#chatgpt-mermaid-\_r_ra\_ .edgePaths .flowchart-link{stroke:rgb(175, 175, 175);stroke-width:1px;stroke-linecap:round;stroke-linejoin:round;}#chatgpt-mermaid-\_r_ra\_ .marker{fill:rgb(175, 175, 175);stroke:rgb(175, 175, 175);}#chatgpt-mermaid-\_r_ra\_ :root{--mermaid-font-family:-apple-system-body,ui-sans-serif,-apple-system,system-ui,"Segoe UI",Helvetica,"Apple Color Emoji",Arial,sans-serif,"Segoe UI Emoji","Segoe UI Symbol";}QUEUEDCONNECTINGDOWNLOADINGCOMPLETEDPAUSINGPAUSEDFAILEDRETRY_WAITCANCELED

Each download should store:

| Field                           | Purpose                                   |
| ------------------------------- | ----------------------------------------- |
| `id`                            | Stable unique identifier                  |
| `sourceUrl`                     | Original media source                     |
| `resolvedUrl`                   | Validated media URL, potentially expiring |
| `filename`, `mimeType`          | File metadata                             |
| `destinationUri`                | SAF/MediaStore destination                |
| `status`                        | State machine status                      |
| `downloadedBytes`, `totalBytes` | Progress                                  |
| `etag`, `lastModified`          | Resume validation                         |
| `retryCount`, `errorCode`       | Reliability                               |
| `createdAt`, `updatedAt`        | History                                   |

**Resuming a download is not simply appending bytes.** Verify server `Range` support, `206 Partial Content`, `Content-Range` and resource identity. If the resource changed or a signed URL expired, refresh extraction metadata or restart safely rather than corrupting the file.

For downloads requiring cookies or authorization, keep sensitive data in protected application storage, avoid logging credentials, and clear it when no longer required.

### **Concurrency**

Start with 2 concurrent tasks by default, configurable to 1–3. Do not implement aggressive multi-connection downloading before a stable single-connection resume implementation exists.

## **6. Background downloads and Android permissions**

Background downloading needs to be designed around Android's execution limits, not around bypassing them.

| Capability                 | Implementation                                           |
| -------------------------- | -------------------------------------------------------- |
| User-started long download | Eligible foreground service with appropriate type        |
| Progress notification      | Android notification channel and actions                 |
| Short/retryable work       | WorkManager where suitable                               |
| Persistent queue           | Room database                                            |
| Process recovery           | Reconcile interrupted tasks at startup                   |
| Battery optimization       | Explain restrictions; open settings where appropriate    |
| Folder access              | Storage Access Framework / MediaStore                    |
| Wi-Fi-only rule            | Network monitoring and scheduling                        |
| Boot recovery              | Restore eligible queued work, respecting OS restrictions |

Use the minimum required permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, applicable foreground-service permissions and `POST_NOTIFICATIONS` on Android 13+ when needed.

For Android 14+ foreground services, declare the appropriate service type and permissions. Android 15+ introduces additional limits for `dataSync` foreground services; Android 16 also affects background job quotas. Target-SDK-specific behavior needs validation against official Android documentation before release.

**Do not request&#x20;**`MANAGE_EXTERNAL_STORAGE`**&#x20;by default.** Scoped storage and user-selected folders are better choices.

The app cannot silently grant battery exemptions or guarantee uninterrupted execution on every OEM device.

## **7. Detailed development roadmap**

01Phase 1 — Foundation & design system2–3 days

Create Kotlin + Compose project with Gradle version catalog

Configure Hilt, Room, DataStore, Navigation and Media3 dependencies

Implement NOVA colors, typography, shapes and reusable components

Create Browser, Downloads and Library navigation shell

Implement splash screen and edge-to-edge system bars

**Acceptance criteria:** App launches, navigation works, and all main screens use consistent Material 3 components.

02Phase 2 — Browser engine3–5 days

03Phase 3 — Media detection & extraction4–6 days

04Phase 4 — Download engine5–8 days

05Phase 5 — Background execution & notifications3–5 days

06Phase 6 — Library, player & settings4–6 days

07Phase 7 — Hardening & release5–8 days

Estimated engineering effort: approximately 26–41 working days for a focused developer, excluding major site-specific compatibility issues. This is a planning estimate, not a delivery guarantee.

## **8. Testing and quality gates**

The app should be tested on Android 10 through the latest supported Android version, with particular attention to Android 13–16 permission and background-execution differences.

| Test scenario                  | Expected result                                       |
| ------------------------------ | ----------------------------------------------------- |
| Screen locked during download  | Transfer continues when permitted, or recovers safely |
| Internet disconnects           | Task pauses/retries without corrupting file           |
| App process killed             | Queue persists and is reconciled on restart           |
| Server ignores HTTP Range      | Safe restart, not corrupt append                      |
| URL expires                    | Clear error or refreshed metadata                     |
| Storage fills up               | Graceful failure and useful warning                   |
| Notification permission denied | Download behavior and UI remain coherent              |
| User cancels download          | Network work stops; temporary files are cleaned       |
| Multiple media detected        | Deduplicated and correctly labeled options            |
| Device font scale 200%         | Text and controls remain usable                       |
| Dark mode enabled              | All surfaces and icons remain legible                 |

Use unit tests for state transitions, retries and resume validation; integration tests with a local HTTP test server; Compose UI tests for navigation and dialogs; and physical-device testing for background execution.

## **9. Security, privacy and licensing**

Because NOVA embeds a browser, security is a first-class requirement. Block unsafe URL schemes, restrict JavaScript bridges, handle TLS errors safely, avoid logging cookies or authentication headers, and ensure downloaded filenames cannot escape the selected destination.

Media detection should be limited to sources the user is authorized to download. Do not promise DRM bypass or universal website compatibility.

For open-source integration, check each repository's current license and dependency obligations before copying code. GPL-based code can create redistribution requirements. Prefer independently implemented interfaces with appropriately licensed dependencies.

## **10. Coding-agent master prompt**

You can paste this into OpenCode, Claude Code, Codex or another coding agent to begin development.

# Project NOVA — Android Video Downloader

Act as a senior Android engineer, software architect, and Material 3 UI specialist.

Build **NOVA**, a production-oriented Android browser and video downloader using Kotlin and Jetpack Compose.

## Product identity

- App name: NOVA
- UI inspiration: Swiggy-style minimalism and SnapTube-style media-download workflow
- Primary color: `#FC6A28`
- Background: `#FFFFFF`
- Secondary surface: `#F7F8FA`
- Primary text: `#17191F`
- Secondary text: `#727781`
- Accent surface: `#FFF0E8`
- Browser floating download button: 48dp circular, icon-only, no text
- Use Material 3, edge-to-edge layouts, proper system insets and accessible touch targets

## Technology

- Kotlin
- Jetpack Compose
- Material 3
- MVVM with StateFlow
- Hilt dependency injection
- Room
- DataStore
- OkHttp
- Android WebView
- Media3 ExoPlayer
- Coroutines and Flow
- WorkManager where appropriate
- Foreground services for eligible user-initiated long-running transfers

Use current stable compatible dependency versions, verified from official sources. Do not invent dependency versions or unsupported Android APIs.

## Architecture

Organize the project into app, core, feature and engine layers.

Create interfaces for media extraction, downloads, persistence and browser state.

Avoid unnecessary abstractions. Use testable components and structured concurrency.

## Features

1. Browser with address bar, tabs, navigation and fullscreen video.
2. HTML5 and direct-media detection.
3. Small floating download button displayed when validated media is detected.
4. Download options bottom sheet with supported formats and quality choices.
5. Persistent download queue with pause, resume, retry and cancel.
6. Background transfers and notification controls, respecting Android restrictions.
7. Offline library with search, sorting and file management.
8. Media3-based offline video player.
9. Settings for network, storage, concurrency, privacy and permissions.
10. Optional yt-dlp extraction adapter, integrated only after the direct downloader is stable.

## Reliability requirements

- Persist task state in Room.
- Validate HTTP Range responses before resuming.
- Handle expired URLs, redirects, errors and storage exhaustion.
- Never append bytes to an unverified resource.
- Avoid leaking cookies, tokens and authentication data.
- Follow scoped-storage and foreground-service rules.
- Never claim battery optimization can be silently disabled.
- Do not bypass DRM.

## Implementation process

Work incrementally.

Start with Phase 1:

1. Initialize the project.
2. Configure the build system and dependencies.
3. Implement the design system.
4. Implement the navigation shell.
5. Create Browser, Downloads and Library screen scaffolds.
6. Add the splash screen.

After Phase 1, compile and test the project before proceeding.

For every phase:

- Explain architecture decisions.
- Implement complete working code, not pseudocode.
- Add appropriate tests.
- Run builds and tests where the environment allows.
- Report failures and resolve them.
- Document known limitations.
- Avoid claiming functionality that has not been tested.

Create README.md, ARCHITECTURE.md, IMPLEMENTATION_PLAN.md and TEST_PLAN.md.

Use the existing NOVA Figma design as the visual reference where accessible. If Figma cannot be accessed, follow the design tokens above.

**Begin with Phase 1 only. Do not attempt the entire application in one untested code-generation pass.**

## **11. Development progress tracker**

**Implementation checklist**

0/11

Project builds successfully

Material 3 design system implemented

Browser with tabs works

Media detection works on test sources

Download options sheet works

Direct MP4 download completes

Pause/resume verified

Background notifications work

Offline library and player work

Settings and permissions tested

Release regression suite passes

&#x20;Copy checklist

## **12. Final implementation decisions**

For NOVA, I would lock these decisions before coding:

- **UI:** Approved white/orange Material theme, three bottom navigation destinations and 48dp circular floating download button.
- **Engine:** Direct HTTP downloader first, yt-dlp and stream handling afterward.
- **Background:** OS-compliant foreground execution, persistent task state and reliable recovery.
- **Storage:** SAF/MediaStore rather than broad filesystem permissions.
- **Architecture:** Kotlin-first, modular, testable and offline-friendly.

The Figma file is available here: [NOVA Android design](https://www.figma.com/design/NGNI8El2vrUYriXC8yJF1J?utm_source=chatgpt.com).

**Start coding from Phase 1.** The most important milestone is not how many websites NOVA supports initially; it is whether a download can start, survive interruptions, resume safely and finish as a valid file. Once that foundation is reliable, advanced website support becomes much easier to add.