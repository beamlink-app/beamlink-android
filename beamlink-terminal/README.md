# beamlink-terminal (engine + view)

Vendored terminal engine and view: the ANSI/VT parser, screen/scrollback state
machine, and the Android `TerminalView` that renders it and takes input.

- **Source:** `termux-app` @ `3b66f8799635a4dba4a206563048ff0e6792c487`
  (https://github.com/termux/termux-app) — modules `terminal-emulator`
  (package `com.termux.terminal`) and `terminal-view` (package `com.termux.view`).
- **License provenance:** both modules are the jackpal
  Android-Terminal-Emulator derivative that `termux-app/LICENSE.md` states as an
  explicit **Apache-2.0** exception to its GPL v3 whole-repo grant ("Check
  terminal-view and terminal-emulator libraries"). The original
  jackpal/Android-Terminal-Emulator repo carries the Apache-2.0 LICENSE + NOTICE
  reproduced here as `LICENSE-APACHE-2.0.txt` / `NOTICE-upstream.txt`.
- **Deliberately NOT vendored:** `JNI.java`, `src/main/jni/termux.c` (local
  PTY/process spawning — BeamLink has no local shell; bytes come from the Mac
  Host), the whole `app/` module and `termux-shared` (GPLv3 without exception).

## BeamLink modifications

- `terminal/TerminalSession.java` — replaced by a remote-session shim with the
  same class name and call surface: input bytes go to a `DataSink`
  (`terminal.input`), Host output is injected with `append`, resize only
  adjusts the local emulator.
- `terminal/TerminalSessionClient.java` — callback parameters take the
  emulator instead of the removed JNI session.
- `view/TerminalView.java` — marked "BeamLink" in place:
  - touch scroll without local history is forwarded to the Host
    (`TerminalViewClient.onScrollGesture`), and Host-routed fling is off;
  - the viewport stays where the user scrolled it;
  - IME input is reconciled through `ImeTextSync` (minimal DEL + text edits,
    Hangul/CJK preedit held until commit and drawn inline at the cursor,
    editable cleared with `restartInput` after Enter);
  - the soft keyboard does not change the row count; the content is lifted so
    the cursor row stays visible, and touches/selection follow the lift;
  - small accessors (`getTermSession`, `backToBottom`, `getTextSizePx`, …).
- `view/TerminalRenderer.java` — inline IME preedit (`renderComposingText`),
  kitty images and search highlights.
- `view/TerminalViewClient.java` — extra callbacks for host-routed scrolling,
  history, taps and sideways drags.
- `view/textselection/TextSelectionCursorController.java`,
  `TextSelectionHandleView.java` — copy-only selection menu, and scrolling at the
  edge while a handle is dragged over history.
- `terminal/TerminalEmulator.java` — collects APC sequences and passes kitty
  graphics commands on; exposes the cell size in pixels.
- `terminal/TerminalBuffer.java` — `prependRows`, for loading older history.
- `terminal/KittyGraphics.java`, `view/ImeTextSync.java`,
  `view/TerminalHighlights.java` — written for BeamLink.
- The other Java files are byte-identical to upstream.

## How BeamLink drives it

`com.getbeamlink.terminal.TerminalEngineHost` (app module) owns one
`TerminalSession` per remote terminal, feeds Host frames into it, and attaches
it to the `TerminalView` on the session screen; `BeamLinkTerminalViewClient`
supplies latches, scroll forwarding, pinch zoom and keyboard state.
