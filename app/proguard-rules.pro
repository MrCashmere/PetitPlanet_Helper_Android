# rememberSaveable uses Java serialization for these models, including Destination's Page enum.
-keep,includedescriptorclasses class com.cashmere.svt.Destination implements java.io.Serializable { *; }
-keep,includedescriptorclasses class com.cashmere.svt.model.GuideFilter implements java.io.Serializable { *; }
-keep enum com.cashmere.svt.model.Page { *; }

# Keep JS bridge methods exposed to manual captcha pages.
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preferences DataStore's protobuf schema looks up generated message fields by name.
-keepclassmembers class androidx.datastore.preferences.** extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Guidebook streams its bundled assets through Gson's reader API.
-keep,allowoptimization class com.google.gson.stream.JsonReader { public *; }

# Backdrop's runtime shaders and Compose modifier elements and nodes.
-keep,allowoptimization class com.kyant.backdrop.**Shader* { *; }
-keep,allowoptimization class com.kyant.backdrop.** extends androidx.compose.ui.node.ModifierNodeElement { *; }
-keep,allowoptimization class com.kyant.backdrop.** extends androidx.compose.ui.Modifier$Node { *; }
