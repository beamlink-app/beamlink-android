package com.termux.view;

/**
 * BeamLink addition (not upstream): keeps the bytes the PTY has received in
 * step with the soft keyboard's editable.
 *
 * <p>변경 전 정책 - IME 콜백(commitText / finishComposingText / setComposingText)이
 * 건넨 문자열을 그대로 PTY로 흘렸다. editable은 비우지 않고 쌓이기만 했고, IME가
 * 이전 음절을 다시 조합하거나(setComposingRegion → setComposingText) 확정 텍스트를
 * 고쳐 쓰면(autocorrect) 이미 보낸 글자는 지워지지 않은 채 새 글자가 덧붙었다.
 * <p>변경 후 정책 - IME 연산마다 editable 전체를 "PTY에 이미 보낸 텍스트"와 비교해
 * 최소 편집(끝에서 지울 code point 수 + 덧붙일 텍스트)만 보낸다. 한·중·일 조합
 * 중인 구간은 확정 전까지 보내지 않고(화면에 인라인으로만 그림), 그 외 언어의
 * 조합은 바로 보낸다.
 * <p>변경 이유 - 터미널에는 IME가 되돌아 고칠 수 있는 텍스트 필드가 없다. 결과
 * 문자열 기준으로 맞춰야 재조합·자동수정·백스페이스가 어떤 키보드에서도 같은
 * 결과를 낸다.
 * <p>영향 범위 - 소프트 키보드 텍스트 입력 경로 전체. 하드웨어 키, 하단 키 바,
 * 붙여넣기 경로는 이 클래스를 거치지 않는다.
 */
public final class ImeTextSync {

    /** One step to apply to the PTY: delete {@link #backspaces} code points at
     * the cursor, then type {@link #text}. {@link #composing} is the preedit to
     * draw (never sent), or null. */
    public static final class Edit {
        public final int backspaces;
        public final String text;
        public final String composing;

        Edit(int backspaces, String text, String composing) {
            this.backspaces = backspaces;
            this.text = text;
            this.composing = composing;
        }
    }

    private String mSent = "";

    /**
     * Reconcile with the IME editable.
     *
     * @param editable       the full editable text after the IME operation
     * @param composingStart composing span start, or -1 when nothing is composing
     * @param composingEnd   composing span end (exclusive), or -1
     */
    public Edit sync(CharSequence editable, int composingStart, int composingEnd) {
        String all = editable == null ? "" : editable.toString();
        String composing = null;
        String target = all;
        if (composingStart >= 0 && composingEnd > composingStart && composingEnd <= all.length()) {
            String span = all.substring(composingStart, composingEnd);
            if (defersComposition(span)) {
                composing = span;
                target = all.substring(0, composingStart) + all.substring(composingEnd);
            }
        }

        int common = 0;
        int limit = Math.min(mSent.length(), target.length());
        while (common < limit) {
            int sent = mSent.codePointAt(common);
            if (sent != target.codePointAt(common)) break;
            common += Character.charCount(sent);
        }
        // A pair split by the walk above cannot happen (both sides advance by
        // whole code points), but guard the substring maths anyway.
        if (common > mSent.length()) common = mSent.length();

        int backspaces = mSent.codePointCount(common, mSent.length());
        String append = target.substring(Math.min(common, target.length()));
        mSent = target;
        return new Edit(backspaces, append, composing);
    }

    /** Accept the editable as already delivered without emitting anything —
     * for a delete the view already sent as a key code. */
    public void acknowledge(CharSequence editable, int composingStart, int composingEnd) {
        sync(editable, composingStart, composingEnd);
    }

    /** Forget everything sent; call together with clearing the editable. */
    public void reset() {
        mSent = "";
    }

    /** UTF-16 length of what the PTY holds from this editable. */
    public int sentLength() {
        return mSent.length();
    }

    /**
     * True when the composition belongs to a script whose IMEs build a
     * character over several keystrokes (Hangul, CJK ideographs, kana,
     * bopomofo). Those are held until committed; anything else is sent live so
     * a Latin keyboard that composes whole words still echoes per key.
     */
    static boolean defersComposition(CharSequence text) {
        for (int i = 0; i < text.length(); ) {
            int cp = Character.codePointAt(text, i);
            i += Character.charCount(cp);
            Character.UnicodeScript script;
            try {
                script = Character.UnicodeScript.of(cp);
            } catch (IllegalArgumentException e) {
                continue;
            }
            switch (script) {
                case HANGUL:
                case HAN:
                case HIRAGANA:
                case KATAKANA:
                case BOPOMOFO:
                    return true;
                default:
                    break;
            }
        }
        return false;
    }
}
