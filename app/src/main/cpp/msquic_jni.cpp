/*
 * JNI 심볼 접두사는 Kotlin 패키지 이름과 반드시 일치해야 한다.
 *
 * 변경 전: 구 패키지(com.beamlink.client) 접두사를 그대로 쓰고 있었다.
 * 변경 후: namespace가 com.getbeamlink이므로 Java_com_getbeamlink_* 접두사와
 *          com/getbeamlink/... 클래스 경로를 쓴다.
 * 이유:    fd16c3e 패키지 리네임에서 이 파일이 빠져 있어 nativeConnect가
 *          UnsatisfiedLinkError로 죽었다(연결 시 앱 전체 크래시).
 * 영향:    모든 external fun(nativeConnect/nativeSendControl/파일 전송 등)과
 *          FindClass(".../TransportState") 리플렉션 경로 — 연결 기능 전체.
 */
#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstddef>
#include <cstring>
#include <cstdint>
#include <cctype>
#include <limits>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>

#if __has_include("msquic.h")
#include "msquic.h"
#define BEAMLINK_HAS_MSQUIC_HEADERS 1
#else
#define BEAMLINK_HAS_MSQUIC_HEADERS 0
#endif

namespace {
constexpr const char* kLogTag = "BeamLinkMsQuic";
// Per-control-send logging fires twice per input event (100+/s during
// gestures); keep it off unless actively debugging the control path.
constexpr bool kVerboseControlSendLogs = false;
// Per-frame receive logging; off for the same reason as the control-send logs,
// except this one runs on the datagram path and is far hotter.
constexpr bool kVerboseVideoReceiveLogs = false;
// A 4K keyframe is comfortably under this; anything larger means the stream is
// desynced and the connection should fail rather than allocate on garbage.
constexpr uint32_t kMaxVideoFrameBytes = 16U * 1024U * 1024U;
// FileChunk header (40) + max payload (64 KiB). Same desync guard as video.
constexpr uint32_t kMaxFileChunkBytes = 40U + 256U * 1024U;
constexpr uint8_t kTerminalChannelTag = 0x03;
// Terminal frames are ~pane-sized; 4 MiB payload cap mirrors the Kotlin/Swift
// limit so a runaway host cannot OOM the client buffer.
constexpr uint32_t kMaxTerminalFrameBytes = 20U + 255U + 4U * 1000U * 1024U;
// 128 chunks of 256 KiB = 32 MiB in flight — well past any bandwidth-delay
// product this link will see, so the sender never waits on a healthy connection,
// while still keeping msquic's queue from growing without bound.
constexpr int kMaxPendingFileSends = 128;
// First byte written on a file-transfer stream. The receiver peeks it to tell
// the file stream apart from the control stream, whose first byte is always the
// high byte of a 4-byte big-endian length (0x00 under the 1 MiB cap).
constexpr uint8_t kFileChannelTag = 0x02;
constexpr uint32_t kApiVersion = 2;
constexpr const char* kAlpn = "beamlink";
constexpr auto kConnectTimeout = std::chrono::seconds(10);
constexpr uint32_t kMaxControlPayloadBytes = 1024U * 1024U;
constexpr uint32_t kVideoDatagramHeaderBytes = 44;
constexpr uint32_t kAudioDatagramHeaderBytes = 20;
constexpr uint32_t kMaxAudioDatagramBytes = kAudioDatagramHeaderBytes + 16U * 1024U;
constexpr uint16_t kProtocolVersion = 3;
constexpr uint16_t kAudioStreamId = 2;
constexpr uint16_t kKnownDatagramFlagsMask = 0x000f;

enum class ClientConnectionState {
    Connecting,
    Connected,
    Failed,
    Disconnected,
};

// Reason for the most recent nativeConnect failure, readable from Kotlin via
// nativeConnectErrorReason(). Connects are serialized per client, so a single
// slot is sufficient; guarded because callbacks run on msquic worker threads.
std::mutex g_connectErrorMutex;
std::string g_connectErrorReason;

void SetConnectErrorReason(const char* reason) {
    std::lock_guard<std::mutex> lock(g_connectErrorMutex);
    g_connectErrorReason = reason == nullptr ? "" : reason;
}

std::string GetConnectErrorReason() {
    std::lock_guard<std::mutex> lock(g_connectErrorMutex);
    return g_connectErrorReason;
}

const char* ClientConnectionStateName(ClientConnectionState state) {
    switch (state) {
        case ClientConnectionState::Connecting:
            return "Connecting";
        case ClientConnectionState::Connected:
            return "Connected";
        case ClientConnectionState::Failed:
            return "Failed";
        case ClientConnectionState::Disconnected:
            return "Disconnected";
    }
    return "Unknown";
}

struct Sha256State {
    std::array<uint32_t, 8> state{
        0x6a09e667U,
        0xbb67ae85U,
        0x3c6ef372U,
        0xa54ff53aU,
        0x510e527fU,
        0x9b05688cU,
        0x1f83d9abU,
        0x5be0cd19U,
    };
    std::array<uint8_t, 64> buffer{};
    uint64_t bitCount = 0;
    size_t bufferLength = 0;
};

constexpr std::array<uint32_t, 64> kSha256RoundConstants{
    0x428a2f98U, 0x71374491U, 0xb5c0fbcfU, 0xe9b5dba5U, 0x3956c25bU, 0x59f111f1U, 0x923f82a4U, 0xab1c5ed5U,
    0xd807aa98U, 0x12835b01U, 0x243185beU, 0x550c7dc3U, 0x72be5d74U, 0x80deb1feU, 0x9bdc06a7U, 0xc19bf174U,
    0xe49b69c1U, 0xefbe4786U, 0x0fc19dc6U, 0x240ca1ccU, 0x2de92c6fU, 0x4a7484aaU, 0x5cb0a9dcU, 0x76f988daU,
    0x983e5152U, 0xa831c66dU, 0xb00327c8U, 0xbf597fc7U, 0xc6e00bf3U, 0xd5a79147U, 0x06ca6351U, 0x14292967U,
    0x27b70a85U, 0x2e1b2138U, 0x4d2c6dfcU, 0x53380d13U, 0x650a7354U, 0x766a0abbU, 0x81c2c92eU, 0x92722c85U,
    0xa2bfe8a1U, 0xa81a664bU, 0xc24b8b70U, 0xc76c51a3U, 0xd192e819U, 0xd6990624U, 0xf40e3585U, 0x106aa070U,
    0x19a4c116U, 0x1e376c08U, 0x2748774cU, 0x34b0bcb5U, 0x391c0cb3U, 0x4ed8aa4aU, 0x5b9cca4fU, 0x682e6ff3U,
    0x748f82eeU, 0x78a5636fU, 0x84c87814U, 0x8cc70208U, 0x90befffaU, 0xa4506cebU, 0xbef9a3f7U, 0xc67178f2U,
};

uint32_t RotateRight(uint32_t value, uint32_t bits) {
    return (value >> bits) | (value << (32U - bits));
}

uint32_t ReadBigEndian32(const uint8_t* bytes) {
    return (static_cast<uint32_t>(bytes[0]) << 24U) |
        (static_cast<uint32_t>(bytes[1]) << 16U) |
        (static_cast<uint32_t>(bytes[2]) << 8U) |
        static_cast<uint32_t>(bytes[3]);
}

uint16_t ReadBigEndian16(const uint8_t* bytes) {
    return static_cast<uint16_t>((static_cast<uint16_t>(bytes[0]) << 8U) |
        static_cast<uint16_t>(bytes[1]));
}

uint64_t ReadBigEndian64(const uint8_t* bytes) {
    uint64_t value = 0;
    for (size_t i = 0; i < 8; ++i) {
        value = (value << 8U) | static_cast<uint64_t>(bytes[i]);
    }
    return value;
}

void WriteBigEndian32(uint32_t value, uint8_t* bytes) {
    bytes[0] = static_cast<uint8_t>(value >> 24U);
    bytes[1] = static_cast<uint8_t>(value >> 16U);
    bytes[2] = static_cast<uint8_t>(value >> 8U);
    bytes[3] = static_cast<uint8_t>(value);
}

void WriteBigEndian64(uint64_t value, uint8_t* bytes) {
    for (int i = 7; i >= 0; --i) {
        bytes[i] = static_cast<uint8_t>(value);
        value >>= 8U;
    }
}

void Sha256Transform(Sha256State& ctx, const uint8_t* block) {
    std::array<uint32_t, 64> schedule{};
    for (size_t i = 0; i < 16; ++i) {
        schedule[i] = ReadBigEndian32(block + i * 4);
    }
    for (size_t i = 16; i < schedule.size(); ++i) {
        const uint32_t s0 = RotateRight(schedule[i - 15], 7) ^ RotateRight(schedule[i - 15], 18) ^ (schedule[i - 15] >> 3U);
        const uint32_t s1 = RotateRight(schedule[i - 2], 17) ^ RotateRight(schedule[i - 2], 19) ^ (schedule[i - 2] >> 10U);
        schedule[i] = schedule[i - 16] + s0 + schedule[i - 7] + s1;
    }

    uint32_t a = ctx.state[0];
    uint32_t b = ctx.state[1];
    uint32_t c = ctx.state[2];
    uint32_t d = ctx.state[3];
    uint32_t e = ctx.state[4];
    uint32_t f = ctx.state[5];
    uint32_t g = ctx.state[6];
    uint32_t h = ctx.state[7];

    for (size_t i = 0; i < schedule.size(); ++i) {
        const uint32_t s1 = RotateRight(e, 6) ^ RotateRight(e, 11) ^ RotateRight(e, 25);
        const uint32_t ch = (e & f) ^ ((~e) & g);
        const uint32_t temp1 = h + s1 + ch + kSha256RoundConstants[i] + schedule[i];
        const uint32_t s0 = RotateRight(a, 2) ^ RotateRight(a, 13) ^ RotateRight(a, 22);
        const uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        const uint32_t temp2 = s0 + maj;
        h = g;
        g = f;
        f = e;
        e = d + temp1;
        d = c;
        c = b;
        b = a;
        a = temp1 + temp2;
    }

    ctx.state[0] += a;
    ctx.state[1] += b;
    ctx.state[2] += c;
    ctx.state[3] += d;
    ctx.state[4] += e;
    ctx.state[5] += f;
    ctx.state[6] += g;
    ctx.state[7] += h;
}

void Sha256Update(Sha256State& ctx, const uint8_t* data, size_t length) {
    ctx.bitCount += static_cast<uint64_t>(length) * 8U;
    while (length > 0) {
        const size_t copyLength = std::min(length, ctx.buffer.size() - ctx.bufferLength);
        std::memcpy(ctx.buffer.data() + ctx.bufferLength, data, copyLength);
        ctx.bufferLength += copyLength;
        data += copyLength;
        length -= copyLength;
        if (ctx.bufferLength == ctx.buffer.size()) {
            Sha256Transform(ctx, ctx.buffer.data());
            ctx.bufferLength = 0;
        }
    }
}

std::array<uint8_t, 32> Sha256(const uint8_t* data, size_t length) {
    Sha256State ctx;
    Sha256Update(ctx, data, length);

    ctx.buffer[ctx.bufferLength++] = 0x80;
    if (ctx.bufferLength > 56) {
        std::fill(ctx.buffer.begin() + static_cast<std::ptrdiff_t>(ctx.bufferLength), ctx.buffer.end(), 0);
        Sha256Transform(ctx, ctx.buffer.data());
        ctx.bufferLength = 0;
    }
    std::fill(ctx.buffer.begin() + static_cast<std::ptrdiff_t>(ctx.bufferLength), ctx.buffer.begin() + 56, 0);
    WriteBigEndian64(ctx.bitCount, ctx.buffer.data() + 56);
    Sha256Transform(ctx, ctx.buffer.data());

    std::array<uint8_t, 32> digest{};
    for (size_t i = 0; i < ctx.state.size(); ++i) {
        WriteBigEndian32(ctx.state[i], digest.data() + i * 4);
    }
    return digest;
}

int HexNibble(char value) {
    if (value >= '0' && value <= '9') {
        return value - '0';
    }
    if (value >= 'A' && value <= 'F') {
        return value - 'A' + 10;
    }
    if (value >= 'a' && value <= 'f') {
        return value - 'a' + 10;
    }
    return -1;
}

bool ParseFingerprint(const std::string& fingerprint, std::array<uint8_t, 32>& output) {
    std::string normalized;
    normalized.reserve(fingerprint.size());
    for (unsigned char ch : fingerprint) {
        if (ch == ':' || ch == '-' || std::isspace(ch) != 0) {
            continue;
        }
        normalized.push_back(static_cast<char>(ch));
    }
    if (normalized.size() != output.size() * 2) {
        return false;
    }
    for (size_t i = 0; i < output.size(); ++i) {
        const int high = HexNibble(normalized[i * 2]);
        const int low = HexNibble(normalized[i * 2 + 1]);
        if (high < 0 || low < 0) {
            return false;
        }
        output[i] = static_cast<uint8_t>((high << 4) | low);
    }
    return true;
}

std::string StatusHex(int32_t status) {
    constexpr char digits[] = "0123456789abcdef";
    uint32_t value = static_cast<uint32_t>(status);
    std::string result = "0x";
    bool started = false;
    for (int shift = 28; shift >= 0; shift -= 4) {
        const char digit = digits[(value >> shift) & 0x0fU];
        if (digit != '0' || started || shift == 0) {
            result.push_back(digit);
            started = true;
        }
    }
    return result;
}

#if BEAMLINK_HAS_MSQUIC_HEADERS
struct SendContext {
    std::vector<uint8_t> bytes;
    QUIC_BUFFER buffer{};
    /// File chunks are counted so the uploader can throttle; control sends are not.
    bool isFileChunk = false;

