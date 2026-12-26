# Glass Whiteboard — App Specification

**Developer:** Samer Mohamed Zakaria Mohamed  
**Platform:** Progressive Web App (PWA)  
**Primary and only language:** Arabic (interface, content, and all user-facing messages)  
**Design language:** 3D glassmorphism, inspired by iOS 27 — light and airy, with depth and blur  
**No emoji anywhere** — not in the UI, buttons, or generated/default content

> Build this as a complete, working application. Do not treat the requirements below as visual suggestions. A control is not complete until its behavior has been implemented and tested. Do not remove or weaken an existing requirement while fixing another feature.

---

## 1. Visual Design

- **Style:** Modern 3D glass throughout — translucent panels, soft shadows, depth, subtle blur, and smooth motion.
- **Themes:** Light mode and Dark mode.
  - Light mode is the default on first launch.
  - The user can switch modes at any time from Settings.
- **Color palettes:** 5 total palettes.
  - Each palette uses exactly 3 colors.
  - Palettes should feel modern, bold, and unconventional while remaining tasteful and usable.
  - No black and no purple/violet in any palette.
  - The user can switch freely between all 5 palettes.
- Do not use emoji in icons, buttons, labels, placeholder text, notifications, or system messages.
- Keep text readable and controls visually distinguishable in both themes and all palettes.

## 2. Welcome / Splash Screen

- Show the app name, a short well-written Arabic welcome phrase/tagline, and the developer name **Samer Mohamed Zakaria Mohamed**.
- Show on first launch and, if shown on later cold starts, do not make it obstruct or delay access to saved boards.

## 3. Multiple Named Boards

- The app supports multiple boards; it is not a single-board whiteboard.
- The user can create a board and give it a name/title.
- Boards and their contents persist after closing and reopening the app.
- The board list/selector lets the user return to any saved board.
- The user can create additional boards freely to keep topics and ideas organized.
- Every board has its own infinite canvas.

## 4. Whiteboard Canvas and Items

- The canvas supports smooth pan and zoom in all directions.
- The user can add:
  1. Images selected from the device.
  2. In-app audio recordings up to **30 seconds** each.
  3. Text notes styled as elegant paper clippings.
  4. Sticky notes with a weak-glue appearance. The user chooses a design from a varied set; designs must not be assigned randomly.
  5. Paper clipping shapes from a varied set. The user chooses a design; designs must not be assigned randomly.
- Before saving a new text note/clipping, prompt for its title. Use the title for identification and board search where applicable.
- Audio recordings also require a title entered during recording or before saving.
- Provide clear recording states and controls, including start, stop, cancel, and save. Prevent accidental loss of a recording when the user cancels or leaves the recording flow.

### Note and clipping appearance and movement

- Notes/clippings must look genuinely 3D and paper-like, with soft shadows, subtle depth, and restrained paper texture/folds. They must not look like flat colored shapes.
- Keep designs fundamentally square or rectangular and lined. Vary their shape slightly, arrangement, decoration, and color without using wildly different silhouettes.
- Provide **exactly 10** distinct designs, with slight shape variations, decoration, and color.
- Avoid very sharp or pointy corners; use slightly rounded or softly cut corners.
- Decorations must never overlap, obscure, or reduce the legibility of written text in any design or screen size.
- Dragging must remain smooth and responsive. Use transform-based/GPU-accelerated movement where appropriate. Do not trigger expensive layout, shadow recalculation, or full application re-renders on every pointer/touch movement frame.
- During movement, keep the item under the user's finger/cursor and maintain its correct position after drop, zoom, and pan.

## 5. Connecting Items (“Detective Board” Style)

- Any item can connect to any other item, including image-to-image, audio-to-audio, note-to-note, and every mixed combination.
- An item can have multiple independent connections. Existing connections must not prevent creating further connections.
- Connections appear as strings/threads between pinned items, with a genuine 3D appearance rather than a flat line.
- Randomize thread appearance (for example, color, slight curve, or style). Thread style is not user-selected.
- Keep connections visually traceable as a board grows. Connections must remain associated with the correct items during movement, pan, zoom, and resize.
- Each endpoint must attach to the actual visible bounds of its target item. Compute the attachment from the target's current position and bounds; do not use a fixed offset or detached/invisible anchor.
- Linking must work whether items are near or far apart, and whether either item already has other links.
- If the second item is off-screen, the user can pan the empty canvas while a link is in progress. Panning must not cancel or reset the pending link. Provide a clear way to complete or cancel the linking action.

## 6. Export a Selected Canvas Region as an Image

