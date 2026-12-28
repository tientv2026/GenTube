package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountInputTest {
    private val server = "https://gentube-sync.tientv.xyz"

    @Test fun validRegistration() {
        assertNull(validateAccountInput(server, "tien", "12345678", registering = true))
    }

    @Test fun serverMustBeHttpUrl() {
        assertEquals(AccountInputError.SERVER, validateAccountInput("", "tien", "12345678", true))
        assertEquals(AccountInputError.SERVER, validateAccountInput("gentube-sync.tientv.xyz", "tien", "12345678", false))
        assertEquals(AccountInputError.SERVER, validateAccountInput("ftp://x.y", "tien", "12345678", false))
        assertEquals(AccountInputError.SERVER, validateAccountInput("https://", "tien", "12345678", false))
        assertEquals(AccountInputError.SERVER, validateAccountInput("https://a b.c", "tien", "12345678", false))
        assertNull(validateAccountInput(" http://192.168.1.2:8790 ", "tien", "12345678", false))
    }

    @Test fun userMustNotBeBlank() {
        assertEquals(AccountInputError.USER, validateAccountInput(server, "  ", "12345678", false))
    }

    @Test fun shortPasswordOnlyBlocksRegistering() {
        assertEquals(AccountInputError.PASSWORD_SHORT, validateAccountInput(server, "tien", "1234567", true))
        assertNull(validateAccountInput(server, "tien", "1234567", false))
    }

    @Test fun passwordLengthCountsCharactersNotBytes() {
        assertNull(validateAccountInput(server, "tien", "mậtkhẩu8", true))
        assertEquals(AccountInputError.PASSWORD_SHORT, validateAccountInput(server, "tien", "mậtkhẩ", true))
    }

    @Test fun serverIsCheckedBeforeUser() {
        assertEquals(AccountInputError.SERVER, validateAccountInput("x", "", "", true))
    }

    @Test fun serverUrlParserRejectsQueryFragmentAndCredentials() {
        assertNull(parseServerUrl("https://h.example/?a=1"))
        assertNull(parseServerUrl("https://h.example/#x"))
        assertNull(parseServerUrl("https://u:p@h.example"))
        assertNull(parseServerUrl("not a url"))
    }

    @Test fun syncServerValueHasExactlyOneTrailingSlash() {
        assertEquals("https://h.example/", parseServerUrl(" https://h.example ")!!.toSyncServerValue())
        assertEquals("https://h.example/sub/", parseServerUrl("https://h.example/sub/")!!.toSyncServerValue())
    }

    // F6: signing in again to the same server must keep the stored address byte-for-byte,
    // because the owner of the kept queue is a hash of it
    @Test fun sameServerKeepsStoredValue_otherServerIsNormalized() {
        assertEquals("https://h.example", syncServerValueToStore(parseServerUrl("https://h.example/")!!, "https://h.example"))
        assertEquals("https://h.example/", syncServerValueToStore(parseServerUrl(" https://h.example ")!!, "https://h.example/"))
        assertEquals("https://o.example/", syncServerValueToStore(parseServerUrl("https://o.example")!!, "https://h.example"))
        assertEquals("https://h.example/", syncServerValueToStore(parseServerUrl("https://h.example")!!, "not a url"))
    }

    // B5: server messages (GenTube sync server, handlers.rs) map to translated copy
    @Test fun wrongCredentialsFromServer() {
        assertEquals(ServerAccountError.WRONG_CREDENTIALS, serverAccountError("invalid accountname or password"))
        assertEquals(ServerAccountError.WRONG_CREDENTIALS, serverAccountError("  Invalid AccountName or Password\n"))
    }

    @Test fun nameTakenFromServer() =
        assertEquals(ServerAccountError.NAME_TAKEN, serverAccountError("accountname already taken"))

    @Test fun pipedMessagesMapToo() {
        assertEquals(ServerAccountError.WRONG_CREDENTIALS, serverAccountError("Incorrect credentials!"))
        assertEquals(ServerAccountError.NAME_TAKEN, serverAccountError("The username you have used is already taken."))
    }

    @Test fun passwordTooShortFromServer() =
        assertEquals(ServerAccountError.PASSWORD_TOO_SHORT, serverAccountError("password too short (8 chars min)"))

    // NB1: exact texts from GenTube-sync/src/handlers.rs (PasswordBreached, RegistrationDisabled)
    @Test fun breachedPasswordFromServer() =
        assertEquals(ServerAccountError.PASSWORD_BREACHED, serverAccountError("password is included in a data breach"))

    @Test fun registrationDisabledFromServer() =
        assertEquals(ServerAccountError.REGISTRATION_DISABLED, serverAccountError("registration is disabled on this server"))

    @Test fun unknownOrEmptyServerMessage() {
        assertEquals(ServerAccountError.UNKNOWN, serverAccountError("internal database error"))
        assertEquals(ServerAccountError.UNKNOWN, serverAccountError(""))
        assertEquals(ServerAccountError.UNKNOWN, serverAccountError(null))
    }
}
