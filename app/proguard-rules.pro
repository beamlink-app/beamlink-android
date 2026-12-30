# M1 shell release keep rules — R8 (minify/obfuscate/shrink) is ON for store
# builds (Play 난독화 요건). 아래 규칙은 "이름으로 찾아오는 호출자"만 고정한다:
# 정적 참조뿐인 코드는 R8이 알아서 처리하고, 여기서 더 keep하면 난독화율만
# 깎인다.

# === JNI (app/src/main/cpp/msquic_jni.cpp) ==================================
# libbeamlink_msquic.so가 Java_com_getbeamlink_transport_MsQuicClient_<method>
# 심볼로 네이티브 메서드를 찾고, C++→Java 콜백은 GetMethodID로 "이름"을 찾는다.
# 클래스명·메서드명이 바뀌면 UnsatisfiedLinkError/NoSuchMethodError로 죽는다.
-keep class com.getbeamlink.transport.MsQuicClient { native <methods>; }

# transition은 BaseTransport(TransportInterface.kt의 abstract class)에 선언돼
# 있고 C++가 clientClass(MsQuicClient)에서 상속 경로로 조회한다. 실제 선언
# 주체는 BaseTransport다 — 인터페이스가 아니라. R8이 메서드를 호출부로 인라인·
# 삭제하면 GetMethodID가 실패해 SIGABRT난다(2026-10-31 실기기 크래시:
# NoSuchMethodError MsQuicClient.transition(TransportState)).
-keepclassmembers class com.getbeamlink.transport.BaseTransport {
    void transition(com.getbeamlink.transport.TransportState);
}
-keepclassmembers class com.getbeamlink.transport.MsQuicClient {
    void transition(com.getbeamlink.transport.TransportState);
    void onNativeControlMessage(byte[]);
    void onNativeVideoDatagram(byte[]);
    void onNativeVideoStreamFrame(byte[]);
    void onNativeFileChunk(byte[]);
    void onNativeTerminalFrame(byte[]);
}

# GetMethodID 시그니처 문자열 "(Lcom/getbeamlink/transport/TransportState;)V"
# 에 FQCN이 박혀 있으므로 클래스명도 고정.
#
# 변경 전 정책 - 클래스 이름만 지켰다. R8이 상수 필드를 J, K, L…로 바꿔 C++의
#   GetStaticFieldID("DISCONNECTED")가 항상 실패했고, 끊김 알림이 Kotlin에 닿지 않았다.
#   디버그 빌드는 난독화가 없어 릴리스에서만 드러났다.
# 변경 후 정책 - 상수 이름도 고정한다.
# 변경 이유 - 연결이 죽어도 앱이 몰라 자동 재연결이 돌지 않고, 앱을 나갔다 와야 복구됐다
#   (2026-11-07 기기 로그와 dexdump로 확인).
# 영향 범위 - 릴리스 빌드의 TransportState 필드 이름만.
-keep class com.getbeamlink.transport.TransportState { *; }

# === 성격상 이름 의존이 남는 표준 패턴 (방어) ================================
-keepclassmembers enum com.getbeamlink.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
