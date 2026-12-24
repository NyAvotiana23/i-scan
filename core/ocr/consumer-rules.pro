# ML Kit creates its registrars by reflection. The rule shipped by firebase-components keeps the classes only, and
# R8 in full mode then removes their constructors: every call to ML Kit fails, in the release build alone.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
}
