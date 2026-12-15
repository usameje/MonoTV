plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose.compiler) apply false
}

extra["uiSharedVersion"] = "0.1.0"
