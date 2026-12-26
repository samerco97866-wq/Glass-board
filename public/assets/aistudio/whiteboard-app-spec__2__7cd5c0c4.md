# Glass Whiteboard — App Specification

**Developer:** Samer Mohamed Zakaria Mohamed
**Platform:** Progressive Web App (PWA)
**Primary & only language:** Arabic (interface, content, everything)
**Design language:** 3D glassmorphism, inspired by iOS 27 — light and airy, with depth and blur
**No emoji anywhere** — not in the UI, not in buttons, not in any generated or default content

---

## 1. Visual Design

- **Style:** Modern 3D glass (glassmorphism) throughout — translucent panels, soft shadows, depth, subtle blur, smooth motion.
- **Themes:** Light mode and Dark mode.
  - **Light mode is the default** on first launch.
  - User can switch between modes at any time from Settings.
- **Color palettes:** 5 total palettes.
  - Each palette is a combination of exactly **3 colors**.
  - Palettes must feel modern, bold, and unconventional — but still tasteful and usable.
  - **No black and no purple/violet** in any palette.
  - User can freely switch between the 5 palettes at any time.
- **No emoji** in any icon, button, label, placeholder text, or system message.

## 2. Welcome / Splash Screen

- Shown on app open (at least on first launch; consider every cold start).
- Displays:
  - App name
  - A short, well-written welcoming phrase/tagline (in Arabic)
  - Developer name: **Samer Mohamed Zakaria Mohamed**
- **Duration fix:** in v1 the splash screen disappeared too quickly to actually read. It must stay visible for a reasonable duration — **around 2 seconds minimum** — before transitioning to the app, giving the user enough time to actually see it.

## 3. Core Concept: Multiple Named Boards

- The app is **not a single whiteboard** — it supports **multiple boards**.
- User can:
  - Create a new board and give it a name/title.
  - Exit and return later — all boards persist and appear in a board list/selector.
  - Create additional boards freely, one per idea/topic, to avoid visual clutter from accumulating content.
- Each board is its own **infinite canvas**.

## 4. Whiteboard Canvas

- **Infinite canvas** — pan and zoom freely in all directions.
- Elements that can be placed on the canvas:
  1. **Images** — add directly from the device, **no caption/description prompt**. The image must appear on the canvas **exactly as it is, with no added frame/border/white edges from the app**, and with **gently rounded corners (not sharp)**.
  2. **Audio recordings** — max **30 seconds** per recording, recorded in-app.
  3. **Clippings ("قصاصة")** — the "Add Clipping" action asks the user for a **title first**, then a separate text-entry field for the body content. Styled as an elegant paper clipping.
  4. **Notes ("ملاحظة")** — the "Add Note" action goes **straight to a text field with no title step at all** — the user just types the content immediately. Styled as a sticky note ("weak glue"/peelable fridge-note look).
  - These are the **only two text-entry types**. There is no third combined option.

See reference image below (target look): images sit cleanly on the board with soft rounded corners and no extra white border, connected to other items by the decorative string style shown.

![Reference: target image/note/string style](reference-images/ref-01-reference-style.png)

*(This is the reference the look should match: how plain images, titled note cards, and the connecting strings/pins should appear together on the board.)*
- **Add-element toolbar only offers:** Add Image, Add Clipping, Add Note, Add Audio, Link, Export/Select-area (see Section 4a and Section 14 for the toolbar layout) — not a single "+" button with a dropdown of choices.
- **Shape variety rule:** Clippings and Notes must **not share the same pool of 10 shapes**. Each type (Clippings vs. Notes) needs its **own distinct set of designs**, so a clipping and a note never look identical in shape/decoration even if coincidentally similar in color.
- **Audio recordings must also support a title**, entered the same way as Clippings (prompt for a title when recording/saving) — see Section 4b.