    explicit SendContext(std::vector<uint8_t> data) : bytes(std::move(data)) {
        buffer.Length = static_cast<uint32_t>(bytes.size());
        buffer.Buffer = bytes.data();
    }
};
#endif

struct ClientState {
    std::string host;
    uint16_t port;
    std::string fingerprint;
    std::array<uint8_t, 32> expectedFingerprint{};
    std::mutex mutex;
    std::condition_variable condition;
    ClientConnectionState state = ClientConnectionState::Connecting;
    bool certificateVerified = false;
    bool certificateMismatch = false;
    std::atomic_bool closed{false};
    JavaVM* javaVm = nullptr;
    jobject clientRef = nullptr;
    // Resolved on the Java thread in nativeConnect: see NotifyKotlinState.
    jclass transportStateClass = nullptr;

#if BEAMLINK_HAS_MSQUIC_HEADERS
    const QUIC_API_TABLE* api = nullptr;
    HQUIC registration = nullptr;
    HQUIC configuration = nullptr;
    HQUIC connection = nullptr;
    HQUIC controlStream = nullptr;
    HQUIC localControlStream = nullptr;
    HQUIC peerControlStream = nullptr;
    bool peerControlStreamAccepted = false;
    // File-transfer stream (download receiver: host->client). For upload the
    // client opens its own stream via OpenFileStream.
    HQUIC fileStream = nullptr;
    bool fileStreamReady = false;
    std::vector<uint8_t> fileReceiveBuffer;
    /// Chunks handed to StreamSend that have not completed yet. msquic accepts
    /// everything it is given and then dies once its send queue outgrows what
    /// the link can drain — it never reports an error — so the uploader blocks
    /// on this instead of trusting StreamSend's return value.
    std::atomic<int> pendingFileSends{0};
    std::mutex fileSendMutex;
    std::condition_variable fileSendCondition;
    /// Bytes msquic has actually put on the wire. Progress has to come from
    /// here: handing a file to msquic takes seconds while sending it takes
    /// minutes, so counting queued bytes showed 100% almost immediately and
    /// then sat there for the entire transfer.
    std::atomic<uint64_t> fileBytesAcknowledged{0};
    // A peer-started bidi stream is control or file; told apart only by the
    // first byte it carries, so classification is deferred to the first RECEIVE.
    enum class StreamChannel { Unknown, Control, File, Terminal };
    std::unordered_map<HQUIC, StreamChannel> streamChannels;
    /// Every stream handle this connection still has to StreamClose exactly once.
    /// Whoever removes a handle from here (under `mutex`) is the one that closes it.
    std::unordered_set<HQUIC> liveStreams;
    /// Handles an API call is using right now, with the number of users (see HandlePin).
    std::unordered_map<HQUIC, int> pinnedHandles;
    /// Handles whose owner wanted to close them while pinned. The last pin closes them.
    std::unordered_set<HQUIC> deferredStreamCloses;
    std::unordered_set<HQUIC> deferredConnectionCloses;
#endif

    std::vector<uint8_t> controlReceiveBuffer;
    // Host->client terminal-frame stream and its reassembly buffer (v3).
    HQUIC terminalStream = nullptr;
    std::vector<uint8_t> terminalReceiveBuffer;
    // Host->client video stream and its reassembly buffer. QUIC delivers these
    // bytes in order, so this only has to find frame boundaries — there is no
    // chunk reassembly, no timeout, and no loss handling here.
    HQUIC videoStream = nullptr;
    std::vector<uint8_t> videoReceiveBuffer;
    uint64_t receivedVideoDatagramCount = 0;
    uint64_t receivedVideoFrameCount = 0;
    uint64_t droppedVideoDatagramCount = 0;

    ClientState(std::string hostValue, uint16_t portValue, std::string fingerprintValue)
        : host(std::move(hostValue)), port(portValue), fingerprint(std::move(fingerprintValue)) {}
};

#if BEAMLINK_HAS_MSQUIC_HEADERS
struct VideoDatagramHeader {
    uint64_t frameId = 0;
    uint16_t chunkIndex = 0;
    uint16_t chunkCount = 0;
    uint16_t flags = 0;
    uint16_t payloadLength = 0;
};

struct AudioDatagramHeader {
    uint64_t packetId = 0;
    uint64_t timestampUs = 0;
};

QUIC_STATUS QUIC_API ConnectionCallback(HQUIC connection, void* context, QUIC_CONNECTION_EVENT* event);
QUIC_STATUS QUIC_API StreamCallback(HQUIC stream, void* context, QUIC_STREAM_EVENT* event);
bool EnsureSuccess(QUIC_STATUS status, const char* operation);
#endif

std::string JStringToString(JNIEnv* env, jstring value) {
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result(chars == nullptr ? "" : chars);
    if (chars != nullptr) {
        env->ReleaseStringUTFChars(value, chars);
    }
    return result;
}

void NotifyKotlinState(ClientState* state, const char* enumName) {
    if (state == nullptr || state->javaVm == nullptr || state->clientRef == nullptr) {
        return;
    }
    JNIEnv* env = nullptr;
    bool attached = false;
    if (state->javaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (state->javaVm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return;
        }
        attached = true;
    }

    /*
     * 변경 전 정책 - 여기서 FindClass로 TransportState를 찾았다. 이 함수는 주로 msquic 워커
     *   스레드에서 불리는데, 네이티브가 붙인 스레드의 FindClass는 시스템 클래스로더를 써서
     *   앱 클래스를 못 찾는다. 예외는 ExceptionClear로 지워져, 연결이 끊겨도 Kotlin은 계속
     *   CONNECTED로 알았다. 자동 재연결이 돌지 않아 화면이 멈춘 채로 있다가, 앱을 나갔다
     *   돌아와야 복귀 검사가 다시 연결했다.
     * 변경 후 정책 - nativeConnect(자바 스레드)에서 찾아 둔 전역 참조를 쓴다. 전달에 실패하면
     *   조용히 지우지 않고 로그를 남긴다.
     * 변경 이유 - 2026-11-07 기기 로그: 09:40:11 네이티브 Disconnected 뒤 앱을 나갈 때까지 24초
     *   동안 transport detached가 없고 전송만 실패했다.
     * 영향 범위 - 모든 연결의 끊김·실패 알림. 그동안 닿지 않던 상태 핸들러와 자동 재연결이
     *   실제로 돌기 시작한다.
     */
    jclass clientClass = env->GetObjectClass(state->clientRef);
    jmethodID transition = clientClass == nullptr ? nullptr : env->GetMethodID(
        clientClass,
        "transition",
        "(Lcom/getbeamlink/transport/TransportState;)V"
    );
    jclass stateClass = state->transportStateClass;
    jfieldID stateField = (stateClass == nullptr || env->ExceptionCheck()) ? nullptr : env->GetStaticFieldID(
        stateClass,
        enumName,
        "Lcom/getbeamlink/transport/TransportState;"
    );
    jobject stateValue = stateField == nullptr ? nullptr : env->GetStaticObjectField(stateClass, stateField);
    if (transition != nullptr && stateValue != nullptr) {
        env->CallVoidMethod(state->clientRef, transition, stateValue);
    } else {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "could not deliver transport state %s to Kotlin", enumName);
    }
    if (env->ExceptionCheck()) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "exception while delivering transport state %s", enumName);
        env->ExceptionClear();
    }
    if (stateValue != nullptr) {
        env->DeleteLocalRef(stateValue);
    }
    if (clientClass != nullptr) {
        env->DeleteLocalRef(clientClass);
    }
    if (attached) {
        state->javaVm->DetachCurrentThread();
    }
}

#if BEAMLINK_HAS_MSQUIC_HEADERS
bool ValidateControlFrame(const uint8_t* bytes, size_t size) {
    if (bytes == nullptr || size < 4) {
        return false;
    }
    const uint32_t payloadLength = ReadBigEndian32(bytes);
    return payloadLength <= kMaxControlPayloadBytes && static_cast<size_t>(payloadLength) == size - 4;
}

bool NotifyKotlinControlMessage(ClientState* state, const std::vector<uint8_t>& frame) {
    if (state == nullptr || state->javaVm == nullptr || state->clientRef == nullptr || frame.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
        return false;
    }

    JNIEnv* env = nullptr;
    bool attached = false;
    if (state->javaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (state->javaVm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return false;
        }
        attached = true;
    }

    jclass clientClass = env->GetObjectClass(state->clientRef);
    jmethodID callback = clientClass == nullptr ? nullptr : env->GetMethodID(clientClass, "onNativeControlMessage", "([B)V");
    jbyteArray payload = callback == nullptr ? nullptr : env->NewByteArray(static_cast<jsize>(frame.size()));
    if (payload != nullptr && !frame.empty()) {
        env->SetByteArrayRegion(payload, 0, static_cast<jsize>(frame.size()), reinterpret_cast<const jbyte*>(frame.data()));
    }
    const bool canCall = callback != nullptr && payload != nullptr && !env->ExceptionCheck();
    if (canCall) {
        env->CallVoidMethod(state->clientRef, callback, payload);
    }
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    if (payload != nullptr) {
        env->DeleteLocalRef(payload);
    }
    if (clientClass != nullptr) {
        env->DeleteLocalRef(clientClass);
    }
    if (attached) {
        state->javaVm->DetachCurrentThread();
    }
    return canCall;
}