- Let the user select a specific region of a board and export that region as an image. Do not limit image export to the entire board.
- The exported image must accurately reproduce every visible item and connection inside the selected region, including images, notes, clippings, and audio-item visuals.
- Export must work for small and large selections and for selections containing many items. It must not produce blank/white items while rendering only one item.
- Before capture, wait until all included images, fonts, and other renderable assets are loaded and painted. Handle rendering asynchronously and report a clear error if an asset cannot be rendered; never silently substitute a mostly blank export.
- Confirm that the output dimensions and crop match the selected region and that the result is saved/shared through the device-supported flow.

## 7. Background Music

- The developer (Samer) will supply the music track. Do not search for, generate, or embed a music file. Leave a documented asset slot for it.
- Provide play, pause, and volume controls.
- On the first launch with internet access, download/cache the supplied music file.
- On later launches, including launches without internet, play the cached file. Use an appropriate local cache, such as a service worker/Cache API or IndexedDB, and handle cache failure clearly.

## 8. Board Export and Import (Backup, No Accounts)

- There is no account or login system.
- Provide a manual board backup feature separate from selected-region image export.
- The user selects one board and exports a compressed/package file to device storage. Include all board data needed to restore it: items, images, audio, titles, positions, connections, and relevant board settings/cover image.
- The backup file should not meaningfully expose the board's contents when opened outside the app. Use a documented app-specific package format and encryption where feasible; do not claim that a file is encrypted unless encryption is actually implemented and verified. If encryption is used, ensure the import flow can obtain the necessary key/password and explain recovery implications to the user.
- Restore backups only through a dedicated Import action inside the app. Validate the package before changing stored data, handle unsupported/corrupt files with a useful Arabic error, and avoid partially importing a broken board.
- Backups support manual transfer and safekeeping; they are not cloud sync.

## 9. Offline Behavior and Sync Rules

- Previously saved boards and their content (images, audio, notes, and connections) remain viewable and accessible offline.
- Adding or editing content, and creating boards, require an active internet connection. When offline, keep existing data available and prevent edits/creation without losing unsaved work.
- Show offline status as a small, unobtrusive, well-designed indicator consistent with the glass aesthetic. Do not use a long, full-width colored banner.
- Clearly communicate when an action is unavailable offline. Do not imply that offline changes were saved or synced when they were not.

## 10. Keyboard Shortcuts

- Provide shortcuts for common actions such as copy, delete, duplicate, zoom, and pan for desktop/browser use with a physical keyboard.
- Do not show shortcut hints or require shortcuts on mobile/touch devices. Touch controls must be sufficient.
- Shortcuts must not fire while the user is typing in a text field or editing note text. Avoid browser/app shortcut conflicts where possible.

## 11. Settings and Actionable Controls

- Provide a dedicated Settings screen with:
  - Light/Dark mode toggle.
  - Selector for the 5 color palettes.
  - Music playback/volume controls or a direct route to them.
  - **“Contact us via WhatsApp”** button opening WhatsApp to **0906610895**.
- Every visible actionable control must have a real, working behavior, including Select, mode toggles, import/export, board search, and item actions. A control that only looks implemented is incomplete.
- Give controls a clear pressed/disabled/loading state where relevant. Prevent repeated taps from creating duplicate actions or corrupting data.

## 12. Responsive Design and Accessibility

- Use a responsive layout that adapts to phones, tablets, laptops, and desktops through tested breakpoints rather than fixed-size assumptions.
- Design and test the phone layout separately. Do not merely shrink the tablet/desktop interface. On phones, controls must reflow, resize, or collapse into a mobile-appropriate layout, such as a bottom bar or collapsible menu.
- Prevent controls from overlapping or becoming cramped. Maintain adequate spacing and touch targets.
- Tablet layout is a useful baseline, but verify every breakpoint independently.
- Ensure Arabic right-to-left layout is consistent, text is not clipped, and focus/selection remains visible. Support keyboard navigation on desktop and accessible labels for controls.

## 13. Board List: Search and Cover Images

- Provide a working search field/button on the board list. Typing a board name filters/finds matching boards so the user can open the intended board quickly, including when many boards exist.
- Search must handle Arabic text naturally, including partial matches. Provide a clear empty-results state and a way to clear the query.
- When creating a board, the user can optionally add a cover image or skip it.
- For each board, allow the user to add a cover image if none exists, or change/remove the current cover image.
- Cover-image actions must affect only the selected board and must not alter its canvas items.

## 14. Canvas Gesture Handling: Pinch-to-Zoom

