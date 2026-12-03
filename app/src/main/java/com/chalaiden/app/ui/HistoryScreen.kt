package com.chalaiden.app.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chalaiden.app.ui.components.AppIcons
import com.chalaiden.app.ui.components.PhoneGroups
import com.chalaiden.app.ui.components.TextAction
import com.chalaiden.app.ui.components.TopBar
import com.chalaiden.app.ui.components.pressScale
import com.chalaiden.app.ui.theme.Type
import com.chalaiden.app.ui.theme.tokens
import com.chalaiden.app.ussd.FlowKind
import com.chalaiden.app.ussd.Transaction
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Every transaction made through Chalaiden that bKash confirmed, newest first, under a heading per day.
 * A tap opens it as its result was shown, with the receipt to share again.
 */
@Composable
fun HistoryScreen(items: List<Transaction>, onOpen: (Transaction) -> Unit, onClear: () -> Unit, onBack: () -> Unit) {
    val t = tokens
    var confirmClear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(t.bg).systemBarsPadding()) {
        TopBar("History", onBack)
        if (items.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp)) {
                Text("Nothing here yet", style = Type.display, color = t.ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Payments, money sent, cash outs and recharges you make with Chalaiden show up here once bKash confirms them.",
                    style = Type.body, color = t.inkSoft,
                )
            }
            return@Column
        }
        val now = remember { System.currentTimeMillis() }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            items.groupBy { dayOf(it.at) }.forEach { (day, rows) ->
                item(key = "day-$day") {
                    Text(
                        dayLabel(rows.first().at, now), style = Type.label, color = t.inkSoft,
                        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
                    )
                }
                items(rows, key = { "${it.at}-${it.trxId}" }) { TransactionRow(it) { onOpen(it) } }
            }
            item(key = "clear") {
                Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                    TextAction("Clear history", color = t.inkSoft) { confirmClear = true }
                }
            }
        }
    }
    if (confirmClear) ChoiceSheet(
        art = null,
        title = "Clear history?",
        body = "This only removes the list from this phone. The transactions themselves stay done, and bKash keeps its own record of them.",
        primary = "Clear history" to { confirmClear = false; onClear() },
        secondary = "Keep it" to { confirmClear = false },
        onDismiss = { confirmClear = false },
    )
}

@Composable
private fun TransactionRow(tx: Transaction, onClick: () -> Unit) {
    val t = tokens
    val press = remember { MutableInteractionSource() }
    val amount = "%,d".format(tx.amount.toLongOrNull() ?: 0)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).pressScale(press, 0.98f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .clickable(interactionSource = press, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(t.surface), contentAlignment = Alignment.Center) {
            Icon(iconFor(tx.kind), contentDescription = null, tint = t.ink, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titleFor(tx), style = Type.body, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${spaced(tx.number, tx.groups ?: PhoneGroups)} · ${SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(tx.at))}",
                style = Type.label, color = t.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text("$amount TK", style = Type.body.copy(fontFeatureSettings = "tnum"), color = t.ink, maxLines = 1)
    }
}

private fun iconFor(kind: FlowKind) = when (kind) {
    FlowKind.Payment -> AppIcons.Scan
    FlowKind.SendMoney -> AppIcons.Send
    FlowKind.CashOut -> AppIcons.CashOut
    FlowKind.Recharge -> AppIcons.Recharge
    FlowKind.Balance -> AppIcons.Taka
}

private fun titleFor(tx: Transaction) = when (tx.kind) {
    FlowKind.Payment -> "Payment"
    FlowKind.SendMoney -> "Sent money"
    FlowKind.CashOut -> "Cash out"
    FlowKind.Recharge -> "Recharge" + (tx.operator?.let { " · ${it.label}" } ?: "")
    FlowKind.Balance -> "Balance"
}

private fun spaced(number: String, groups: List<Int>): String {
    if (groups.sum() != number.length) return number
    var at = 0
    return groups.joinToString(" ") { n -> number.substring(at, at + n).also { at += n } }
}

private fun dayOf(at: Long): Long = Calendar.getInstance().run {
    timeInMillis = at
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    timeInMillis
}

/** "Today", "Yesterday", then "2 Dec" this year and "2 Dec 2025" before it. */
internal fun dayLabel(at: Long, now: Long): String {
    val days = ((dayOf(now) - dayOf(at)) / 86_400_000.0).let(Math::round)
    val sameYear = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.YEAR) ==
        Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
    return when (days) {
        0L -> "Today"
        1L -> "Yesterday"
        else -> SimpleDateFormat(if (sameYear) "d MMM" else "d MMM yyyy", Locale.ENGLISH).format(Date(at))
    }
}
