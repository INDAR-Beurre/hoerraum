-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
# JNA ships desktop AWT helpers that Android never calls.
-dontwarn java.awt.**
