plugins {
    id("com.android.application") version "9.1.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
    // Reads app/google-services.json (FCM push for agent alerts).
    id("com.google.gms.google-services") version "4.5.0" apply false
}
