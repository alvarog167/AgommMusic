# Solo optimizamos AndroidX/Compose y Kotlin. Todo lo demás se conserva intacto
# (NewPipeExtractor usa reflexión y JavaScript; mejor no tocarlo).
-keep class !androidx.**,!kotlin.**,!kotlinx.**,** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
# Sin renombrar: evita errores de acceso entre clases de librerías distintas
-dontobfuscate
-dontwarn **