bool NotifyKotlinVideoDatagram(ClientState* state, const QUIC_BUFFER* buffer) {
    if (state == nullptr || state->javaVm == nullptr || state->clientRef == nullptr || buffer == nullptr ||
        buffer->Buffer == nullptr || buffer->Length > static_cast<uint32_t>(std::numeric_limits<jsize>::max())) {
        return false;
    }

    JNIEnv* env = nullptr;
    bool attached = false;
    if (state->javaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (state->javaVm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return false;
        }
        attached = true;
    }

    jclass clientClass = env->GetObjectClass(state->clientRef);
    jmethodID callback = clientClass == nullptr ? nullptr : env->GetMethodID(clientClass, "onNativeVideoDatagram", "([B)V");
    jbyteArray payload = callback == nullptr ? nullptr : env->NewByteArray(static_cast<jsize>(buffer->Length));
    if (payload != nullptr && buffer->Length > 0) {
        env->SetByteArrayRegion(payload, 0, static_cast<jsize>(buffer->Length), reinterpret_cast<const jbyte*>(buffer->Buffer));
    }
    const bool canCall = callback != nullptr && payload != nullptr && !env->ExceptionCheck();
    if (canCall) {
        env->CallVoidMethod(state->clientRef, callback, payload);
    }
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    if (payload != nullptr) {
        env->DeleteLocalRef(payload);
    }
    if (clientClass != nullptr) {
        env->DeleteLocalRef(clientClass);
    }
    if (attached) {
        state->javaVm->DetachCurrentThread();
    }
    return canCall;
}

bool DecodeVideoDatagramHeader(const QUIC_BUFFER* buffer, VideoDatagramHeader& header) {
    if (buffer == nullptr || buffer->Buffer == nullptr || buffer->Length < kVideoDatagramHeaderBytes) {
        return false;
    }

    const uint8_t* bytes = buffer->Buffer;
    const uint16_t protocolVersion = ReadBigEndian16(bytes);
    const uint16_t streamId = ReadBigEndian16(bytes + 18);
    header.frameId = ReadBigEndian64(bytes + 20);
    header.chunkIndex = ReadBigEndian16(bytes + 28);
    header.chunkCount = ReadBigEndian16(bytes + 30);
    header.flags = ReadBigEndian16(bytes + 40);
    header.payloadLength = ReadBigEndian16(bytes + 42);

    const uint32_t payloadBytes = buffer->Length - kVideoDatagramHeaderBytes;
    return protocolVersion == kProtocolVersion &&
        streamId != 0 &&
        header.chunkCount > 0 &&
        header.chunkIndex < header.chunkCount &&
        (header.flags & ~kKnownDatagramFlagsMask) == 0 &&
        static_cast<uint32_t>(header.payloadLength) == payloadBytes;
}

bool DecodeAudioDatagramHeader(const QUIC_BUFFER* buffer, AudioDatagramHeader& header) {
    if (buffer == nullptr || buffer->Buffer == nullptr || buffer->Length <= kAudioDatagramHeaderBytes ||
        buffer->Length > kMaxAudioDatagramBytes) {
        return false;
    }

    const uint8_t* bytes = buffer->Buffer;
    const uint16_t protocolVersion = ReadBigEndian16(bytes);
    const uint16_t streamId = ReadBigEndian16(bytes + 2);
    header.packetId = ReadBigEndian64(bytes + 4);
    header.timestampUs = ReadBigEndian64(bytes + 12);

    return protocolVersion == kProtocolVersion && streamId == kAudioStreamId;
}

const char* DatagramDropReason(const QUIC_BUFFER* buffer, uint32_t minimumHeaderBytes) {
    if (buffer == nullptr || buffer->Buffer == nullptr || buffer->Length < minimumHeaderBytes) {
        return "invalid_header";
    }
    const uint16_t protocolVersion = ReadBigEndian16(buffer->Buffer);
    return protocolVersion == kProtocolVersion ? "invalid_header" : "protocol_version_mismatch";
}

void RecordDroppedVideoDatagram(ClientState* state, uint32_t byteCount, const char* reason) {
    if (state == nullptr) {
        return;
    }
    uint64_t droppedCount = 0;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        droppedCount = ++state->droppedVideoDatagramCount;
    }
    __android_log_print(
        ANDROID_LOG_WARN,
        kLogTag,
        "{\"event\":\"beamlink_msquic_video_datagram_dropped\",\"drop_count\":\"%llu\",\"bytes\":\"%u\",\"reason\":\"%s\"}",
        static_cast<unsigned long long>(droppedCount),
        byteCount,
        reason
    );
}

void LogVideoDatagramReceived(ClientState* state, const VideoDatagramHeader& header, uint32_t byteCount) {
    if (state == nullptr) {
        return;
    }
    uint64_t datagramCount = 0;
    uint64_t frameCount = 0;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        datagramCount = ++state->receivedVideoDatagramCount;
        if ((header.flags & 0x0002U) != 0 || header.chunkIndex == 0) {
            frameCount = ++state->receivedVideoFrameCount;
        } else {
            frameCount = state->receivedVideoFrameCount;
        }
    }

    // Gated: this runs on an msquic worker thread once per frame. Writing to
    // the Android log is a blocking call, and at 30-60/s it stalls the thread
    // that also has to report datagram send states and service the control
    // stream. Video kept arriving while acknowledgements and control messages
    // backed up behind it.
    if (kVerboseVideoReceiveLogs && ((header.flags & 0x0002U) != 0 || header.chunkIndex == 0)) {
        __android_log_print(
            ANDROID_LOG_INFO,
            kLogTag,
            "{\"event\":\"beamlink_msquic_video_datagram_received\",\"datagram_count\":\"%llu\",\"frame_count\":\"%llu\",\"frame_id\":\"%llu\",\"chunk_index\":\"%u\",\"chunk_count\":\"%u\",\"bytes\":\"%u\"}",
            static_cast<unsigned long long>(datagramCount),
            static_cast<unsigned long long>(frameCount),
            static_cast<unsigned long long>(header.frameId),
            header.chunkIndex,
            header.chunkCount,
            byteCount
        );
    }
}

QUIC_STATUS HandleVideoDatagramReceived(ClientState* state, const QUIC_CONNECTION_EVENT* event) {
    const QUIC_BUFFER* buffer = event == nullptr ? nullptr : event->DATAGRAM_RECEIVED.Buffer;
    AudioDatagramHeader audioHeader;
    if (DecodeAudioDatagramHeader(buffer, audioHeader)) {
        if (!NotifyKotlinVideoDatagram(state, buffer)) {
            RecordDroppedVideoDatagram(state, buffer == nullptr ? 0 : buffer->Length, "kotlin_callback_failed");
        }
        return QUIC_STATUS_SUCCESS;
    }

    VideoDatagramHeader header;
    if (!DecodeVideoDatagramHeader(buffer, header)) {
        RecordDroppedVideoDatagram(
            state,
            buffer == nullptr ? 0 : buffer->Length,
            DatagramDropReason(buffer, kVideoDatagramHeaderBytes)
        );
        return QUIC_STATUS_SUCCESS;
    }

    LogVideoDatagramReceived(state, header, buffer->Length);
    if (!NotifyKotlinVideoDatagram(state, buffer)) {
        RecordDroppedVideoDatagram(state, buffer->Length, "kotlin_callback_failed");
    }
    return QUIC_STATUS_SUCCESS;
}

bool AppendControlBytes(ClientState* state, const uint8_t* data, size_t length, std::vector<std::vector<uint8_t>>& frames) {
    if (state == nullptr || (data == nullptr && length > 0)) {
        return false;
    }
    if (length == 0) {
        return true;
    }

    std::lock_guard<std::mutex> lock(state->mutex);
    auto& buffer = state->controlReceiveBuffer;
    buffer.insert(buffer.end(), data, data + length);
    // Walk the complete frames first and drop them in one erase: erasing each frame from the
    // front moved the rest of a large receive once per frame.
    size_t offset = 0;
    while (buffer.size() - offset >= 4) {
        const uint32_t payloadLength = ReadBigEndian32(buffer.data() + offset);
        if (payloadLength > kMaxControlPayloadBytes) {
            buffer.clear();
            __android_log_print(ANDROID_LOG_ERROR, kLogTag, "control frame too large: %u bytes", payloadLength);
            return false;
        }

        const size_t frameLength = 4U + static_cast<size_t>(payloadLength);
        if (buffer.size() - offset < frameLength) {
            break;
        }

        frames.emplace_back(
            buffer.begin() + static_cast<std::ptrdiff_t>(offset),
            buffer.begin() + static_cast<std::ptrdiff_t>(offset + frameLength));
        offset += frameLength;
    }
    if (offset > 0) {
        buffer.erase(buffer.begin(), buffer.begin() + static_cast<std::ptrdiff_t>(offset));
    }
    return true;
}

void ReleaseSendContext(void* clientContext) {
    delete static_cast<SendContext*>(clientContext);
}

/*
 * 스트림 닫기 소유권 ("자꾸 안드로이드앱 죽는데")
 *
 * 변경 전 정책 - 닫는 곳마다 따로 판단했다. CloseMsQuicHandles 가 뮤텍스 안에서 필드를 비우고 뮤텍스 밖에서
 *   StreamClose 하는 사이에 워커가 같은 스트림의 SHUTDOWN_COMPLETE(AppCloseInProgress=false)를 보내면, 콜백은
 *   필드가 비어 "모르는 스트림"으로 보고 닫았고 CloseMsQuicHandles 도 닫아 이중 해제로 abort 했다
 *   (S25 tombstone 3건 2026-12-07 16:53·23:15·23:17, beta.27-dev.3: CxPlatRefDecrement ← QuicStreamClose/
 *   QuicStreamSetDrainClosedStreams).
 * 변경 후 정책 - 열린(또는 받은) 스트림은 liveStreams 에 등록하고, 뮤텍스 안에서 거기서 지운 쪽만 StreamClose
 *   한다. StreamClose 는 늘 뮤텍스 밖에서 부른다(동기 종료 콜백 교착 방지).
 * 변경 이유 - msquic 계약: StreamClose 는 핸들마다 정확히 한 번.
 * 영향 범위 - 모든 스트림의 닫기 시점. 스트림 분류·송수신은 그대로.
 */
void CloseStreamOnce(ClientState* state, HQUIC stream) {
    if (state == nullptr || state->api == nullptr || stream == nullptr) {
        return;
    }
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        if (state->liveStreams.erase(stream) == 0) {
            return;
        }
        if (state->pinnedHandles.count(stream) > 0) {
            state->deferredStreamCloses.insert(stream);
            return;
        }
    }
    state->api->StreamClose(stream);
}

/*
 * 쓰는 중인 핸들 붙잡기
 *
 * 변경 전 정책 - 보내는 스레드는 뮤텍스 안에서 스트림(연결) 핸들을 읽고, 뮤텍스 밖에서 msquic 을 불렀다. 그 사이
 *   상대가 끊으면 msquic 워커의 종료 콜백이 같은 핸들을 닫아, 해제된 스트림으로 StreamSend 할 수 있었다.
 * 변경 후 정책 - 핸들을 읽는 자리에서 붙잡는다(PinLocked). 붙잡힌 핸들을 닫으려는 쪽은 닫기를 맡겨 두고 지나가고,
 *   마지막으로 놓는 쪽이 닫는다. 어느 쪽도 상대를 기다리지 않아 교착이 없다.
 * 변경 이유 - 네이티브 use-after-free 는 앱 전체를 종료시킨다.
 * 영향 범위 - 제어·파일 전송과 스트림 열기가 연결 종료와 겹친 순간. 그 전송은 전처럼 실패로 끝난다.
 *   CloseMsQuicHandles 는 Kotlin 의 handleLock 이 모든 전송이 끝난 뒤에만 부르므로 붙잡힌 핸들을 만나지 않는다.
 */