**Note/clipping visual spec (refined from field testing of v1):**
- All notes/clippings must look genuinely **3D and paper-like** (soft shadow, subtle depth, slight paper texture/fold) — not flat colored shapes.
- Keep them fundamentally **square/rectangular with lined style** as a base, while varying shape slightly, decoration, and color per design — not wildly different silhouettes.
- Target **10 distinct designs per type** (Clippings and Notes each have their own 10 — see Shape variety rule above), each with its own slight shape variation, decoration, and color.
- Corners: **no very sharp/pointy corners** — slightly rounded or softly cut corners only.
- **Decorations must never overlap or cover the written text** — the text area must stay fully legible in every design.
- Dragging a note/clipping must be **smooth and lag-free at all times**. (In v1 this was broken — likely caused by re-rendering/shadow recalculation on every drag frame. Implementation should use transform-based dragging (CSS transform / GPU-accelerated) and avoid layout thrashing or heavy re-renders during drag.)

### 4a0. Canvas Toolbar Layout (reference image)

- The canvas toolbar must be a **single bottom bar containing separate individual buttons** — one icon+label per action (Export, Link, Note, Clipping, Audio, Image, Select) — laid out side-by-side in a floating glass pill-shaped bar, with a distinct, larger primary "Select" button at the end of the row.
- **Do not** collapse these into one "+" button that opens a dropdown/menu of choices — each action must have its own always-visible button in the bar, matching this reference:

  ![Reference: bottom toolbar with individual action buttons](reference-images/ref-02-current-ui.jpg)

### 4a. Selection & Deselection

- Tapping a clipping, note, or image selects it and shows its contextual options/toolbar above it — this already works.
- **Missing behavior to add:** tapping an **empty area of the canvas** (no element under the tap) must **deselect** the currently selected item and dismiss its contextual options. (In v1, tapping empty canvas space did nothing, leaving the selection — and its floating toolbar — stuck open indefinitely.)

### 4b. Audio Recording Flow (reference images)

The audio recording flow should follow this exact sequence and visual style:

1. **Start screen** — a centered dialog with a single large circular microphone button and the instruction to press to begin recording, plus a note that the max length is 30 seconds and the recording can be titled after it's finished.

   ![Reference: audio recording start screen](reference-images/ref-04-audio-start.jpg)

2. **Recording in progress** — shows elapsed time, a live progress indicator counting down to the 30-second limit, and a clear "Stop and Finish" action.

   ![Reference: audio recording in progress](reference-images/ref-05-audio-recording.jpg)

3. **After recording stops** — the dialog now shows a title input field (placeholder text suggesting a default name, editable), an inline playback control with scrub bar and play button to preview the recording, and two actions: re-record, or add it to the board.

   ![Reference: audio title + playback before adding to board](reference-images/ref-06-audio-title.jpg)

## 5. Connecting Elements ("Detective Board" style)

- Any element can be linked to any other element, regardless of type:
  - Image ↔ clipping/note
  - Image ↔ audio
  - Audio ↔ audio
  - Audio ↔ image
  - Clipping ↔ clipping
  - Clipping ↔ audio
  - Clipping ↔ image
  - Image ↔ image
  - (All combinations are valid.)
- Connections are visualized as **strings/threads** connecting pinned items — like a detective's evidence board, also rendered with a genuine **3D look** (not a flat line).
- **The threads themselves are randomized** in appearance (e.g., color/slight curve/style varies randomly) — the user does NOT choose thread style.
- The system must make it fast and easy to **visually trace** which items are connected to which, dynamically, as the board grows.

**Connection behavior requirements (fixes from v1 field testing):**
- The pin/string endpoint **must attach exactly to the actual note/image it's connected to** — not hover at a fixed offset or "invisible anchor point" near it. The anchor point should be computed from the live position/bounds of the target element, so it tracks correctly even if the element moves.
- Connecting must work **regardless of distance between the two items** — close together or far apart on the infinite canvas.
- Connecting must work **even when items are already connected to other items** — a single item must be able to have multiple independent connections to multiple other items, and this must not block or interfere with creating new connections.
- **Linking across a pan:** if the user starts a connection on one item and the second item is off-screen, the user must be able to **pan/drag the empty canvas to reach it without cancelling the in-progress link**. (In v1, touching empty canvas space to pan cancelled the pending connection — this must be fixed so linking survives a pan/drag gesture.)
- **Pin stability on the note itself:** each note/image that is part of a connection has a visible "pin" marker fixed at its attachment point. When the user **drags the note/image to a new position**, that pin must **stay fixed at the same relative spot on the note/image** (as if physically stuck into it) — it must **not slide, drift, or reposition itself** within/around the note during the move. Only the connecting string should stretch/follow; the pin's position relative to its note never changes.

