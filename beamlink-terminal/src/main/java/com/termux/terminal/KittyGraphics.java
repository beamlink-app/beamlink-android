package com.termux.terminal;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * BeamLink: kitty graphics protocol 부분 지원.
 *
 * <p>호스트 런타임이 폰 프레임에 싣는 명령만 다룬다: 전송 {@code a=t}/{@code a=T}(f=24·32·100, o=z, 청크 m=1),
 * 배치 {@code a=p}(i, x·y·w·h 원본 영역, c·r 칸 수, z, 런타임 비표준 j·k 실제 표시 크기), 지우기 {@code a=d}(d=a·A·i·I). 응답은 보내지 않는다 —
 * 폰 스트림은 PTY 가 아니라 다시 그린 화면이고, 답을 쓰면 원격 셸 입력이 된다. 배치는 화면 행·열(0부터)에
 * 고정한 오버레이이고, 다시 놓는 일은 런타임이 한다(배치가 바뀌면 지우고 전부 다시 보낸다).</p>
 */
public final class KittyGraphics {

    /*
     * 그림 하나(전송이 끝난 것)
     *
     * 변경 전 정책 - 처음 그릴 때 Bitmap 으로 바꾸고 받은 원본은 버렸다. 다시 만들 수 없으니 앱이 화면 뒤로 가도
     *   모든 터미널의 Bitmap 을 계속 들고 있었다.
     * 변경 후 정책 - 받은 원본(PNG, 또는 zlib 로 줄인 RGB·RGBA)을 남기고 푼 화소는 언제든 버린다. 버린 뒤 다시
     *   그리면 원본에서 다시 푼다. 풀었을 때 MAX_DECODED_BYTES 를 넘는 PNG 는 그리지 않는다(Canvas 가 100MB 를
     *   넘는 Bitmap 에서 예외를 던진다).
     * 변경 이유 - 화면 뒤에 있을 때 쓰지 않는 Bitmap 메모리를 돌려주기 위해.
     * 영향 범위 - 그림이 있는 터미널의 메모리. 그려지는 결과는 같다.
     */
    public static final class Image {
        public final int id;
        /** PNG 는 디코드 전까지 0. */
        int width, height;
        /** 받은 원본. */
        private final byte[] source;
        /** 원본이 RGB(3)·RGBA(4)면 화소당 바이트, PNG 면 0. */
        private final int bytesPerPixel;
        /** RGB·RGBA 원본이 zlib 로 줄여져 있다. */
        private final boolean deflated;
        /** 도착할 때 검사하며 푼 화소. 처음 그릴 때 쓰고 버린다. */
        private int[] argb;
        private Bitmap bitmap;
        private boolean failed;
        /** 마지막으로 쓴 그리기 차례(KittyGraphics.mDrawPass). */
        private int lastPass;
        /** 원본 바이트. */
        final int bytes;

        Image(int id, int width, int height, byte[] source, int bytesPerPixel, boolean deflated, int[] argb) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.source = source;
            this.bytesPerPixel = bytesPerPixel;
            this.deflated = deflated;
            this.argb = argb;
            this.bytes = source.length;
        }

        public int getWidth() { return width; }

        public int getHeight() { return height; }

        /** 그릴 Bitmap. 디코드에 실패하면 null(그리지 않는다). */
        public Bitmap bitmap() {
            if (bitmap != null || failed) return bitmap;
            try {
                if (bytesPerPixel == 0) {
                    bitmap = decodePng();
                } else {
                    if (argb == null) argb = toArgb(deflated ? inflate(source) : source, width, height, bytesPerPixel);
                    bitmap = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888);
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                bitmap = null;
            }
            failed = bitmap == null;
            argb = null;
            return bitmap;
        }

        private Bitmap decodePng() {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(source, 0, source.length, options);
            if ((long) options.outWidth * options.outHeight * 4 > MAX_DECODED_BYTES) return null;
            Bitmap decoded = BitmapFactory.decodeByteArray(source, 0, source.length);
            if (decoded != null) {
                width = decoded.getWidth();
                height = decoded.getHeight();
            }
            return decoded;
        }

        /** 풀어 둔 화소가 차지하는 바이트. */
        long decodedBytes() {
            if (bitmap != null) return bitmap.getAllocationByteCount();
            return argb != null ? argb.length * 4L : 0;
        }