class HandlePin {
public:
    explicit HandlePin(ClientState* state) : state_(state) {}
    HandlePin(const HandlePin&) = delete;
    HandlePin& operator=(const HandlePin&) = delete;

    /// Call with state->mutex held.
    void PinLocked(HQUIC handle) {
        ++state_->pinnedHandles[handle];
        handles_.push_back(handle);
    }

    /// Runs without state->mutex held. Last pinned first, so a stream closes before its connection.
    ~HandlePin() {
        for (auto handle = handles_.rbegin(); handle != handles_.rend(); ++handle) {
            bool closeStream = false;
            bool closeConnection = false;
            {
                std::lock_guard<std::mutex> lock(state_->mutex);
                const auto pin = state_->pinnedHandles.find(*handle);
                if (--pin->second > 0) {
                    continue;
                }
                state_->pinnedHandles.erase(pin);
                closeStream = state_->deferredStreamCloses.erase(*handle) > 0;
                closeConnection = state_->deferredConnectionCloses.erase(*handle) > 0;
            }
            if (closeStream) {
                state_->api->StreamClose(*handle);
            }
            if (closeConnection) {
                state_->api->ConnectionClose(*handle);
            }
        }
    }

private:
    ClientState* state_;
    std::vector<HQUIC> handles_;
};

bool RegisterControlStream(ClientState* state, HQUIC stream, bool preferForSend) {
    if (state == nullptr || state->api == nullptr || stream == nullptr) {
        return false;
    }
    state->api->SetCallbackHandler(stream, reinterpret_cast<void*>(StreamCallback), state);
    std::lock_guard<std::mutex> lock(state->mutex);
    if (preferForSend) {
        state->localControlStream = stream;
        state->controlStream = stream;
    } else {
        state->peerControlStream = stream;
        state->peerControlStreamAccepted = true;
        if (state->localControlStream == nullptr && state->controlStream == nullptr) {
            state->controlStream = stream;
        }
    }
    return true;
}

bool OpenControlStream(ClientState* state, HQUIC connection) {
    if (state == nullptr || state->api == nullptr || connection == nullptr) {
        return false;
    }
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        if (state->controlStream != nullptr) {
            return true;
        }
    }

    HQUIC stream = nullptr;
    QUIC_STATUS status = state->api->StreamOpen(connection, QUIC_STREAM_OPEN_FLAG_NONE, StreamCallback, state, &stream);
    if (!EnsureSuccess(status, "StreamOpen(control)")) {
        return false;
    }
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->liveStreams.insert(stream);
    }
    if (!RegisterControlStream(state, stream, true)) {
        CloseStreamOnce(state, stream);
        return false;
    }

    status = state->api->StreamStart(stream, QUIC_STREAM_START_FLAG_IMMEDIATE);
    if (!EnsureSuccess(status, "StreamStart(control)")) {
        {
            std::lock_guard<std::mutex> lock(state->mutex);
            if (state->controlStream == stream) {
                state->controlStream = nullptr;
            }
            if (state->localControlStream == stream) {
                state->localControlStream = nullptr;
            }
        }
        CloseStreamOnce(state, stream);
        return false;
    }
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "opened client control stream");
    return true;
}

bool NotifyKotlinVideoStreamFrame(ClientState* state, const std::vector<uint8_t>& frame) {
    if (state == nullptr || state->javaVm == nullptr || state->clientRef == nullptr ||
        frame.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
        return false;
    }

    JNIEnv* env = nullptr;
    bool attached = false;
    if (state->javaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (state->javaVm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return false;
        }
        attached = true;
    }

    jclass clientClass = env->GetObjectClass(state->clientRef);
    jmethodID callback = clientClass == nullptr ? nullptr : env->GetMethodID(clientClass, "onNativeVideoStreamFrame", "([B)V");
    jbyteArray payload = callback == nullptr ? nullptr : env->NewByteArray(static_cast<jsize>(frame.size()));
    if (payload != nullptr && !frame.empty()) {
        env->SetByteArrayRegion(payload, 0, static_cast<jsize>(frame.size()), reinterpret_cast<const jbyte*>(frame.data()));
    }
    const bool canCall = callback != nullptr && payload != nullptr && !env->ExceptionCheck();
    if (canCall) {
        env->CallVoidMethod(state->clientRef, callback, payload);
    }
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    if (payload != nullptr) {
        env->DeleteLocalRef(payload);
    }
    if (clientClass != nullptr) {
        env->DeleteLocalRef(clientClass);
    }
    if (attached) {
        state->javaVm->DetachCurrentThread();
    }
    return canCall;
}

// Splits the ordered byte stream into whole frames. Each is a 4-byte length
// followed by that many bytes; the caller gets the header and payload together
// and decodes them in Kotlin.
bool AppendVideoStreamBytes(ClientState* state, const uint8_t* data, size_t length, std::vector<std::vector<uint8_t>>& frames) {
    if (state == nullptr || (data == nullptr && length > 0)) {
        return false;
    }
    if (length == 0) {
        return true;
    }

    std::lock_guard<std::mutex> lock(state->mutex);
    state->videoReceiveBuffer.insert(state->videoReceiveBuffer.end(), data, data + length);
    while (state->videoReceiveBuffer.size() >= 4) {
        const uint32_t payloadLength = ReadBigEndian32(state->videoReceiveBuffer.data());
        if (payloadLength > kMaxVideoFrameBytes) {
            state->videoReceiveBuffer.clear();
            __android_log_print(ANDROID_LOG_ERROR, kLogTag, "video frame too large: %u bytes", payloadLength);
            return false;
        }
        const size_t frameLength = 4U + static_cast<size_t>(payloadLength);
        if (state->videoReceiveBuffer.size() < frameLength) {
            return true;
        }
        frames.emplace_back(
            state->videoReceiveBuffer.begin() + 4,
            state->videoReceiveBuffer.begin() + static_cast<std::ptrdiff_t>(frameLength));
        state->videoReceiveBuffer.erase(
            state->videoReceiveBuffer.begin(),
            state->videoReceiveBuffer.begin() + static_cast<std::ptrdiff_t>(frameLength));
    }
    return true;
}

// Same 4-byte length-prefix framing as AppendVideoStreamBytes, but for the file
// stream. The length prefix is stripped before the chunk is handed to Kotlin.
bool AppendFileChunkBytes(ClientState* state, const uint8_t* data, size_t length, std::vector<std::vector<uint8_t>>& frames) {
    if (state == nullptr || (data == nullptr && length > 0)) {
        return false;
    }
    if (length == 0) {
        return true;
    }

    std::lock_guard<std::mutex> lock(state->mutex);
    state->fileReceiveBuffer.insert(state->fileReceiveBuffer.end(), data, data + length);
    while (state->fileReceiveBuffer.size() >= 4) {
        const uint32_t payloadLength = ReadBigEndian32(state->fileReceiveBuffer.data());
        if (payloadLength > kMaxFileChunkBytes) {
            state->fileReceiveBuffer.clear();
            __android_log_print(ANDROID_LOG_ERROR, kLogTag, "file chunk too large: %u bytes", payloadLength);
            return false;
        }
        const size_t frameLength = 4U + static_cast<size_t>(payloadLength);
        if (state->fileReceiveBuffer.size() < frameLength) {
            return true;
        }
        frames.emplace_back(
            state->fileReceiveBuffer.begin() + 4,
            state->fileReceiveBuffer.begin() + static_cast<std::ptrdiff_t>(frameLength));
        state->fileReceiveBuffer.erase(
            state->fileReceiveBuffer.begin(),
            state->fileReceiveBuffer.begin() + static_cast<std::ptrdiff_t>(frameLength));
    }
    return true;
}

bool NotifyKotlinFileChunk(ClientState* state, const std::vector<uint8_t>& frame) {
    if (state == nullptr || state->javaVm == nullptr || state->clientRef == nullptr ||
        frame.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
        return false;
    }

    JNIEnv* env = nullptr;
    bool attached = false;
    if (state->javaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (state->javaVm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return false;
        }
        attached = true;
    }

    jclass clientClass = env->GetObjectClass(state->clientRef);
    jmethodID callback = clientClass == nullptr ? nullptr : env->GetMethodID(clientClass, "onNativeFileChunk", "([B)V");
    jbyteArray payload = callback == nullptr ? nullptr : env->NewByteArray(static_cast<jsize>(frame.size()));
    if (payload != nullptr && !frame.empty()) {
        env->SetByteArrayRegion(payload, 0, static_cast<jsize>(frame.size()), reinterpret_cast<const jbyte*>(frame.data()));
    }
    const bool canCall = callback != nullptr && payload != nullptr && !env->ExceptionCheck();
    if (canCall) {
        env->CallVoidMethod(state->clientRef, callback, payload);
    }
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    if (payload != nullptr) {
        env->DeleteLocalRef(payload);
    }
    if (clientClass != nullptr) {
        env->DeleteLocalRef(clientClass);
    }
    if (attached) {
        state->javaVm->DetachCurrentThread();
    }
    return canCall;
}

bool AppendTerminalFrameBytes(ClientState* state, const uint8_t* data, size_t length, std::vector<std::vector<uint8_t>>& frames) {
    if (state == nullptr || (data == nullptr && length > 0)) {
        return false;
    }
    if (length == 0) {
        return true;
    }
    std::lock_guard<std::mutex> lock(state->mutex);
    auto& buffer = state->terminalReceiveBuffer;
    buffer.insert(buffer.end(), data, data + length);
    // One erase per receive, as in AppendControlBytes.
    size_t offset = 0;
    while (buffer.size() - offset >= 4) {
        const uint32_t recordLength = ReadBigEndian32(buffer.data() + offset);
        if (recordLength > kMaxTerminalFrameBytes) {
            buffer.clear();
            __android_log_print(ANDROID_LOG_ERROR, kLogTag, "terminal frame too large: %u bytes", recordLength);
            return false;
        }
        const size_t frameLength = 4U + static_cast<size_t>(recordLength);
        if (buffer.size() - offset < frameLength) {
            break;
        }
        frames.emplace_back(
            buffer.begin() + static_cast<std::ptrdiff_t>(offset + 4),
            buffer.begin() + static_cast<std::ptrdiff_t>(offset + frameLength));
        offset += frameLength;
    }
    if (offset > 0) {
        buffer.erase(buffer.begin(), buffer.begin() + static_cast<std::ptrdiff_t>(offset));
    }
    return true;
}

/*
 * 변경 전 정책 - 받은 프레임마다 Kotlin을 부르면서 msquic 스레드를 JVM에 붙였다 떼었다. 큰 수신을
 *   여러 프레임으로 나누면 프레임 수만큼 attach/detach가 반복됐고, 그동안 이 연결의 ACK와 송신도
 *   같은 스레드에서 기다렸다.
 * 변경 후 정책 - 한 번의 수신에서 나온 프레임을 넘기는 동안 스레드를 한 번만 붙인다. 안쪽 호출은
 *   이미 붙은 스레드를 보고 그대로 쓴다.
 * 변경 이유 - 출력이 몰릴 때 화면 갱신과 연결 응답이 함께 느려졌다.
 * 영향 범위 - control·terminal 스트림 수신의 Kotlin 전달만. 전달 내용과 순서는 그대로다.
 */
class ScopedJvmAttach {
public:
    explicit ScopedJvmAttach(JavaVM* vm) : vm_(vm) {
        JNIEnv* env = nullptr;
        if (vm_ != nullptr && vm_->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
            attached_ = vm_->AttachCurrentThread(&env, nullptr) == JNI_OK;
        }
    }
    ~ScopedJvmAttach() {
        if (attached_) {
            vm_->DetachCurrentThread();
        }
    }
    ScopedJvmAttach(const ScopedJvmAttach&) = delete;
    ScopedJvmAttach& operator=(const ScopedJvmAttach&) = delete;

private:
    JavaVM* vm_;
    bool attached_ = false;
};

