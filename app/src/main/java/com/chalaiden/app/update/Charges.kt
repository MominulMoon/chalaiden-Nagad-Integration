package com.chalaiden.app.update

import android.content.Context
import com.chalaiden.app.ussd.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cash out charges for Send money's "Add cash out charge": the sender covers what the other person will
 * pay an agent/uddokta to cash the money out. Rates are read from `config/charges.json` in the repository,
 * as often as updates are checked. Offline, the last rate read stands, else [DEFAULT_BP] / [DEFAULT_NAGAD_BP].
 */
object Charges {
    private const val SOURCE = "https://raw.githubusercontent.com/inj-src/chalaiden/main/config/charges.json"

    /** bKash USSD: 1.85%, in hundredths of a percent, so the sums stay in whole numbers. */
    const val DEFAULT_BP = 185

    /** Nagad USSD: 1.50%, in hundredths of a percent. */
    const val DEFAULT_NAGAD_BP = 150

    private const val EVERY_MILLIS = 6 * 60 * 60 * 1000L

    private val _cashOutBp = MutableStateFlow(DEFAULT_BP)
    val cashOutBp: StateFlow<Int> = _cashOutBp.asStateFlow()

    private val _nagadCashOutBp = MutableStateFlow(DEFAULT_NAGAD_BP)
    val nagadCashOutBp: StateFlow<Int> = _nagadCashOutBp.asStateFlow()

    fun cashOutBp(provider: Provider): StateFlow<Int> = when (provider) {
        Provider.Bkash -> cashOutBp
        Provider.Nagad -> nagadCashOutBp
    }

    /** The rates saved by the last check, before any new one lands. */
    fun load(context: Context) {
        val sp = prefs(context)
        _cashOutBp.value = sp.getInt(BP, DEFAULT_BP)
        _nagadCashOutBp.value = sp.getInt(NAGAD_BP, DEFAULT_NAGAD_BP)
    }

    /** Asks for the current rates at most every few hours; offline it fails quietly. */
    suspend fun refresh(context: Context) {
        val sp = prefs(context)
        if (System.currentTimeMillis() - sp.getLong(CHECKED_AT, 0L) < EVERY_MILLIS) return
        val rates = withContext(Dispatchers.IO) { runCatching { parseRates(fetch()) }.getOrNull() } ?: return
        sp.edit().apply {
            putInt(BP, rates.bkash)
            rates.nagad?.let { putInt(NAGAD_BP, it) }
            putLong(CHECKED_AT, System.currentTimeMillis())
        }.apply()
        _cashOutBp.value = rates.bkash
        rates.nagad?.let { _nagadCashOutBp.value = it }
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

    internal data class Rates(val bkash: Int, val nagad: Int?)

    /** A rate outside 0.01% to 5% is a typo in the file, not a real price: the last good one stays. */
    internal fun parseRates(json: String): Rates? {
        val o = JSONObject(json)
        val bkash = Math.round(o.getDouble("cash_out_percent") * 100).toInt().takeIf { it in 1..500 } ?: return null
        val nagad = if (o.has("nagad_cash_out_percent") && !o.isNull("nagad_cash_out_percent")) {
            Math.round(o.getDouble("nagad_cash_out_percent") * 100).toInt().takeIf { it in 1..500 }
        } else null
        return Rates(bkash, nagad)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("chalaiden_charges", Context.MODE_PRIVATE)
    private const val BP = "cash_out_bp"
    private const val NAGAD_BP = "nagad_cash_out_bp"
    private const val CHECKED_AT = "checked_at"
}
