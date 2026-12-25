package com.lumera.app.youtube

import com.lumera.app.youtube.ui.AccountPart
import com.lumera.app.youtube.ui.accountParts
import org.junit.Assert.assertEquals
import org.junit.Test

/** Neon Tokyo OS: the account page's parts, and what a guest sees of them. */
class AccountPartsTest {
    @Test
    fun theOwnerHasAllFive() = assertEquals(AccountPart.values().toList(), accountParts(guest = false))

    @Test
    fun aGuestHasNoPhoneToLinkAndNoHistoryToClear() =
        assertEquals(listOf(AccountPart.Accounts, AccountPart.Playback, AccountPart.Skipping), accountParts(guest = true))
}
