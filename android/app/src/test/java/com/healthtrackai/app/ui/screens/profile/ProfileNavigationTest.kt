package com.healthtrackai.app.ui.screens.profile

import com.healthtrackai.app.core.presentation.FoundationFeature
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileNavigationTest {
    @Test fun signedInAccountCardOpensAccountManagement() {
        assertEquals(FoundationFeature.Account, profileAccountDestination("Người dùng kiểm thử"))
        assertEquals(FoundationFeature.Account, profileAccountDestination(""))
    }
    @Test fun signedOutAccountCardOpensSignIn() {
        assertEquals(FoundationFeature.Auth, profileAccountDestination(null))
    }
}
