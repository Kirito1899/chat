-dontwarn org.bouncycastle.**
-keepclassmembers class dev.securemessenger.shared.** { <fields>; }

-keep,includedescriptorclasses class org.webrtc.** { *; }
-keep,includedescriptorclasses class org.jni_zero.** { *; }
-dontwarn org.jni_zero.JniZeroJni
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }

# JNI resolves concrete store classes and their original method descriptors.
-keep,includedescriptorclasses class * implements org.signal.libsignal.protocol.state.SignalProtocolStore {
    *;
}
