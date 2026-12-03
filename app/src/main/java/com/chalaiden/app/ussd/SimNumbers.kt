package com.chalaiden.app.ussd

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Each SIM's own number, asked of its operator with the free "my number" code. Android doesn't know it on
 * phones here, and [TelephonyManager.sendUssdRequest] gets the reply without showing a dialog. Found once and
 * kept in [Prefs] per subscription, which Android ties to the SIM card: a different SIM is asked again.
 */
object SimNumbers {
    /**
     * Grameenphone and Teletalk answer "MSISDN:8801…" (OnePlus, 2026-12-03). The rest are the codes the
     * operators publish, not yet tried: one that answers with a menu or an SMS just finds nothing.
     */
    fun codeFor(operator: Operator): String = when (operator) {
        Operator.Grameenphone -> "*2#"
        Operator.Teletalk -> "*551#"
        Operator.Robi -> "*140*2*4#"
        Operator.Airtel -> "*121*7*3#"
        Operator.Banglalink -> "*511#"
    }

    private val number = Regex("""(?<!\d)(?:\+?88)?(01[3-9]\d{8})(?!\d)""")

    /** The 11-digit number in an operator's reply, if there's exactly one. */
    fun parse(reply: String): String? =
        number.findAll(reply.replace(Regex("""[\s-]"""), "")).map { it.groupValues[1] }.distinct().singleOrNull()

    /** A SIM that found nothing is asked again after this long, not every time. */
    private const val RETRY_MILLIS = 24 * 60 * 60 * 1000L

    private val _pending = MutableStateFlow<Set<Int>>(emptySet())
    /** SIMs being asked right now. */
    val pending: StateFlow<Set<Int>> = _pending.asStateFlow()

    private val _found = MutableStateFlow(0)
    /** Bumped when a number is found and saved, so screens read [Prefs.simNumber] again. */
    val found: StateFlow<Int> = _found.asStateFlow()

    /** Asks every SIM whose number isn't known yet. Quiet: nothing shows, and a SIM that fails waits a day. */
    fun findMissing(context: Context, now: Long = System.currentTimeMillis()) {
        if (!Dialer.hasPermissions(context)) return
        val prefs = Prefs(context)
        Dialer.sims(context).forEach { sim ->
            val id = sim.subscriptionId
            if (prefs.simNumber(id) != null || id in _pending.value) return@forEach
            if (now - prefs.simNumberAskedAt(id) < RETRY_MILLIS) return@forEach
            val operator = Operator.forSim(sim) ?: return@forEach
            prefs.setSimNumberAskedAt(id, now)
            ask(context.applicationContext, id, codeFor(operator)) { found ->
                // Kept only if it's a number of that SIM's operator: a reply about another line is ignored.
                if (found != null && Operator.forNumber(found) == operator && prefs.simNumber(id) == null) {
                    prefs.setSimNumber(id, found)
                    _found.value++
                }
            }
        }
    }

    private fun ask(context: Context, subscriptionId: Int, code: String, done: (String?) -> Unit) {
        _pending.value += subscriptionId
        val main = Handler(Looper.getMainLooper())
        var answered = false
        fun finish(number: String?) {
            if (answered) return
            answered = true
            _pending.value -= subscriptionId
            done(number)
        }
        // Some networks never answer; the chip shouldn't wait on it forever.
        main.postDelayed({ finish(null) }, 20_000)
        runCatching {
            context.getSystemService(TelephonyManager::class.java).createForSubscriptionId(subscriptionId)
                .sendUssdRequest(code, object : TelephonyManager.UssdResponseCallback() {
                    override fun onReceiveUssdResponse(t: TelephonyManager, request: String, response: CharSequence) =
                        finish(parse(response.toString()))

                    override fun onReceiveUssdResponseFailed(t: TelephonyManager, request: String, failureCode: Int) =
                        finish(null)
                }, main)
        }.onFailure { finish(null) }
    }
}
