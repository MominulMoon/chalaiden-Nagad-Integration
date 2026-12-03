package com.chalaiden.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chalaiden.app.ocr.NumberExtractor
import com.chalaiden.app.ui.components.AppIcons
import com.chalaiden.app.ui.components.Chip
import com.chalaiden.app.ui.components.Keypad
import com.chalaiden.app.ui.components.NumberRail
import com.chalaiden.app.ui.components.PhoneGroups
import com.chalaiden.app.ui.components.PrimaryButton
import com.chalaiden.app.ui.components.SimMark
import com.chalaiden.app.ui.components.TopBar
import com.chalaiden.app.ui.components.operatorLogo
import com.chalaiden.app.ui.theme.Type
import com.chalaiden.app.ui.theme.tokens
import com.chalaiden.app.ussd.FlowKind
import com.chalaiden.app.ussd.Operator
import com.chalaiden.app.ussd.Sim
import kotlinx.coroutines.launch

/**
 * The number to recharge: a SIM's own number (typed once, then kept, since Android doesn't know it), one from
 * Contacts, or typed. The operator follows the SIM, or else the number's prefix; Change sets it by hand for a
 * number moved to another operator, or a postpaid line.
 */
@Composable
fun RechargeNumberScreen(
    sims: List<Sim>,
    simNumber: (subscriptionId: Int) -> String?,
    onSaveSimNumber: (subscriptionId: Int, number: String) -> Unit,
    onContinue: (number: String, operator: Operator, postpaid: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val t = tokens
    val context = LocalContext.current
    var number by rememberSaveable { mutableStateOf("") }
    // The SIM the number came from, or whose own number is being typed ([adding]); either way its operator counts.
    var fromSim by rememberSaveable { mutableStateOf<Int?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var postpaid by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    // Re-read after a save, so the chip shows the number it now knows.
    var saved by remember { mutableStateOf(0) }

    fun simName(sim: Sim) = if (sims.size > 1) "SIM ${sim.slot + 1}" else "My number"
    val sim = sims.firstOrNull { it.subscriptionId == fromSim }
    val operator = chosen?.let(Operator::valueOf)
        ?: sim?.let(Operator::forSim)
        ?: Operator.forNumber(number)
    val valid = NumberExtractor.isValid(number)

    val contact = rememberLauncherForActivityResult(PickPhone()) { picked ->
        picked?.let { phoneFromContactUri(context, Uri.parse(it)) }
            ?.let { NumberExtractor.find(it).firstOrNull() }
            ?.let { number = it; fromSim = null; adding = false; chosen = null }
    }

    Column(Modifier.fillMaxSize().background(t.bg).systemBarsPadding()) {
        TopBar("Mobile recharge", onBack)
        Column(Modifier.weight(1f).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(24.dp))
            Text(
                when {
                    adding && sim != null -> "${simName(sim)}: type this SIM's own number"
                    sim != null -> "${simName(sim)} · ${sim.carrier}"
                    else -> "Number to recharge"
                },
                style = Type.label, color = t.inkSoft,
            )
            Spacer(Modifier.height(8.dp))
            NumberRail(number, groups = PhoneGroups, cursor = number.length < 11)
            val wrong = !valid && number.length == 11
            if (wrong) {
                Spacer(Modifier.height(10.dp))
                Text("That isn't a mobile number. It should start with 013 to 019.", style = Type.label, color = t.error)
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sims.forEach { s ->
                    val own = saved.let { simNumber(s.subscriptionId) }
                    Chip(
                        own?.let { "${simName(s)} · ${spaced(it)}" } ?: "${simName(s)} · Add number",
                        leading = { SimMark(s, t.ink, Modifier.size(18.dp)) },
                    ) {
                        val again = fromSim == s.subscriptionId && !adding
                        if (own == null || again) {
                            // Not known yet, or tapped again to put it right: type it, and Continue keeps it.
                            number = ""; adding = true
                        } else {
                            number = own; adding = false
                        }
                        fromSim = s.subscriptionId; chosen = null
                    }
                }
                Chip(AppIcons.Person, "Contacts") { contact.launch(Unit) }
            }
            if (valid) {
                Spacer(Modifier.height(16.dp))
                OperatorRow(operator, postpaid) { picking = true }
            }
            Keypad(
                onKey = {
                    if (number.length < 11) {
                        number += it
                        // Typed over a SIM's number: it's someone else's now, unless that SIM's is being typed.
                        if (!adding) fromSim = null
                    }
                },
                onBackspace = { number = number.dropLast(1); if (!adding) fromSim = null },
                modifier = Modifier.weight(1f).padding(top = 12.dp),
            )
        }
        PrimaryButton("Continue", enabled = valid && operator != null, modifier = Modifier.padding(20.dp)) {
            val id = fromSim
            if (adding && id != null) { onSaveSimNumber(id, number); adding = false; saved++ }
            onContinue(number, operator ?: return@PrimaryButton, postpaid)
        }
    }

    if (picking) OperatorSheet(
        current = operator,
        postpaid = postpaid,
        onDone = { op, post -> chosen = op.name; postpaid = post; picking = false },
        onDismiss = { picking = false },
    )
}

/** "Operator / Grameenphone · Prepaid" with Change; "Choose operator" when the prefix gives none. */
@Composable
private fun OperatorRow(operator: Operator?, postpaid: Boolean, onChange: () -> Unit) {
    val t = tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(t.surface)
            .clickable(role = Role.Button, onClickLabel = "Change operator", onClick = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        operator?.let {
            Image(painterResource(operatorLogo(it)), contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text("Operator", style = Type.label, color = t.inkSoft)
            Text(
                operator?.let { "${it.label} · ${if (postpaid) "Postpaid" else "Prepaid"}" } ?: "Choose operator",
                style = Type.body.copy(fontWeight = FontWeight.Medium), color = t.ink,
            )
        }
        Text("Change", style = Type.label.copy(fontWeight = FontWeight.Medium), color = t.ink)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OperatorSheet(current: Operator?, postpaid: Boolean, onDone: (Operator, Boolean) -> Unit, onDismiss: () -> Unit) {
    val t = tokens
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf(current ?: Operator.Grameenphone) }
    var post by remember { mutableStateOf(postpaid) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = t.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .navigationBarsPadding().padding(bottom = 8.dp),
        ) {
            Text("Operator", style = Type.display.copy(fontSize = 26.sp, lineHeight = 31.sp), color = t.ink)
            Spacer(Modifier.height(4.dp))
            Text("Only for a number moved to another operator, or a postpaid line.", style = Type.body, color = t.inkSoft)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.selectableGroup()) {
                Operator.entries.forEach { op ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                            .selectable(selected = op == pick, role = Role.RadioButton) { pick = op }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(painterResource(operatorLogo(op)), contentDescription = null, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(op.label, style = Type.body, color = t.ink, modifier = Modifier.weight(1f))
                        Radio(op == pick)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(t.raised).padding(4.dp).selectableGroup(),
            ) {
                listOf(false to "Prepaid", true to "Postpaid").forEach { (value, label) ->
                    val on = post == value
                    Box(
                        Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(50))
                            .background(if (on) t.ink else t.raised)
                            .selectable(selected = on, role = Role.RadioButton) { post = value },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = Type.label.copy(fontWeight = FontWeight.Medium), color = if (on) t.bg else t.inkSoft)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            PrimaryButton("Done") {
                scope.launch { sheet.hide() }.invokeOnCompletion { onDone(pick, post) }
            }
        }
    }
}

@Composable
private fun Radio(on: Boolean) {
    val t = tokens
    Box(
        Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (on) t.accent else t.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.size(11.dp).clip(CircleShape).background(t.accent))
    }
}

/** "01302277488" → "013 0227 7488", spaced as the number rail shows it. */
private fun spaced(number: String) =
    if (number.length == 11) "${number.take(3)} ${number.substring(3, 7)} ${number.drop(7)}" else number

/** The line over the number: "To shop", "To agent", "To Grameenphone prepaid", or "To". */
internal fun recipientLabel(kind: FlowKind, operator: Operator? = null, postpaid: Boolean = false) = when (kind) {
    FlowKind.Payment -> "To shop"
    FlowKind.CashOut -> "To agent"
    FlowKind.Recharge -> operator?.let { "To ${it.label} ${if (postpaid) "postpaid" else "prepaid"}" } ?: "To"
    else -> "To"
}
