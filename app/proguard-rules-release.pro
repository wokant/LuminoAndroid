# Kotlin sequence facade has package-private superclass members. Keep the
# original package for that class while preserving normal shrinking/obfuscation.
-keeppackagenames kotlin.sequences.SequencesKt___SequencesJvmKt
