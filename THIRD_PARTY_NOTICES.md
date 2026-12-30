# Third-Party Notices (Android)

## beamlink-terminal (terminal engine + view)

- **Source:** https://github.com/termux/termux-app @
  `3b66f8799635a4dba4a206563048ff0e6792c487` — modules `terminal-emulator`
  (package `com.termux.terminal`) and `terminal-view` (package `com.termux.view`).
- **License basis:** `termux-app/LICENSE.md` grants an explicit **Apache
  License 2.0** exception for the jackpal Android-Terminal-Emulator derived
  code contained in exactly these two modules ("Check terminal-view and
  terminal-emulator libraries"). The upstream jackpal
  `Android-Terminal-Emulator` repo carries the Apache-2.0 `LICENSE` and
  `NOTICE` reproduced here as `beamlink-terminal/LICENSE-APACHE-2.0.txt` and
  `beamlink-terminal/NOTICE-upstream.txt`.
- **What is NOT used:** the GPLv3 `app` module and `termux-shared` library
  are not vendored in any form. `TerminalSession.java`, `JNI.java` and
  `src/main/jni/termux.c` (local PTY/process code) were removed; the
  BeamLink `TerminalSession` class of the same name is a remote-session shim
  (see `beamlink-terminal/README.md`).
- **Modifications:** see `beamlink-terminal/README.md` — engine files are
  otherwise byte-identical to the pinned upstream.

## MsQuic

- **Source:** https://github.com/microsoft/msquic — MIT license.
- **Location:** `third_party/msquic/` (fetched, not committed), version 2.5.7.

## D2Coding font (terminal monospace)

- **Source:** https://github.com/naver/d2codingfont — `fonts/ttf/D2Coding-Regular.ttf`
  bundled as `app/src/main/res/font/d2coding_regular.ttf`.
- **License:** SIL Open Font License 1.1, full text in
  [`licenses/OFL-D2Coding.txt`](licenses/OFL-D2Coding.txt).
- **Why:** CJK monospace whose Hangul glyph width matches 2 Latin cells, so the
  terminal renderer (`TerminalRenderer` scales wide chars to 2 cells) shows
  Korean without stretched inter-letter gaps.
