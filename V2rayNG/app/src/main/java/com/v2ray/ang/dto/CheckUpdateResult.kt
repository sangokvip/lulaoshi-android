package com.v2ray.ang.dto

data class CheckUpdateResult(
    val hasUpdate: Boolean,
    val latestVersion: String? = null,
    val releaseNotes: String? = null,
    val downloadUrl: String? = null,
    val error: String? = null,
    val isPreRelease: Boolean = false,
    /** Plain (offset-stripped) latest versionCode, for dismiss tracking. */
    val latestCode: Int = 0,
    /** True when the installed version is below minVersionCode: the
     *  update prompt must not be dismissible. */
    val forceUpdate: Boolean = false
)