bool NotifyKotlinTerminalFrame(ClientState* state, const std::vector<uint8_t>& frame) {
    if (state == nullptr || state->javaVm == nullptr || state->clientRef == nullptr ||
        frame.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
        return false;
    }
    JNIEnv* env = nullptr;
    bool attached = false;
    if (state->javaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (state->javaVm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return false;
        }
        attached = true;
    }
    jclass clientClass = env->GetObjectClass(state->clientRef);
    jmethodID callback = clientClass == nullptr ? nullptr : env->GetMethodID(clientClass, "onNativeTerminalFrame", "([B)V");
    jbyteArray payload = callback == nullptr ? nullptr : env->NewByteArray(static_cast<jsize>(frame.size()));
    if (payload != nullptr && !frame.empty()) {
        env->SetByteArrayRegion(payload, 0, static_cast<jsize>(frame.size()), reinterpret_cast<const jbyte*>(frame.data()));
    }
    const bool canCall = callback != nullptr && payload != nullptr && !env->ExceptionCheck();
    if (canCall) {
        env->CallVoidMethod(state->clientRef, callback, payload);
    }
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    if (payload != nullptr) {
        env->DeleteLocalRef(payload);
    }
    if (clientClass != nullptr) {
        env->DeleteLocalRef(clientClass);
    }
    if (attached) {
        state->javaVm->DetachCurrentThread();
    }
    return canCall;
}

