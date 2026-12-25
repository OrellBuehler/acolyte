package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountAiTest {
    @Test
    fun onlyCookieSessionsOfStaffMayApproveAiActions() {
        val staff = testAccount(Role.ADMIN, listOf("settings"))
        assertTrue(staff.aiApprovalsAvailable)
        assertFalse(testAccount(Role.MEMBER, listOf("ask")).aiApprovalsAvailable)
        val keyed = staff.copy(method = SignInMethod.API_KEY)
        assertFalse(keyed.aiApprovalsAvailable)
        assertFalse(keyed.usesCookies)
        assertFalse(staff.copy(held = listOf("ai_apps")).aiApprovalsAvailable)
    }
}