- Pinch-to-zoom must be smooth, stable, and predictable.
- Begin pinch scaling only after two active touch points are confirmed. Do not interpret the interval between first and second finger contact as an extreme scale delta.
- Stabilize the initial distance/delta, avoid oscillation or sudden zoom jumps, and preserve the point under the pinch as consistently as possible.
- Test fingers landing slightly apart in time, changes in finger spacing, lifting one finger, and transitioning from pinch to pan. A pinch must not snap repeatedly in and out or make the canvas unusable.

## 15. Data Storage

- No accounts or login, now or in future versions unless the developer explicitly changes this requirement.
- Store board data locally on the device, for example in IndexedDB, including images and audio.
- Ensure saved data survives app reloads and normal browser/PWA restarts. Handle storage quota and write errors without reporting a save as successful when it failed.
- Manual backup/transfer is handled by the board Export/Import feature in Section 8, not by a cloud account system.

## 16. Release Process

- After completing a round of fixes/features, publish/deploy the app and provide the live link to the developer (Samer).
- Before announcing completion, review and test the full app end to end, not only the most recently changed feature.
- Do not mark a feature complete or release the build while a required acceptance check below fails.
- Report any requirement that cannot be implemented or verified instead of silently omitting it.

## 17. Required Regression and Acceptance Tests

Run these tests on the actual running app before release. Record pass/fail results and fix failures before publishing.

### Boards and persistence

- Create multiple boards with different names. Reload/reopen the app and verify every board and its contents remain present.
- Search for boards using full and partial Arabic names. Verify matching, no-results, and clear-search behavior.
- Add, change, and remove a cover image. Verify the change applies only to the intended board.
- Verify local storage failures or quota limits do not produce a false “saved” state.

### Items and titles

- Add each item type and verify it appears at the correct canvas position after reload.
- Create text notes and audio recordings with titles. Verify titles are saved and shown correctly.
- Record audio at the allowed maximum duration, then verify playback, persistence, and cancellation behavior.
- Inspect all 10 note/clipping designs with short and long text, in light and dark themes. Verify no decoration covers text and corners remain within the specified style.
- Drag items repeatedly on phone and desktop. Verify movement is smooth, accurate, and retained after release, pan, zoom, and reload.

### Connections

- Link every relevant item-type combination, including two of the same type.
- Link nearby items, distant items, and items that already have one or more connections.
- Start a link, pan the empty canvas to an off-screen item, and complete the link without restarting.
- Move either endpoint and verify both ends stay attached to the visible item bounds through pan and zoom.
- Verify multiple links remain independently traceable and do not disappear or block new links.

### Export and import

- Export a small selection and a large selection containing multiple images and notes. Open the exported image and verify all visible content is present, correctly cropped, and not blank/white.
- Repeat with images that have just been added to ensure export waits for asset loading.
- Export a board backup, import it through the in-app Import action, and compare item count, titles, media, positions, links, board name, and cover image.
- Try a corrupt or unsupported backup. Verify the app shows a clear error and leaves existing boards unchanged.

### Offline and music

- With internet, open the app and allow the music cache to complete. Relaunch offline and verify cached music plays.
- Go offline and verify saved boards/media remain viewable.
- While offline, attempt to create/edit. Verify the limitation is clear and no unsaved change is falsely reported as saved.
- Verify the offline indicator is compact and does not obstruct the canvas.

### Gestures, controls, and responsive layouts

- Test pinch-to-zoom with both fingers landing together and slightly apart. Verify no oscillation, snap-back, or extreme jump. Test lifting one finger and transitioning to pan.
- Test Select, theme toggle, every palette, music controls, WhatsApp, import/export, search, and item actions. Confirm each performs its stated action.
- Test on phone, tablet, laptop, and desktop viewport sizes. Verify no overlapping/crowded controls and adequate touch targets.
- Verify keyboard shortcuts work on desktop, do not appear on mobile, and do not trigger while typing.
- Verify all user-facing text is Arabic and no emoji appear anywhere in the app.

## Summary of Requirements That Must Not Be Violated

- No emoji anywhere in the app.
- Arabic is the only user-facing language.
- No black or purple/violet in any of the 5 palettes; each palette has exactly 3 colors.
- Note/clipping designs are user-selected, not randomly assigned; there are exactly 10 designs.
- Connection thread styles are randomized, not user-selected.
- The developer supplies the music; do not fetch or generate it.
- Editing/adding content requires internet; viewing existing content works offline.
- Keyboard shortcuts are for desktop only and must not appear or be required on mobile.
- No account/login system.
- Board backup and canvas-region image export are separate features.
- Board backup must be restored through the app's Import action; do not claim encryption unless implemented and verified.
- Test and pass the regression checklist before publishing; provide the live link after deployment.