## 6. Export

- The export flow is **freeform, finger-driven selection**, not a pre-sized box the user merely repositions:
  1. User taps the **"Export as image"** action.
  2. User then **presses down on an empty point on the canvas** — this starts drawing a small selection rectangle at that exact point.
  3. **While still holding/dragging the finger**, the user drags outward (in any direction) to **grow and reshape the selection rectangle live** — it can end up square, wide, tall, or any rectangular proportion, entirely based on the user's drag path, so it precisely covers whatever items they want included.
  4. Releasing the finger **finalizes the selected region**, and that exact region is what gets exported as the image.
- The exported image must be **rendered completely and accurately**, matching exactly what is visible on screen for the selected region — regardless of how large the selected area is or how many items (images, clippings, notes) it contains. (In v1, large multi-item exports produced an image where only one item rendered correctly and the rest appeared blank/white — likely an async/rendering-timing issue where not all elements, especially images, finished loading/painting before the export was captured. The export routine must wait for all elements within the selected region to be fully loaded and rendered before capturing.)

## 7. Background Music

- The **developer (Samer) will upload the music track himself** — the AI/model building this app does **not** need to source, generate, or embed any music file. This must be respected during implementation: leave an upload/asset slot for the audio file; do not attempt to find or create music.
- Playback controls: **play, pause, and volume control**.
- **Caching behavior:**
  - On the **first launch with an internet connection**, the music file is downloaded/cached.
  - On all **subsequent launches, even without internet**, the music must still play from the local cache (e.g., via service worker / Cache API or IndexedDB).

## 8. Board Export & Import (Backup, No Accounts)

- **There is no account/login system in the app at all.** The user opens the app and starts using it directly — no sign-up, no sign-in.
- To prevent data loss, the app must provide a **manual export/import backup feature**, separate from the image-export in Section 6:
  - **Export a board:** user selects one specific board (not the whole app) and exports it as a **compressed file (e.g., `.zip`) or another suitable packaged format**, saved to the phone's storage. This export contains all of that board's data (images, audio clips, notes, connections, positions, etc.).
  - This exported file is **opaque/unreadable on its own** — opening it directly (e.g., unzipping manually and browsing files) should not meaningfully expose or let the user reconstruct the board's contents.
  - **Import a board:** the only way to bring the data back is through a dedicated **"Import" action inside the app**, where the user picks the exported file, and the app restores the board from it.
- This feature is for backup/transfer purposes (e.g., moving to a new phone, manual safekeeping) — not a cloud sync system.

## 9. Offline Behavior & Sync Rules

- **Viewing is always available offline:** all previously saved boards and their content (images, audio, notes, connections) must be visible/accessible without an internet connection.
- **Adding or editing content requires an active internet connection.** If the user opens the app without internet:
  - They can see everything that already exists.
  - They **cannot** add new elements, edit, or create new boards until connectivity returns.
- **Offline indicator design:** the offline notice must be a **small, unobtrusive, well-designed indicator** (e.g., a small badge/pill/icon with status), consistent with the app's glass aesthetic — **not** a long, full-width colored banner stretched across the top of the screen. (v1 used a large yellow banner; this must be replaced.)

## 10. Keyboard Shortcuts

- Keyboard shortcuts should be implemented for common actions (e.g., copy, delete, duplicate, zoom, pan) for **desktop/browser use with a physical keyboard**.
- Shortcuts must **not** be exposed or required on **mobile/touch devices** — on phones, only touch-based controls should be available; shortcut hints/UI should not appear on mobile.

## 11. Settings Screen

- A dedicated Settings screen containing:
  - Light/Dark mode toggle
  - Color palette selector (5 palettes)
  - Music volume/playback controls (or link to them)
  - **"Contact us via WhatsApp" button** — when tapped, opens WhatsApp directly to the number: **0906610895**
