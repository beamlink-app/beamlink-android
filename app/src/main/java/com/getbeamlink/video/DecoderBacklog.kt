package com.getbeamlink.video

/*
 * BeamLink: 디코더를 기다리는 영상 프레임 수에 상한을 둔다
 *
 * 변경 전 정책 - 받은 프레임은 상한 없는 디코더 대기열에 들어갔다. 디코더가 밀리면 지연이 쌓인 채
 *   남았다(입력을 버리면 참조 프레임이 깨져 다음 IDR까지 화면이 망가진다는 이유로 일부러 버리지
 *   않았다).
 * 변경 후 정책 - 기다리는 프레임이 12장이나 32 MiB를 넘으면 새 세대를 연다. 그 전에 쌓인 프레임은
 *   디코딩하지 않고 건너뛰고(확인 ACK는 보낸다), 새 세대의 첫 프레임에서 디코더를 다시 만들고
 *   키프레임을 요청한다. 다시 만든 디코더는 IDR이 올 때까지 기다리므로 깨진 화면은 나오지 않는다.
 * 변경 이유 - 밀린 프레임을 다 디코딩해서는 따라잡을 수 없다. 잠깐 멈추더라도 새 키프레임부터
 *   다시 보여 주는 편이 지연이 덜 남는다(airhand 방식: 12장·32 MiB, 2026-11-10).
 * 영향 범위 - 화면 연결의 영상 수신만. FRAME_ACK로 Mac이 동시 전송 수를 지키면 보통 닿지 않는다.
 */
/** Counts the frames waiting for the decoder thread and opens a new generation
 * when they exceed the limits. Frames of an older generation are stale. */
class DecoderBacklog(
    private val maxFrames: Int = MAX_FRAMES,
    private val maxBytes: Long = MAX_BYTES,
) {
    private var frames = 0
    private var bytes = 0L
    private var generation = 0

    /** Called when a frame is handed to the decoder thread; returns its generation. */
    @Synchronized
    fun enqueue(size: Int): Int {
        if (frames + 1 > maxFrames || bytes + size > maxBytes) {
            generation += 1
            frames = 0
            bytes = 0
        }
        frames += 1
        bytes += size
        return generation
    }

    /** Called on the decoder thread before decoding; true when a flush overtook the frame. */
    @Synchronized
    fun dequeue(size: Int, frameGeneration: Int): Boolean {
        if (frameGeneration != generation) return true
        frames -= 1
        bytes -= size
        return false
    }

    companion object {
        const val MAX_FRAMES = 12
        const val MAX_BYTES = 32L * 1024 * 1024
    }
}
