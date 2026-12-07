package com.bnyro.wallpaper.sync.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NurvaMemberPolicyTest {

    @Test
    fun ownerCanRemoveAdminEditorAndViewer() {
        listOf("admin", "editor", "viewer").forEach { role ->
            assertTrue(
                "Owner should remove $role",
                canRemoveNurvaMember("owner", role, false)
            )
        }
    }

    @Test
    fun ownerCannotRemoveOwner() {
        assertFalse(
            canRemoveNurvaMember("owner", "owner", false)
        )
    }

    @Test
    fun adminCanRemoveEditorAndViewer() {
        listOf("editor", "viewer").forEach { role ->
            assertTrue(
                "Admin should remove $role",
                canRemoveNurvaMember("admin", role, false)
            )
        }
    }

    @Test
    fun adminCannotRemoveAdminOrOwner() {
        listOf("admin", "owner").forEach { role ->
            assertFalse(
                "Admin must not remove $role",
                canRemoveNurvaMember("admin", role, false)
            )
        }
    }

    @Test
    fun editorsAndViewersCannotRemoveMembers() {
        listOf("editor", "viewer", null).forEach { role ->
            assertFalse(
                canRemoveNurvaMember(role, "viewer", false)
            )
        }
    }

    @Test
    fun nobodyCanRemoveThemselves() {
        listOf("owner", "admin", "editor", "viewer").forEach { role ->
            assertFalse(
                canRemoveNurvaMember(role, "viewer", true)
            )
        }
    }
}