        /** 풀어 둔 화소를 버린다. 다음 bitmap() 이 원본에서 다시 푼다. */
        void releaseDecoded() {
            if (bitmap != null) bitmap.recycle();
            bitmap = null;
            argb = null;
        }
    }

    /** 화면 행·열(0부터)에 고정한 배치. 원본 영역 폭·높이 0 은 그림 전체, 칸 수 0 은 그림 크기에서 계산. */
    public static final class Placement {
        public final int imageId, row, column, columns, rows, sourceX, sourceY, sourceWidth, sourceHeight, z;
        /**
         * 실제 표시 크기(1/1000 칸, 런타임 비표준 키 j·k). 둘 다 0 보다 크면 그 크기로 그리고, 아니면 kitty
         * 표준대로 c×r 칸을 채운다.
         */
        public final int widthMilli, heightMilli;

        Placement(int imageId, int row, int column, int columns, int rows,
                  int sourceX, int sourceY, int sourceWidth, int sourceHeight, int z,
                  int widthMilli, int heightMilli) {
            this.imageId = imageId;
            this.row = row;
            this.column = column;
            this.columns = columns;
            this.rows = rows;
            this.sourceX = sourceX;
            this.sourceY = sourceY;
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
            this.z = z;
            this.widthMilli = widthMilli;
            this.heightMilli = heightMilli;
        }
    }

    /** APC 하나의 최대 길이(청크 4096자 + 키). 넘으면 그 명령을 버린다. */
    public static final int MAX_COMMAND_LENGTH = 64 * 1024;
    /** 한 그림 전송(디코드한 원본)의 최대 바이트. */
    static final int MAX_TRANSFER_BYTES = 24 * 1024 * 1024;
    /** 들고 있는 그림 원본의 합 상한. 넘으면 오래된 그림부터 버린다. */
    static final long MAX_STORED_BYTES = 96L * 1024 * 1024;
    /** 풀어 둔 화소의 합 상한. 넘으면 마지막 그리기에 쓰지 않은 그림의 화소부터 버린다. 그림 하나의 상한이기도 하다. */
    static final long MAX_DECODED_BYTES = 96L * 1024 * 1024;

    private final LinkedHashMap<Integer, Image> mImages = new LinkedHashMap<>();
    private final List<Placement> mPlacements = new ArrayList<>();
    private long mStoredBytes;

    /** 받는 중인 청크 전송(첫 청크의 키, 모은 원본). */
    private Map<Character, String> mPendingKeys;
    private ByteArrayOutputStream mPending;

    /** 바뀔 때마다 증가 — 화면이 다시 그려야 하는지 판단에 쓸 수 있다. */
    private int mGeneration;

    public int getGeneration() { return mGeneration; }

    public List<Placement> getPlacements() { return mPlacements; }

    public Image getImage(int id) { return mImages.get(id); }

    public boolean isEmpty() { return mPlacements.isEmpty(); }

    /** 그리기 차례. 이번 차례에 쓴 그림의 화소는 {@link #trimDecoded} 가 버리지 않는다. */
    private int mDrawPass;

    public void beginDraw() { mDrawPass++; }

    /** 이번 차례에 그릴 Bitmap. 디코드에 실패하면 null. */
    public Bitmap bitmapForDraw(Image image) {
        image.lastPass = mDrawPass;
        return image.bitmap();
    }

    public void endDraw() { trimDecoded(); }

    /** 푼 화소가 상한을 넘으면 마지막 차례에 쓰지 않은 그림의 것부터 버린다. */
    private void trimDecoded() {
        long total = getDecodedBytes();
        for (Image image : mImages.values()) {
            if (total <= MAX_DECODED_BYTES) return;
            if (image.bitmap != null && image.lastPass == mDrawPass) continue;
            total -= image.decodedBytes();
            image.releaseDecoded();
        }
    }

    /** 풀어 둔 화소(Bitmap 등)가 차지하는 바이트. */
    public long getDecodedBytes() {
        long total = 0;
        for (Image image : mImages.values()) total += image.decodedBytes();
        return total;
    }

    /** 화면에 보이지 않게 됐을 때: 푼 화소를 모두 버린다. 그림과 배치는 남아 다음에 그릴 때 다시 푼다. */
    public void releaseDecoded() {
        for (Image image : mImages.values()) image.releaseDecoded();
    }

    /** RIS 등: 그림·배치·받던 전송을 모두 버린다. */
    public void clear() {
        for (Image image : mImages.values()) image.releaseDecoded();
        mImages.clear();
        mPlacements.clear();
        mStoredBytes = 0;
        mPending = null;
        mPendingKeys = null;
        mGeneration++;
    }

    /**
     * APC 본문 하나(앞의 {@code ESC _} 와 뒤의 ST 를 뺀 것, 'G' 로 시작). {@code cursorRow}·{@code cursorColumn}
     * 은 배치를 놓을 지금 커서 자리(화면 기준).
     */
    public void handle(CharSequence apc, int cursorRow, int cursorColumn) {
        if (apc.length() < 1 || apc.charAt(0) != 'G') return;
        int semicolon = -1;
        for (int i = 1; i < apc.length(); i++) {
            if (apc.charAt(i) == ';') { semicolon = i; break; }
        }
        Map<Character, String> keys = parseKeys(apc, 1, semicolon < 0 ? apc.length() : semicolon);
        if (keys == null) return;
        byte[] payload = null;
        if (semicolon >= 0 && semicolon + 1 < apc.length()) {
            try {
                payload = Base64.getDecoder().decode(apc.subSequence(semicolon + 1, apc.length()).toString());
            } catch (IllegalArgumentException e) {
                mPending = null;
                mPendingKeys = null;
                return;
            }
        }

        // 이어받기: 'a' 없이 m 만 온 청크.
        if (mPending != null && !keys.containsKey('a') && !keys.containsKey('i')) {
            if (payload != null && !appendPending(payload)) return;
            if (intKey(keys, 'm', 0) == 1) return;
            Map<Character, String> first = mPendingKeys;
            byte[] data = mPending.toByteArray();
            mPending = null;
            mPendingKeys = null;
            finishTransmit(first, data, cursorRow, cursorColumn);
            return;
        }
        // 앞 청크를 받지 못한 이어받기 청크: 어느 그림인지 알 수 없다.
        if (!keys.containsKey('a') && !keys.containsKey('i')) return;
        /*
         * 받는 중에 온 다른 명령
         *
         * 변경 전 정책 - 어떤 명령이든 새로 오면 받던 그림을 버렸다. 런타임은 큰 그림을 여러 프레임에 나눠 보내면서
         *   그 사이에 다른 그림의 배치·지우기를 보내므로, 큰 그림이 통째로 사라졌다. 런타임은 다 보낸 것으로 알아
         *   다시 보내지 않았고, 스크롤로 화면 밖에 나갔다 와야 떴다.
         * 변경 후 정책 - 배치·지우기와 한 번에 끝나는 전송은 받던 그림을 그대로 둔다. 받던 그림 자신을 지우거나 다시
         *   보낼 때, 전부 지울 때(d=A), 다른 그림의 나눠 보내기가 시작될 때만 버린다.
         * 변경 이유 - 폰 터미널에서 큰 그림이 빠지거나 스크롤해야 뜨던 문제.
         * 영향 범위 - 나눠 받는 그림만. 한 번에 오는 그림과 배치·지우기의 결과는 그대로.
         */
        char action = charKey(keys, 'a', 't');
        switch (action) {
            case 't':
            case 'T':
                // 직접 전송(t=d)만. 파일·공유 메모리는 폰에서 읽을 수 없다.
                if (charKey(keys, 't', 'd') != 'd') return;
                dropPending(intKey(keys, 'i', 0));
                if (intKey(keys, 'm', 0) == 1) {
                    mPendingKeys = keys;
                    mPending = new ByteArrayOutputStream();
                    if (payload != null) appendPending(payload);
                    return;
                }
                finishTransmit(keys, payload == null ? new byte[0] : payload, cursorRow, cursorColumn);
                break;
            case 'p':
                place(keys, cursorRow, cursorColumn);
                break;
            case 'd':
                delete(keys);
                break;
            default:
                // 질의(q)·프레임·애니메이션 등은 다루지 않는다.
                break;
        }
    }

    /** 받던 전송이 그림 {@code id} 의 것이면 버린다. */
    private void dropPending(int id) {
        if (mPendingKeys == null || intKey(mPendingKeys, 'i', 0) != id) return;
        mPending = null;
        mPendingKeys = null;
    }

    private boolean appendPending(byte[] payload) {
        if (mPending.size() + payload.length > MAX_TRANSFER_BYTES) {
            mPending = null;
            mPendingKeys = null;
            return false;
        }
        mPending.write(payload, 0, payload.length);
        return true;
    }

    private void finishTransmit(Map<Character, String> keys, byte[] data, int cursorRow, int cursorColumn) {
        int id = intKey(keys, 'i', 0);
        if (id <= 0) return;
        final byte[] received = data;
        final boolean deflated = charKey(keys, 'o', ' ') == 'z';
        if (deflated) {
            data = inflate(data);
            if (data == null) return;
        }
        int format = intKey(keys, 'f', 32);
        Image image;
        if (format == 100) {
            if (data.length == 0) return;
            image = new Image(id, 0, 0, data, 0, false, null);
        } else if (format == 24 || format == 32) {
            int width = intKey(keys, 's', 0), height = intKey(keys, 'v', 0);
            int bytesPerPixel = format == 24 ? 3 : 4;
            if (width <= 0 || height <= 0) return;
            long expected = (long) width * height * bytesPerPixel;
            if (expected > MAX_TRANSFER_BYTES || data.length < expected) return;
            image = new Image(id, width, height, received, bytesPerPixel, deflated,
                toArgb(data, width, height, bytesPerPixel));
        } else {
            return;
        }
        removeImage(id, false);
        mImages.put(id, image);
        mStoredBytes += image.bytes;
        evictIfNeeded();
        trimDecoded();
        mGeneration++;
        if (charKey(keys, 'a', 't') == 'T') place(keys, cursorRow, cursorColumn);
    }

    private static int[] toArgb(byte[] data, int width, int height, int bytesPerPixel) {
        int[] argb = new int[width * height];
        for (int i = 0, o = 0; i < argb.length; i++, o += bytesPerPixel) {
            int r = data[o] & 0xFF, g = data[o + 1] & 0xFF, b = data[o + 2] & 0xFF;
            int a = bytesPerPixel == 4 ? data[o + 3] & 0xFF : 0xFF;
            argb[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return argb;
    }

    private void place(Map<Character, String> keys, int cursorRow, int cursorColumn) {
        int id = intKey(keys, 'i', 0);
        if (id <= 0 || !mImages.containsKey(id)) return;
        mPlacements.add(new Placement(id, cursorRow, cursorColumn,
            Math.max(0, intKey(keys, 'c', 0)), Math.max(0, intKey(keys, 'r', 0)),
            Math.max(0, intKey(keys, 'x', 0)), Math.max(0, intKey(keys, 'y', 0)),
            Math.max(0, intKey(keys, 'w', 0)), Math.max(0, intKey(keys, 'h', 0)),
            intKey(keys, 'z', 0),
            Math.max(0, intKey(keys, 'j', 0)), Math.max(0, intKey(keys, 'k', 0))));
        mGeneration++;
    }

    private void delete(Map<Character, String> keys) {
        char what = charKey(keys, 'd', 'a');
        switch (what) {
            case 'a':
                mPlacements.clear();
                break;
            case 'A':
                clear();
                return;
            case 'i':
            case 'I': {
                int id = intKey(keys, 'i', 0);
                if (id <= 0) return;
                if (what == 'I') {
                    dropPending(id);
                    removeImage(id, true);
                } else {
                    removePlacements(id);
                }
                break;
            }
            default:
                return;
        }
        mGeneration++;
    }

    private void removePlacements(int id) {
        for (Iterator<Placement> it = mPlacements.iterator(); it.hasNext(); ) {
            if (it.next().imageId == id) it.remove();
        }
    }

    private void removeImage(int id, boolean withPlacements) {
        Image old = mImages.remove(id);
        if (old != null) {
            mStoredBytes -= old.bytes;
            old.releaseDecoded();
        }
        if (withPlacements) removePlacements(id);
    }

    private void evictIfNeeded() {
        Iterator<Map.Entry<Integer, Image>> it = mImages.entrySet().iterator();
        while (mStoredBytes > MAX_STORED_BYTES && mImages.size() > 1 && it.hasNext()) {
            Image oldest = it.next().getValue();
            it.remove();
            mStoredBytes -= oldest.bytes;
            oldest.releaseDecoded();
            removePlacements(oldest.id);
        }
    }

    private static byte[] inflate(byte[] data) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, data.length * 4));
            byte[] buffer = new byte[64 * 1024];
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) return null;
                out.write(buffer, 0, n);
                if (out.size() > MAX_TRANSFER_BYTES) return null;
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    /** {@code k=v,k=v}. 키는 한 글자. 형식이 틀리면 null. */
    private static Map<Character, String> parseKeys(CharSequence text, int start, int end) {
        Map<Character, String> keys = new HashMap<>();
        int i = start;
        while (i < end) {
            int comma = i;
            while (comma < end && text.charAt(comma) != ',') comma++;
            if (comma - i >= 3 && text.charAt(i + 1) == '=') {
                keys.put(text.charAt(i), text.subSequence(i + 2, comma).toString());
            } else if (comma > i) {
                return null;
            }
            i = comma + 1;
        }
        return keys;
    }

    private static int intKey(Map<Character, String> keys, char key, int fallback) {
        String value = keys.get(key);
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return value.length() == 1 ? value.charAt(0) : fallback;
        }
    }

    private static char charKey(Map<Character, String> keys, char key, char fallback) {
        String value = keys.get(key);
        return value == null || value.isEmpty() ? fallback : value.charAt(0);
    }
}
