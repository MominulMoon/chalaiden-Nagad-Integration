package com.chalaiden.app.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ChargesTest {
    @Test fun halfTakaRoundsUp() = assertEquals(1_019L, Charges.withCashOutCharge(1_000, 185))
    @Test fun anyFractionRoundsUp() = assertEquals(510L, Charges.withCashOutCharge(500, 185)) // 9.25
    @Test fun wholeChargeStaysAsIs() = assertEquals(2_037L, Charges.withCashOutCharge(2_000, 185)) // 37.00
    @Test fun smallAmountStillPaysTheTaka() = assertEquals(11L, Charges.withCashOutCharge(10, 185)) // 0.185
    @Test fun followsTheRate() = assertEquals(1_015L, Charges.withCashOutCharge(1_000, 149)) // 14.90
}
