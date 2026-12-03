package com.chalaiden.app.ussd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimNumbersTest {
    /** Grameenphone's *2# reply, OnePlus, 2026-12-03; Teletalk's *551# answers the same way. */
    @Test fun readsTheNumberFromTheReply() {
        assertEquals("01302277488", SimNumbers.parse("MSISDN:8801302277488"))
        assertEquals("01302277488", SimNumbers.parse("Your number is +880 1302-277488. Thank you"))
        assertEquals("01302277488", SimNumbers.parse("01302277488"))
    }

    @Test fun findsNothingInAMenuOrTwoNumbers() {
        assertNull(SimNumbers.parse("1. My Offers\n2. Balance\n3. Internet"))
        assertNull(SimNumbers.parse("Call 01712345678 or 01812345678"))
        assertNull(SimNumbers.parse("Your balance is Tk 8801302277"))
    }
}