QUIC_STATUS QUIC_API StreamCallback(HQUIC stream, void* context, QUIC_STREAM_EVENT* event) {
    auto* state = static_cast<ClientState*>(context);
    if (state == nullptr || event == nullptr) {
        return QUIC_STATUS_INVALID_PARAMETER;
    }

    switch (event->Type) {
        case QUIC_STREAM_EVENT_RECEIVE: {
            bool isVideo = false;
            ClientState::StreamChannel channel = ClientState::StreamChannel::Control;
            {
                std::lock_guard<std::mutex> lock(state->mutex);
                isVideo = (state->videoStream == stream);
                if (!isVideo) {
                    const auto it = state->streamChannels.find(stream);
                    channel = it != state->streamChannels.end() ? it->second : ClientState::StreamChannel::Control;
                }
            }
            std::vector<uint8_t> received;
            received.reserve(static_cast<size_t>(event->RECEIVE.TotalBufferLength));
            for (uint32_t i = 0; i < event->RECEIVE.BufferCount; ++i) {
                const QUIC_BUFFER& buffer = event->RECEIVE.Buffers[i];
                if (buffer.Buffer != nullptr && buffer.Length > 0) {
                    received.insert(received.end(), buffer.Buffer, buffer.Buffer + buffer.Length);
                }
            }

            std::vector<std::vector<uint8_t>> frames;
            if (isVideo) {
                if (!AppendVideoStreamBytes(state, received.data(), received.size(), frames)) {
                    return QUIC_STATUS_INVALID_PARAMETER;
                }
                for (const auto& frame : frames) {
                    NotifyKotlinVideoStreamFrame(state, frame);
                }
                return QUIC_STATUS_SUCCESS;
            }

            // Unknown bidi streams are classified by their first byte: the file
            // channel tag (0x02) -> file, anything else -> control (the high
            // byte of a control message's 4-byte length is always 0x00). Sticky.
            if (channel == ClientState::StreamChannel::Unknown) {
                if (received.empty()) {
                    return QUIC_STATUS_SUCCESS;
                }
                if (received[0] == kFileChannelTag) {
                    {
                        std::lock_guard<std::mutex> lock(state->mutex);
                        state->streamChannels[stream] = ClientState::StreamChannel::File;
                        state->fileStream = stream;
                    }
                    __android_log_print(ANDROID_LOG_INFO, kLogTag, "stream classified: file (first receive %zu bytes)", received.size());
                    if (!AppendFileChunkBytes(state, received.data() + 1, received.size() - 1, frames)) {
                        return QUIC_STATUS_INVALID_PARAMETER;
                    }
                    for (const auto& frame : frames) {
                        NotifyKotlinFileChunk(state, frame);
                    }
                    return QUIC_STATUS_SUCCESS;
                }
                if (received[0] == kTerminalChannelTag) {
                    {
                        std::lock_guard<std::mutex> lock(state->mutex);
                        state->streamChannels[stream] = ClientState::StreamChannel::Terminal;
                        state->terminalStream = stream;
                    }
                    __android_log_print(ANDROID_LOG_INFO, kLogTag, "stream classified: terminal (first receive %zu bytes)", received.size());
                    if (!AppendTerminalFrameBytes(state, received.data() + 1, received.size() - 1, frames)) {
                        return QUIC_STATUS_INVALID_PARAMETER;
                    }
                    ScopedJvmAttach jvm(state->javaVm);
                    for (const auto& frame : frames) {
                        NotifyKotlinTerminalFrame(state, frame);
                    }
                    return QUIC_STATUS_SUCCESS;
                }
                {
                    std::lock_guard<std::mutex> lock(state->mutex);
                    state->streamChannels[stream] = ClientState::StreamChannel::Control;
                }
                __android_log_print(ANDROID_LOG_INFO, kLogTag, "stream classified: control (first byte=0x%02x)", received[0]);
                // Late registration restores today's behaviour for control.
                RegisterControlStream(state, stream, false);
                channel = ClientState::StreamChannel::Control;
            }

            if (channel == ClientState::StreamChannel::File) {
                if (!AppendFileChunkBytes(state, received.data(), received.size(), frames)) {
                    return QUIC_STATUS_INVALID_PARAMETER;
                }
                for (const auto& frame : frames) {
                    NotifyKotlinFileChunk(state, frame);
                }
                return QUIC_STATUS_SUCCESS;
            }
            if (channel == ClientState::StreamChannel::Terminal) {
                if (!AppendTerminalFrameBytes(state, received.data(), received.size(), frames)) {
                    return QUIC_STATUS_INVALID_PARAMETER;
                }
                ScopedJvmAttach jvm(state->javaVm);
                for (const auto& frame : frames) {
                    NotifyKotlinTerminalFrame(state, frame);
                }
                return QUIC_STATUS_SUCCESS;
            }

            if (!AppendControlBytes(state, received.data(), received.size(), frames)) {
                return QUIC_STATUS_INVALID_PARAMETER;
            }
            ScopedJvmAttach jvm(state->javaVm);
            for (const auto& frame : frames) {
                NotifyKotlinControlMessage(state, frame);
            }
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_STREAM_EVENT_SEND_COMPLETE: {
            if (kVerboseControlSendLogs) {
                __android_log_print(ANDROID_LOG_INFO, kLogTag, "{\"event\":\"beamlink_msquic_control_send_complete\"}");
            }
            auto* sendContext = static_cast<SendContext*>(event->SEND_COMPLETE.ClientContext);
            if (sendContext != nullptr && sendContext->isFileChunk) {
                state->pendingFileSends.fetch_sub(1, std::memory_order_relaxed);
                // Count only the payload, not the 40-byte chunk header, so the
                // total lines up with the file size the UI is showing.
                const size_t payloadBytes = sendContext->bytes.size() > 40
                    ? sendContext->bytes.size() - 40
                    : 0;
                state->fileBytesAcknowledged.fetch_add(payloadBytes, std::memory_order_relaxed);
                state->fileSendCondition.notify_all();
            }
            ReleaseSendContext(event->SEND_COMPLETE.ClientContext);
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_STREAM_EVENT_PEER_SEND_SHUTDOWN: {
            __android_log_print(ANDROID_LOG_INFO, kLogTag, "control stream peer send shutdown");
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_STREAM_EVENT_SHUTDOWN_COMPLETE: {
            __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "{\"event\":\"beamlink_msquic_control_stream_shutdown_complete\"}");
            bool closeStream = false;
            {
                std::lock_guard<std::mutex> lock(state->mutex);
                // 필드는 여기서 비운다. 닫기는 아래 liveStreams 판정으로 정확히 한 번.
                if (state->videoStream == stream) {
                    state->videoStream = nullptr;
                    state->videoReceiveBuffer.clear();
                }
                if (state->fileStream == stream) {
                    state->fileStream = nullptr;
                    state->fileStreamReady = false;
                    state->fileReceiveBuffer.clear();
                    state->pendingFileSends.store(0, std::memory_order_relaxed);
                    // Release any uploader parked on the send window.
                    state->fileSendCondition.notify_all();
                }
                if (state->terminalStream == stream) {
                    state->terminalStream = nullptr;
                    state->terminalReceiveBuffer.clear();
                }
                state->streamChannels.erase(stream);
                if (state->peerControlStream == stream) {
                    state->peerControlStream = nullptr;
                    state->peerControlStreamAccepted = false;
                    if (state->controlStream == stream) {
                        state->controlStream = state->localControlStream;
                    }
                } else if (state->localControlStream == stream) {
                    state->localControlStream = nullptr;
                    if (state->controlStream == stream) {
                        state->controlStream = state->peerControlStream;
                    }
                }
                // 닫을 권리는 liveStreams 에서 지운 쪽에 있다(CloseStreamOnce 주석). 앱이 이미 가져간
                // 스트림이면 여기서는 닫지 않는다.
                closeStream = state->liveStreams.erase(stream) > 0;
                if (closeStream && state->pinnedHandles.count(stream) > 0) {
                    // 지금 이 스트림으로 보내는 스레드가 있다. 그쪽이 놓으면서 닫는다(HandlePin).
                    state->deferredStreamCloses.insert(stream);
                    closeStream = false;
                }
            }
            /*
             * 스트림 이중 해제 크래시 ("resume 시 간혹 앱이 죽고 재시작")
             *
             * 변경 전 정책 - SHUTDOWN_COMPLETE 에서 알려진 필드와 맞지 않는 스트림도 "모르는 스트림"으로 보고
             *   StreamClose 했다. CloseMsQuicHandles(연결 정리)가 필드를 비우고 StreamClose 한 스트림은 msquic 이
             *   AppCloseInProgress=true 로 이 이벤트를 다시 보내는데, 그때 한 번 더 닫아 msquic 참조 카운트가
             *   0 아래로 내려가 msquic 워커가 abort(SIGABRT)했다. S25 tombstone 4건(2026-12-06~07) 모두 이 스택
             *   (CxPlatRefDecrement ← QuicStreamRelease ← QuicStreamSetDrainClosedStreams).
             * 변경 후 정책 - (2026-12-07 2차) AppCloseInProgress 판정만으로는 앱이 핸들을 가져간 뒤 StreamClose
             *   하기 전의 틈을 막지 못해 재발했다. 이제 liveStreams 에서 지운 쪽만 닫는다(CloseStreamOnce 주석).
             * 변경 이유 - msquic 계약: StreamClose 는 핸들마다 정확히 한 번.
             * 영향 범위 - 모든 스트림의 종료 콜백. 앱이 이미 가져간 스트림은 여기서 닫지 않고, 상대가 닫은
             *   스트림은 지금처럼 여기서 닫는다.
             */
            if (closeStream && state->api != nullptr && stream != nullptr) {
                state->api->StreamClose(stream);
            }
            return QUIC_STATUS_SUCCESS;
        }
        default:
            return QUIC_STATUS_SUCCESS;
    }
}

void CloseMsQuicHandles(ClientState* state) {
    if (state == nullptr || state->closed.exchange(true)) {
        return;
    }

    std::vector<HQUIC> streams;
    HQUIC connection = nullptr;
    if (state->api != nullptr) {
        {
            // 닫을 스트림은 liveStreams 에서 통째로 가져간다(CloseStreamOnce 주석) — 여기서 가져간 핸들은
            // 종료 콜백이 닫지 않는다. StreamClose 는 뮤텍스 밖에서(동기 콜백 교착 방지).
            std::lock_guard<std::mutex> lock(state->mutex);
            streams.assign(state->liveStreams.begin(), state->liveStreams.end());
            state->liveStreams.clear();
            state->streamChannels.clear();
            state->localControlStream = nullptr;
            state->peerControlStream = nullptr;
            if (state->videoStream != nullptr) {
                state->videoStream = nullptr;
                state->videoReceiveBuffer.clear();
            }
            if (state->fileStream != nullptr) {
                state->fileStream = nullptr;
                state->fileStreamReady = false;
                state->fileReceiveBuffer.clear();
                state->pendingFileSends.store(0, std::memory_order_relaxed);
            }
            if (state->terminalStream != nullptr) {
                state->terminalStream = nullptr;
                state->terminalReceiveBuffer.clear();
            }
            state->controlStream = nullptr;
            state->peerControlStreamAccepted = false;
        }
        for (HQUIC stream : streams) {
            state->api->StreamClose(stream);
        }
        // 파일 전송 대기 중인 업로더 깨우기 — 스트림을 직접 닫으면
        // SHUTDOWN_COMPLETE 콜백이 오지 않아 notify를 놓친다.
        state->fileSendCondition.notify_all();
        {
            // SHUTDOWN_COMPLETE 워커와 동일한 뮤텍스 패턴: 읽고 null 설정은
            // 뮤텍스 안에서, ConnectionClose는 뮤텍스 밖에서 (동기 콜백
            // 데드락 방지). 뮤텍스 없이 읽으면 워커와 경합해 UAF.
            std::lock_guard<std::mutex> lock(state->mutex);
            connection = state->connection;
            state->connection = nullptr;
        }
        if (connection != nullptr) {
            state->api->ConnectionClose(connection);
        }
        // RegistrationClose는 남은 자식 핸들을 강제로 정리하므로
        // ConnectionClose는 반드시 그 전에 호출돼야 한다.
        if (state->configuration != nullptr) {
            state->api->ConfigurationClose(state->configuration);
            state->configuration = nullptr;
        }
        if (state->registration != nullptr) {
            state->api->RegistrationClose(state->registration);
            state->registration = nullptr;
        }
        MsQuicClose(state->api);
        state->api = nullptr;
    }
}

bool EnsureSuccess(QUIC_STATUS status, const char* operation) {
    if (status == QUIC_STATUS_SUCCESS || status == QUIC_STATUS_PENDING) {
        return true;
    }
    __android_log_print(
        ANDROID_LOG_ERROR,
        kLogTag,
        "%s failed with QUIC_STATUS %s",
        operation,
        StatusHex(status).c_str()
    );
    return false;
}

bool VerifyPeerCertificate(ClientState* state, const QUIC_BUFFER* certificate) {
    if (state == nullptr || certificate == nullptr || certificate->Buffer == nullptr || certificate->Length == 0) {
        __android_log_print(
            ANDROID_LOG_ERROR,
            kLogTag,
            "VerifyPeerCertificate: result=false, reason=invalid_certificate_buffer"
        );
        return false;
    }
    const auto digest = Sha256(certificate->Buffer, certificate->Length);
    const bool matches = digest == state->expectedFingerprint;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->certificateVerified = matches;
        state->certificateMismatch = !matches;
    }
    __android_log_print(
        matches ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "VerifyPeerCertificate: certificate_length=%u, fingerprint_match=%s",
        certificate->Length,
        matches ? "true" : "false"
    );
    return matches;
}

QUIC_STATUS QUIC_API ConnectionCallback(HQUIC connection, void* context, QUIC_CONNECTION_EVENT* event) {
    auto* state = static_cast<ClientState*>(context);
    if (state == nullptr || event == nullptr) {
        return QUIC_STATUS_INVALID_PARAMETER;
    }

    __android_log_print(
        ANDROID_LOG_DEBUG,
        kLogTag,
        "ConnectionCallback: event_type=%u",
        static_cast<uint32_t>(event->Type)
    );

    switch (event->Type) {
        case QUIC_CONNECTION_EVENT_PEER_CERTIFICATE_RECEIVED: {
            const auto* certificate = reinterpret_cast<const QUIC_BUFFER*>(event->PEER_CERTIFICATE_RECEIVED.Certificate);
            __android_log_print(
                ANDROID_LOG_DEBUG,
                kLogTag,
                "ConnectionCallback: peer certificate received, certificate_present=%s",
                certificate != nullptr ? "true" : "false"
            );
            if (!VerifyPeerCertificate(state, certificate)) {
                __android_log_print(ANDROID_LOG_ERROR, kLogTag, "peer certificate fingerprint mismatch for %s:%u", state->host.c_str(), state->port);
                return QUIC_STATUS_INVALID_PARAMETER;
            }
            __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "ConnectionCallback: peer certificate verification succeeded");
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_CONNECTION_EVENT_CONNECTED: {
            ClientConnectionState previousState;
            {
                std::lock_guard<std::mutex> lock(state->mutex);
                previousState = state->state;
                state->state = ClientConnectionState::Connected;
            }
            __android_log_print(
                ANDROID_LOG_DEBUG,
                kLogTag,
                "ConnectionCallback: state %s -> %s",
                ClientConnectionStateName(previousState),
                ClientConnectionStateName(ClientConnectionState::Connected)
            );
            OpenControlStream(state, connection);
            state->condition.notify_all();
            NotifyKotlinState(state, "CONNECTED");
            __android_log_print(ANDROID_LOG_INFO, kLogTag, "msquic connected to %s:%u", state->host.c_str(), state->port);
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_CONNECTION_EVENT_SHUTDOWN_INITIATED_BY_TRANSPORT:
        case QUIC_CONNECTION_EVENT_SHUTDOWN_INITIATED_BY_PEER: {
            ClientConnectionState previousState;
            ClientConnectionState nextState;
            {
                std::lock_guard<std::mutex> lock(state->mutex);
                previousState = state->state;
                if (state->state != ClientConnectionState::Connected) {
                    state->state = ClientConnectionState::Failed;
                }
                nextState = state->state;
            }
            // The status is what actually says why the transport gave up — an
            // idle timeout, a protocol error, a buffer limit all look identical
            // without it.
            if (event->Type == QUIC_CONNECTION_EVENT_SHUTDOWN_INITIATED_BY_TRANSPORT) {
                __android_log_print(
                    ANDROID_LOG_ERROR, kLogTag,
                    "transport shutdown status=%s errorCode=%llu",
                    StatusHex(event->SHUTDOWN_INITIATED_BY_TRANSPORT.Status).c_str(),
                    static_cast<unsigned long long>(event->SHUTDOWN_INITIATED_BY_TRANSPORT.ErrorCode));
            }
            __android_log_print(
                nextState == ClientConnectionState::Failed ? ANDROID_LOG_ERROR : ANDROID_LOG_DEBUG,
                kLogTag,
                "ConnectionCallback: shutdown initiated event_type=%u, state %s -> %s",
                static_cast<uint32_t>(event->Type),
                ClientConnectionStateName(previousState),
                ClientConnectionStateName(nextState)
            );
            state->condition.notify_all();
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_CONNECTION_EVENT_SHUTDOWN_COMPLETE: {
            /*
             * 연결 닫기 소유권
             *
             * 변경 전 정책 - closed 표시가 없을 때만 여기서 닫고, 표시와 상관없이 connection 을 비웠다. 앱이 끊는 도중
             *   (closed 를 세운 뒤 connection 을 가져가기 전) 상대도 끊으면 양쪽 모두 닫지 않아, 남은 연결을 기다리는
             *   RegistrationClose 가 끝나지 않았다. 그 뒤 연결 정리 스레드가 계속 남았다.
             * 변경 후 정책 - 뮤텍스 안에서 connection 을 비운 쪽이 닫는다. CloseMsQuicHandles 도 같은 규칙이다.
             * 변경 이유 - msquic 계약: ConnectionClose 는 핸들마다 정확히 한 번.
             * 영향 범위 - 앱과 상대가 거의 동시에 끊을 때. 나머지는 전과 같다.
             */
            bool closeConnection = false;
            ClientConnectionState previousState;
            ClientConnectionState nextState;
            {
                std::lock_guard<std::mutex> lock(state->mutex);
                previousState = state->state;
                state->controlStream = nullptr;
                closeConnection = state->connection != nullptr;
                state->connection = nullptr;
                if (closeConnection && state->pinnedHandles.count(connection) > 0) {
                    // 지금 이 연결에 스트림을 여는 스레드가 있다. 그쪽이 놓으면서 닫는다(HandlePin).
                    state->deferredConnectionCloses.insert(connection);
                    closeConnection = false;
                }
                state->state = event->SHUTDOWN_COMPLETE.HandshakeCompleted
                    ? ClientConnectionState::Disconnected
                    : ClientConnectionState::Failed;
                nextState = state->state;
            }
            __android_log_print(
                nextState == ClientConnectionState::Failed ? ANDROID_LOG_ERROR : ANDROID_LOG_DEBUG,
                kLogTag,
                "ConnectionCallback: shutdown complete, handshake_completed=%s, state %s -> %s",
                event->SHUTDOWN_COMPLETE.HandshakeCompleted ? "true" : "false",
                ClientConnectionStateName(previousState),
                ClientConnectionStateName(nextState)
            );
            if (closeConnection && state->api != nullptr) {
                state->api->ConnectionClose(connection);
            }
            state->condition.notify_all();
            NotifyKotlinState(state, event->SHUTDOWN_COMPLETE.HandshakeCompleted ? "DISCONNECTED" : "FAILED");
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_CONNECTION_EVENT_PEER_STREAM_STARTED: {
            HQUIC peerStream = event->PEER_STREAM_STARTED.Stream;
            // Unidirectional means video: the host only ever opens one of those,
            // and it never expects a reply on it. Control stays bidirectional.
            if ((event->PEER_STREAM_STARTED.Flags & QUIC_STREAM_OPEN_FLAG_UNIDIRECTIONAL) != 0) {
                state->api->SetCallbackHandler(peerStream, reinterpret_cast<void*>(StreamCallback), state);
                {
                    std::lock_guard<std::mutex> lock(state->mutex);
                    state->liveStreams.insert(peerStream);
                    state->videoStream = peerStream;
                    state->videoReceiveBuffer.clear();
                }
                __android_log_print(ANDROID_LOG_INFO, kLogTag, "accepted peer video stream");
                return QUIC_STATUS_SUCCESS;
            }
            // Bidirectional: control or file. The two are indistinguishable at
            // accept time (the UNIDIRECTIONAL bit is all the flags carry), so
            // classify on the first byte in the StreamCallback RECEIVE handler.
            state->api->SetCallbackHandler(peerStream, reinterpret_cast<void*>(StreamCallback), state);
            {
                std::lock_guard<std::mutex> lock(state->mutex);
                state->liveStreams.insert(peerStream);
                state->streamChannels[peerStream] = ClientState::StreamChannel::Unknown;
            }
            __android_log_print(ANDROID_LOG_INFO, kLogTag, "accepted peer bidi stream (unclassified)");
            return QUIC_STATUS_SUCCESS;
        }
        case QUIC_CONNECTION_EVENT_DATAGRAM_RECEIVED:
            return HandleVideoDatagramReceived(state, event);
        default:
            return QUIC_STATUS_SUCCESS;
    }
}

bool IsLikelyIPv4Literal(const std::string& host) {
    int dots = 0;
    int value = 0;
    int digits = 0;
    for (unsigned char ch : host) {
        if (std::isdigit(ch) != 0) {
            value = value * 10 + (ch - '0');
            if (value > 255) {
                return false;
            }
            ++digits;
            continue;
        }
        if (ch == '.' && digits > 0) {
            ++dots;
            value = 0;
            digits = 0;
            continue;
        }
        return false;
    }
    return dots == 3 && digits > 0;
}

QUIC_ADDRESS_FAMILY AddressFamilyForHost(const std::string& host) {
    if (IsLikelyIPv4Literal(host)) {
        return QUIC_ADDRESS_FAMILY_INET;
    }
    if (host.find(':') != std::string::npos) {
        return QUIC_ADDRESS_FAMILY_INET6;
    }
    return QUIC_ADDRESS_FAMILY_UNSPEC;
}

bool OpenConnection(ClientState* state) {
    // Default reason for every early bail-out below; the wait block at the end
    // overwrites it with a more specific one when the handshake actually ran.
    SetConnectErrorReason("msquic_init_failed");
    __android_log_print(
        ANDROID_LOG_DEBUG,
        kLogTag,
        "OpenConnection: starting host=%s, port=%u, timeout=%llds",
        state->host.c_str(),
        state->port,
        static_cast<long long>(kConnectTimeout.count())
    );

    __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "OpenConnection: calling MsQuicOpenVersion(%u)", kApiVersion);
    QUIC_STATUS status = MsQuicOpenVersion(kApiVersion, reinterpret_cast<const void**>(&state->api));
    __android_log_print(
        status == QUIC_STATUS_SUCCESS ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "OpenConnection: MsQuicOpenVersion(%u) status=%s, api_present=%s",
        kApiVersion,
        StatusHex(status).c_str(),
        state->api != nullptr ? "true" : "false"
    );
    const QUIC_STATUS openStatus = status;
    if (!EnsureSuccess(openStatus, "MsQuicOpenVersion(2)") || state->api == nullptr) {
        __android_log_print(
            ANDROID_LOG_ERROR,
            kLogTag,
            "OpenConnection: FAILURE reason=MsQuicOpenVersion status=%s api_present=%s",
            StatusHex(openStatus).c_str(),
            state->api != nullptr ? "true" : "false"
        );
        return false;
    }

    const QUIC_REGISTRATION_CONFIG registrationConfig{
        "BeamLinkAndroidClient",
        QUIC_EXECUTION_PROFILE_LOW_LATENCY,
    };
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "OpenConnection: calling RegistrationOpen");
    status = state->api->RegistrationOpen(&registrationConfig, &state->registration);
    __android_log_print(
        status == QUIC_STATUS_SUCCESS ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "OpenConnection: RegistrationOpen status=%s, registration=%p",
        StatusHex(status).c_str(),
        state->registration
    );
    if (!EnsureSuccess(status, "RegistrationOpen")) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "OpenConnection: FAILURE reason=RegistrationOpen status=%s", StatusHex(status).c_str());
        return false;
    }

    QUIC_SETTINGS settings{};
    settings.IsSet.DatagramReceiveEnabled = TRUE;
    settings.DatagramReceiveEnabled = TRUE;
    settings.IsSet.PeerBidiStreamCount = TRUE;
    // Two bidirectional streams are accepted from the host: the control stream
    // and a dedicated file-transfer stream. Without the second slot the host's
    // file stream is rejected with QUIC_STATUS_STREAM_LIMIT_REACHED.
    settings.PeerBidiStreamCount = 8;
    // The host opens one unidirectional stream for video. Without this it
    // cannot, and video would never start.
    settings.IsSet.PeerUnidiStreamCount = TRUE;
    settings.PeerUnidiStreamCount = 1;
    settings.IsSet.HandshakeIdleTimeoutMs = TRUE;
    settings.HandshakeIdleTimeoutMs = static_cast<uint64_t>(std::chrono::duration_cast<std::chrono::milliseconds>(kConnectTimeout).count());
    // A long upload sends steadily but receives almost nothing, and msquic's
    // default 30s idle timeout counts that as a dead connection — every large
    // upload died at roughly the same 35-40s mark. Keepalives keep traffic
    // flowing both ways, and the longer idle window tolerates a stalled link.
    settings.IsSet.KeepAliveIntervalMs = TRUE;
    settings.KeepAliveIntervalMs = 1'000;
    settings.IsSet.IdleTimeoutMs = TRUE;
    settings.IdleTimeoutMs = 300'000;
    /*
     * 변경 전 정책 - MaximumMtu를 정하지 않아 msquic 기본값 1500까지 경로 탐색을 했다.
     * 변경 후 정책 - Mac과 같이 1280으로 묶는다.
     * 변경 이유 - Tailscale MTU가 1280이다. 양쪽 상한을 같게 두어 어느 쪽 빌드가 먼저
     *   올라가도 그 방향의 패킷이 조각나지 않는다.
     * 영향 범위 - 이 앱의 모든 QUIC 연결. 영상·파일은 패킷당 페이로드만 줄어든다.
     */
    settings.IsSet.MaximumMtu = TRUE;
    settings.MaximumMtu = 1280;
    // Room for msquic to hold a large upload in flight without stalling the
    // sender. The defaults are sized for interactive traffic and made a bulk
    // transfer wait on flow control long before the link was busy.
    settings.IsSet.ConnFlowControlWindow = TRUE;
    settings.ConnFlowControlWindow = 64 * 1024 * 1024;
    settings.IsSet.StreamRecvWindowDefault = TRUE;
    settings.StreamRecvWindowDefault = 16 * 1024 * 1024;
    /*
     * 변경 전 정책 - 혼잡 제어를 정하지 않아 msquic 기본값 CUBIC을 썼다.
     * 변경 후 정책 - Mac과 같이 BBR을 쓴다. QUIC_CONGESTION_CONTROL_ALGORITHM_BBR(= 1)은 헤더에서
     *   QUIC_API_ENABLE_PREVIEW_FEATURES 안에 있어 여기서는 보이지 않지만, 코어는 그 매크로를 켜고
     *   빌드된다(core/precomp.h). 코어가 모르는 값이면 CUBIC으로 돌아간다.
     * 변경 이유 - 손실이 섞인 Wi-Fi·셀룰러·Tailscale에서 CUBIC은 창을 크게 줄여 송신이 들쭉날쭉했다
     *   (airhand와 같은 선택, 2026-11-10).
     * 영향 범위 - 폰이 보내는 쪽(입력·제어·FRAME_ACK·파일 올리기). 영상은 Mac 설정을 따른다.
     */
    constexpr uint16_t kCongestionControlBbr = 1;
    settings.IsSet.CongestionControlAlgorithm = TRUE;
    settings.CongestionControlAlgorithm = kCongestionControlBbr;
    // No idle-timeout or keepalive override here. A 10s idle timeout on both
    // ends turned any brief stall into a transport shutdown, which the client
    // then auto-reconnected from — and every reconnect resets the control
    // stream and restarts capture, so input was lost and the picture kept
    // rebuilding. msquic's defaults are what this session was stable on.

    QUIC_BUFFER alpn{
        static_cast<uint32_t>(std::strlen(kAlpn)),
        reinterpret_cast<uint8_t*>(const_cast<char*>(kAlpn)),
    };
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "OpenConnection: calling ConfigurationOpen alpn=%s", kAlpn);
    status = state->api->ConfigurationOpen(
        state->registration,
        &alpn,
        1,
        &settings,
        sizeof(settings),
        nullptr,
        &state->configuration
    );
    __android_log_print(
        status == QUIC_STATUS_SUCCESS ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "OpenConnection: ConfigurationOpen status=%s, configuration=%p",
        StatusHex(status).c_str(),
        state->configuration
    );
    if (!EnsureSuccess(status, "ConfigurationOpen")) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "OpenConnection: FAILURE reason=ConfigurationOpen status=%s", StatusHex(status).c_str());
        return false;
    }

    QUIC_CREDENTIAL_CONFIG credential{};
    credential.Type = QUIC_CREDENTIAL_TYPE_NONE;
    credential.Flags = QUIC_CREDENTIAL_FLAG_CLIENT |
        QUIC_CREDENTIAL_FLAG_NO_CERTIFICATE_VALIDATION |
        QUIC_CREDENTIAL_FLAG_INDICATE_CERTIFICATE_RECEIVED |
        QUIC_CREDENTIAL_FLAG_USE_PORTABLE_CERTIFICATES;
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "OpenConnection: calling ConfigurationLoadCredential");
    status = state->api->ConfigurationLoadCredential(state->configuration, &credential);
    __android_log_print(
        status == QUIC_STATUS_SUCCESS ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "OpenConnection: ConfigurationLoadCredential status=%s",
        StatusHex(status).c_str()
    );
    if (!EnsureSuccess(status, "ConfigurationLoadCredential")) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "OpenConnection: FAILURE reason=ConfigurationLoadCredential status=%s", StatusHex(status).c_str());
        return false;
    }

    __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "OpenConnection: calling ConnectionOpen");
    status = state->api->ConnectionOpen(state->registration, ConnectionCallback, state, &state->connection);
    __android_log_print(
        status == QUIC_STATUS_SUCCESS ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "OpenConnection: ConnectionOpen status=%s, connection=%p",
        StatusHex(status).c_str(),
        state->connection
    );
    if (!EnsureSuccess(status, "ConnectionOpen")) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "OpenConnection: FAILURE reason=ConnectionOpen status=%s", StatusHex(status).c_str());
        return false;
    }

    const QUIC_ADDRESS_FAMILY addressFamily = AddressFamilyForHost(state->host);
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "OpenConnection: calling ConnectionStart host=%s, port=%u, family=%d", state->host.c_str(), state->port, static_cast<int>(addressFamily));
    status = state->api->ConnectionStart(
        state->connection,
        state->configuration,
        addressFamily,
        state->host.c_str(),
        state->port
    );
    __android_log_print(
        (status == QUIC_STATUS_SUCCESS || status == QUIC_STATUS_PENDING) ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "OpenConnection: ConnectionStart status=%s, pending=%s",
        StatusHex(status).c_str(),
        status == QUIC_STATUS_PENDING ? "true" : "false"
    );
    if (!EnsureSuccess(status, "ConnectionStart")) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "OpenConnection: FAILURE reason=ConnectionStart status=%s", StatusHex(status).c_str());
        return false;
    }

    std::unique_lock<std::mutex> lock(state->mutex);
    __android_log_print(
        ANDROID_LOG_DEBUG,
        kLogTag,
        "OpenConnection: waiting for connection timeout=%llds",
        static_cast<long long>(kConnectTimeout.count())
    );
    const bool completed = state->condition.wait_for(lock, kConnectTimeout, [state] {
        return state->state == ClientConnectionState::Connected || state->state == ClientConnectionState::Failed;
    });
    const ClientConnectionState finalState = state->state;
    const bool certificateVerified = state->certificateVerified;
    const bool certificateMismatch = state->certificateMismatch;
    const bool success = completed && finalState == ClientConnectionState::Connected && certificateVerified;
    __android_log_print(
        success ? ANDROID_LOG_DEBUG : ANDROID_LOG_ERROR,
        kLogTag,
        "OpenConnection: wait completed=%s, state=%s, certificateVerified=%s",
        completed ? "true" : "false",
        ClientConnectionStateName(finalState),
        certificateVerified ? "true" : "false"
    );
    if (!success) {
        const char* reason;
        if (certificateMismatch) {
            reason = "pin_mismatch";
        } else if (!completed) {
            reason = "timeout";
        } else if (finalState != ClientConnectionState::Connected) {
            reason = "connection_failed";
        } else {
            reason = "certificate_not_verified";
        }
        SetConnectErrorReason(reason);
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "OpenConnection: FAILURE reason=%s", reason);
    } else {
        __android_log_print(ANDROID_LOG_DEBUG, kLogTag, "OpenConnection: SUCCESS");
    }
    return success;
}
#endif
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeConnect(
    JNIEnv* env,
    jobject thiz,
    jstring host,
    jint port,
    jstring fingerprint
) {
#if BEAMLINK_HAS_MSQUIC_HEADERS
    if (host == nullptr || fingerprint == nullptr || port <= 0 || port > 65535) {
        return 0;
    }

    auto state = std::make_unique<ClientState>(
        JStringToString(env, host),
        static_cast<uint16_t>(port),
        JStringToString(env, fingerprint)
    );

    SetConnectErrorReason("");
    if (!ParseFingerprint(state->fingerprint, state->expectedFingerprint)) {
        SetConnectErrorReason("invalid_fingerprint");
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "invalid SHA-256 fingerprint pin");
        return 0;
    }
    if (env->GetJavaVM(&state->javaVm) != JNI_OK) {
        return 0;
    }
    state->clientRef = env->NewGlobalRef(thiz);
    if (state->clientRef == nullptr) {
        return 0;
    }
    jclass transportStateClass = env->FindClass("com/getbeamlink/transport/TransportState");
    if (transportStateClass == nullptr) {
        env->ExceptionClear();
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "TransportState class not found");
    } else {
        state->transportStateClass = static_cast<jclass>(env->NewGlobalRef(transportStateClass));
        env->DeleteLocalRef(transportStateClass);
    }

    __android_log_print(
        ANDROID_LOG_INFO,
        kLogTag,
        "starting msquic %s connection to %s:%u with manual fingerprint pin",
        MSQUIC_VERSION,
        state->host.c_str(),
        state->port
    );

    if (!OpenConnection(state.get())) {
        NotifyKotlinState(state.get(), "FAILED");
        CloseMsQuicHandles(state.get());
        env->DeleteGlobalRef(state->clientRef);
        state->clientRef = nullptr;
        if (state->transportStateClass != nullptr) {
            env->DeleteGlobalRef(state->transportStateClass);
            state->transportStateClass = nullptr;
        }
        return 0;
    }

    return reinterpret_cast<jlong>(state.release());
