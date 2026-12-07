package com.bnyro.wallpaper.sync.auth

internal fun canRemoveNurvaMember(
    requesterRole: String?,
    targetRole: String,
    isSelf: Boolean
): Boolean {
    if (isSelf) return false

    return when (requesterRole?.lowercase()) {
        "owner" -> targetRole.lowercase() != "owner"
        "admin" -> targetRole.lowercase() in setOf("editor", "viewer")
        else -> false
    }
}