- Every actionable button in the app (including "Select" and any mode-toggle buttons) must be **verified to actually trigger its function** before release — v1 shipped with a non-functional "Select" button (click produced no effect). All interactive controls must be tested end-to-end, not just visually implemented.

## 12. Responsive Design (All Screen Sizes)

- The app must use a **genuine responsive layout system** that detects screen size/viewport and adapts the UI accordingly across: **phones, tablets, laptops, and desktops.**
- Specifically fix the **phone layout**, which in v1 was broken: buttons and UI elements were squished together, overlapping, and too close to each other. On small screens, toolbars/buttons must reflow, resize, or collapse into a mobile-appropriate layout (e.g., bottom bar, collapsible menu, adequate spacing/touch targets) rather than just shrinking the tablet/desktop layout.
- Tablet layout was already acceptable in v1 — use it as a reasonable baseline, but build sizing as a proper breakpoint system (not fixed assumptions), and explicitly design/test the phone breakpoint separately.

## 13. Boards List: Search & Cover Images

- **Search bar/button** on the boards list screen: lets the user type a board's name to quickly find and jump into it, since the number of boards can grow large over time.
- **Cover image per board:**
  - When creating a new board, the user can optionally **add a cover image**, or leave it without one.
  - For each existing board in the list, there must be an option to **add a cover image** (if it has none) or **remove/change its current cover image**.
- **Visual reference for the boards list screen** — match this layout and button styling, specifically the **"New Board" button and the "Import Board" button** (their shape, placement top-right, and icon style):

  ![Reference: boards list screen with New Board / Import Board buttons](reference-images/ref-03-boards-list.jpg)

  *(Take from this reference specifically: the "New Board" button style and the "Import" button style/placement — not necessarily every other detail of the screen.)*

## 14. Canvas Gesture Handling (Pinch-to-Zoom)

- Pinch-to-zoom must be **smooth and stable**. In v1, if one finger touched the screen slightly before the other, the gesture would misfire — rapidly zooming in and then snapping back out repeatedly, making the canvas unusable during the gesture.
- The gesture handler must **correctly detect and stabilize the two-finger pinch start** (e.g., only begin scaling once both touch points are confirmed active, smooth/debounce the initial delta, avoid reacting to a single-finger-then-second-finger transient as a false large pinch delta) so zooming is continuous and predictable with no oscillation.

## 15. Release Process

- After completing a round of fixes/features, the app must be **published/deployed**, with the **live link provided** to the developer (Samer).
- Before announcing completion, the app should be **reviewed/tested end-to-end** to confirm everything works smoothly (not just the specific items that were just changed).

## 16. Data Storage

- **No accounts, no login — ever.** All data lives locally on the device (e.g., IndexedDB for board data, images, and audio).
- Manual backup/transfer is handled entirely through the Export/Import feature described in Section 8, not through any cloud account system.

---

## Summary of Key Constraints (do not violate)

- No emoji anywhere in the app.
- Arabic is the only language — no English or other language in the UI.
- No black or purple/violet in any of the 5 color palettes.
- Sticky note / clipping **shapes** are user-selectable from a wide variety — NOT random.
- Connection **threads** ARE randomized in style — NOT user-selectable.
- Music file is supplied by the developer (Samer) post-build — do not generate or fetch music.
- Editing/adding content requires internet; viewing existing content works fully offline.
- Keyboard shortcuts: desktop only, never shown/active on mobile.
- No account/login system anywhere in the app.
- Board backup export files must not be readable/openable outside the app's own Import feature.
- **Clippings** (title + body) and **Notes** (body only, no title) are two separate element types with two separate shape pools of 10 each — never merged into one combined "+" option.
- Images are added with **no caption/description step** and appear with **no added border/frame**, only soft rounded corners.
- A connection's **pin stays visually fixed to its note/image** when that note/image is dragged — only the string stretches.
- Export selection is a **live freeform drag-to-draw rectangle** starting from a single tap point, not a pre-made resizable box.
- Tapping empty canvas space must **deselect** the currently selected item.
- Splash/welcome screen must remain visible for **~2 seconds minimum**.