#else
    __android_log_print(ANDROID_LOG_ERROR, kLogTag, "msquic headers are unavailable; run scripts/fetch-msquic.sh");
    return 0;
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeConnectErrorReason(
    JNIEnv* env,
    jobject /* thiz */
) {
    return env->NewStringUTF(GetConnectErrorReason().c_str());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeSendControl(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jbyteArray payload
) {
    if (handle == 0 || payload == nullptr) {
        return -1;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
    const jsize size = env->GetArrayLength(payload);
    if (size < 4) {
        return -2;
    }

    std::vector<uint8_t> bytes(static_cast<size_t>(size));
    env->GetByteArrayRegion(payload, 0, size, reinterpret_cast<jbyte*>(bytes.data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return -1;
    }

#if BEAMLINK_HAS_MSQUIC_HEADERS
    if (!ValidateControlFrame(bytes.data(), bytes.size())) {
        return -2;
    }

    const QUIC_API_TABLE* api = nullptr;
    HQUIC stream = nullptr;
    HQUIC connection = nullptr;
    HandlePin pin(state);
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        api = state->api;
        stream = state->controlStream;
        connection = state->connection;
        if (api == nullptr || connection == nullptr || state->closed.load()) {
            return -3;
        }
        pin.PinLocked(stream != nullptr ? stream : connection);
    }
    if (stream == nullptr) {
        if (!OpenControlStream(state, connection)) {
            return -3;
        }
        std::lock_guard<std::mutex> lock(state->mutex);
        stream = state->controlStream;
        if (stream == nullptr) {
            return -3;
        }
        pin.PinLocked(stream);
    }

    auto sendContext = std::make_unique<SendContext>(std::move(bytes));
    if (kVerboseControlSendLogs) {
        __android_log_print(ANDROID_LOG_INFO, kLogTag, "{\"event\":\"beamlink_msquic_control_send_stream_selected\",\"bytes\":\"%zu\"}", sendContext->bytes.size());
    }
    const QUIC_STATUS status = api->StreamSend(
        stream,
        &sendContext->buffer,
        1,
        QUIC_SEND_FLAG_NONE,
        sendContext.get()
    );
    if (!EnsureSuccess(status, "StreamSend(control)")) {
        return -4;
    }
    if (kVerboseControlSendLogs) {
        __android_log_print(ANDROID_LOG_INFO, kLogTag, "{\"event\":\"beamlink_msquic_control_send_submitted\"}");
    }
    sendContext.release();
    return 0;
#else
    return -3;
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeOpenFileStream(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (handle == 0) {
        return -1;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
#if BEAMLINK_HAS_MSQUIC_HEADERS
    HQUIC connection = nullptr;
    HandlePin pin(state);
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        connection = state->connection;
        if (state->api == nullptr || connection == nullptr || state->closed.load()) {
            return -3;
        }
        if (state->fileStream != nullptr) {
            return -5; // a file stream is already open
        }
        pin.PinLocked(connection);
    }

    HQUIC stream = nullptr;
    QUIC_STATUS status = state->api->StreamOpen(connection, QUIC_STREAM_OPEN_FLAG_NONE, StreamCallback, state, &stream);
    if (!EnsureSuccess(status, "StreamOpen(file)")) {
        return -4;
    }
    // We opened this stream, so it is already a file channel on our side.
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->liveStreams.insert(stream);
        state->streamChannels[stream] = ClientState::StreamChannel::File;
        state->fileStream = stream;
        state->fileStreamReady = false;
        state->fileReceiveBuffer.clear();
    }
    status = state->api->StreamStart(stream, QUIC_STREAM_START_FLAG_IMMEDIATE);
    if (!EnsureSuccess(status, "StreamStart(file)")) {
        {
            std::lock_guard<std::mutex> lock(state->mutex);
            state->streamChannels.erase(stream);
            if (state->fileStream == stream) {
                state->fileStream = nullptr;
            }
        }
        // 뮤텍스 밖에서, 한 번만(CloseStreamOnce).
        CloseStreamOnce(state, stream);
        return -4;
    }
    return 0;
#else
    return -3;
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeSendChannelTag(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jbyte tag
) {
    if (handle == 0) {
        return -1;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
#if BEAMLINK_HAS_MSQUIC_HEADERS
    const QUIC_API_TABLE* api = nullptr;
    HQUIC stream = nullptr;
    HandlePin pin(state);
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        api = state->api;
        stream = state->fileStream;
        if (api == nullptr || stream == nullptr || state->closed.load()) {
            return -3;
        }
        pin.PinLocked(stream);
    }
    auto sendContext = std::make_unique<SendContext>(std::vector<uint8_t>{static_cast<uint8_t>(tag)});
    const QUIC_STATUS status = api->StreamSend(stream, &sendContext->buffer, 1, QUIC_SEND_FLAG_NONE, sendContext.get());
    if (!EnsureSuccess(status, "StreamSend(file_tag)")) {
        return -4;
    }
    sendContext.release();
    return 0;
#else
    return -3;
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeSendFileChunk(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jbyteArray payload
) {
    if (handle == 0 || payload == nullptr) {
        return -1;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
    const jsize size = env->GetArrayLength(payload);
    if (size <= 0) {
        return -2;
    }
    std::vector<uint8_t> bytes(static_cast<size_t>(size));
    env->GetByteArrayRegion(payload, 0, size, reinterpret_cast<jbyte*>(bytes.data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return -1;
    }
#if BEAMLINK_HAS_MSQUIC_HEADERS
    const QUIC_API_TABLE* api = nullptr;
    HQUIC stream = nullptr;
    HandlePin pin(state);
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        api = state->api;
        stream = state->fileStream;
        if (api == nullptr || stream == nullptr || state->closed.load()) {
            return -3;
        }
        pin.PinLocked(stream);
    }
    // No pacing here: chunks go to msquic as fast as they can be read, and its
    // own congestion control decides what actually leaves the device. The idle
    // timeout that used to kill long uploads is handled by the keepalive on the
    // connection, which is where it belongs — throttling the sender to work
    // around it only made uploads slow.
    auto sendContext = std::make_unique<SendContext>(std::move(bytes));
    sendContext->isFileChunk = true;
    state->pendingFileSends.fetch_add(1, std::memory_order_relaxed);
    const QUIC_STATUS status = api->StreamSend(stream, &sendContext->buffer, 1, QUIC_SEND_FLAG_NONE, sendContext.get());
    if (!EnsureSuccess(status, "StreamSend(file)")) {
        state->pendingFileSends.fetch_sub(1, std::memory_order_relaxed);
        state->fileSendCondition.notify_all();
        return -4;
    }
    sendContext.release();
    return 0;
#else
    return -3;
#endif
}

/** Chunks still in flight; Kotlin throttles the upload against this. */
extern "C" JNIEXPORT jint JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativePendingFileSends(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (handle == 0) {
        return 0;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
    return static_cast<jint>(state->pendingFileSends.load(std::memory_order_relaxed));
}

/** Payload bytes msquic has finished sending — what the progress bar tracks. */
extern "C" JNIEXPORT jlong JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeFileBytesSent(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (handle == 0) {
        return 0;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
    return static_cast<jlong>(state->fileBytesAcknowledged.load(std::memory_order_relaxed));
}

/** Zeroes the sent-byte counter at the start of each upload. */
extern "C" JNIEXPORT void JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeResetFileBytesSent(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (handle == 0) {
        return;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
    state->fileBytesAcknowledged.store(0, std::memory_order_relaxed);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeSendDatagram(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jbyteArray payload
) {
    if (handle == 0 || payload == nullptr) {
        return -1;
    }
    auto* state = reinterpret_cast<ClientState*>(handle);
    std::lock_guard<std::mutex> lock(state->mutex);
    const jsize size = env->GetArrayLength(payload);
    return size >= 44 ? 0 : -2;
}

extern "C" JNIEXPORT void JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeShutdownGraceful(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* state = reinterpret_cast<ClientState*>(handle);
    if (state == nullptr) {
        return;
    }
#if BEAMLINK_HAS_MSQUIC_HEADERS
    // Graceful shutdown flushes queued stream data (the DISCONNECT control
    // message) before the connection goes away. ConnectionClose on its own
    // discards it, so the host only ever saw a transport shutdown and could not
    // tell an intentional disconnect from a dropped link.
    std::lock_guard<std::mutex> lock(state->mutex);
    if (state->api != nullptr && state->connection != nullptr && !state->closed.load()) {
        state->api->ConnectionShutdown(state->connection, QUIC_CONNECTION_SHUTDOWN_FLAG_NONE, 0);
    }
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_getbeamlink_transport_MsQuicClient_nativeDisconnect(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    auto* state = reinterpret_cast<ClientState*>(handle);
    if (state == nullptr) {
        return;
    }
#if BEAMLINK_HAS_MSQUIC_HEADERS
    CloseMsQuicHandles(state);
#endif
    if (state->clientRef != nullptr) {
        env->DeleteGlobalRef(state->clientRef);
        state->clientRef = nullptr;
    }
    if (state->transportStateClass != nullptr) {
        env->DeleteGlobalRef(state->transportStateClass);
        state->transportStateClass = nullptr;
    }
    delete state;
}
