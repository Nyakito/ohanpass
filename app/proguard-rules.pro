# The vault's JSON classes are read and written by kotlinx.serialization.
-keepclassmembers @kotlinx.serialization.Serializable class com.ohansoftwares.ohanpass.core.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.ohansoftwares.ohanpass.core.**$$serializer { *; }
# Bouncy Castle's Argon2 only; the rest of it is removed.
-dontwarn org.bouncycastle.**
