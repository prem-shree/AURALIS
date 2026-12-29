# Report readable stack traces: the project is open source, so hiding names gains nothing.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Found by name from native code.
-keepclasseswithmembernames class * {
    native <methods>;
}
