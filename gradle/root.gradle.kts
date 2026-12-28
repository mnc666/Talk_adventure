// Shared plugin classpath for worktrees without a top-level build script.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
}
