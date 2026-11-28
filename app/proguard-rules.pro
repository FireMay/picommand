# JSch lädt Verschlüsselungs-/Kex-Klassen per Reflection anhand von Namen
-keep class com.jcraft.jsch.** { *; }
# Bouncy Castle (von JSch für ed25519/curve25519 genutzt)
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.math.ec.rfc7748.** { *; }
-keep class org.bouncycastle.math.ec.rfc8032.** { *; }

# Optionale Abhängigkeiten von JSch/Tink, die auf Android nicht vorhanden sind
-dontwarn org.apache.logging.log4j.**
-dontwarn org.slf4j.**
-dontwarn com.sun.jna.**
-dontwarn org.newsclub.**
-dontwarn org.ietf.jgss.**
-dontwarn javax.naming.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.bouncycastle.**
-dontwarn com.jcraft.jsch.**
-ignorewarnings

# QR-Scanner
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
