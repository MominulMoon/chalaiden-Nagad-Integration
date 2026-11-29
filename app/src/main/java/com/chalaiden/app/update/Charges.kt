package com.chalaiden.app.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * bKash's cash out charge, for Send money's "Cash out charge": the sender covers what the other person will
 * pay an agent to cash the money out. bKash changes the rate now and then, so it isn't fixed in the app: it's
 * read from `config/charges.json` in the repository, as often as updates are checked. Like that check, the
 * request carries nothing about the phone. Offline, the last rate read stands, else [DEFAULT_BP].
 */
object Charges {
    private const val SOURCE = "https://raw.githubusercontent.com/inj-src/chalaiden/main/config/charges.json"

    /** 1.85%, in hundredths of a percent, so the sums stay in whole numbers. */
    const val DEFAULT_BP = 185

    private const val EVERY_MILLIS = 6 * 60 * 60 * 1000L

    private val _cashOutBp = MutableStateFlow(DEFAULT_BP)
    val cashOutBp: StateFlow<Int> = _cashOutBp.asStateFlow()

    /** The rate saved by the last check, before any new one lands. */
    fun load(context: Context) {
        _cashOutBp.value = prefs(context).getInt(BP, DEFAULT_BP)
    }

    /** Asks for the current rate at most every few hours; offline it fails quietly. */
    suspend fun refresh(context: Context) {
        val sp = prefs(context)
        if (System.currentTimeMillis() - sp.getLong(CHECKED_AT, 0L) < EVERY_MILLIS) return
        val bp = withContext(Dispatchers.IO) { runCatching { parse(fetch()) }.getOrNull() } ?: return
        sp.edit().putInt(BP, bp).putLong(CHECKED_AT, System.currentTimeMillis()).apply()
        _cashOutBp.value = bp
    }

    /**
     * [amount] plus the cash out charge on it, rounded up to whole taka: enough for the other person to cash
     * out [amount] in full. Rounding down could leave them a taka short.
     */
    fun withCashOutCharge(amount: Long, bp: Int): Long = amount + (amount * bp + 9_999) / 10_000

    private fun fetch(): String {
        val conn = URL(SOURCE).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("User-Agent", "Chalaiden")
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** A rate outside 0.01% to 5% is a typo in the file, not bKash's price: the last good one stays. */
    private fun parse(json: String): Int? =
        Math.round(JSONObject(json).getDouble("cash_out_percent") * 100).toInt().takeIf { it in 1..500 }

    private fun prefs(context: Context) = context.getSharedPreferences("chalaiden_charges", Context.MODE_PRIVATE)
    private const val BP = "cash_out_bp"
    private const val CHECKED_AT = "checked_at"
}
