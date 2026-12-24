# ML Kit creates these classes by reflection, from their names in the manifest. Its own rules keep the classes but
# not their constructor, which R8 then removes.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
