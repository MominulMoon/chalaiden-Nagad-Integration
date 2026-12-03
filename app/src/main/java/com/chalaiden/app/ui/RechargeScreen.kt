package com.chalaiden.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
import com.chalaiden.app.ui.components.TextAction
import com.chalaiden.app.ui.components.TopBar
import com.chalaiden.app.ui.theme.Type
import com.chalaiden.app.ui.theme.tokens
import com.chalaiden.app.ussd.FlowKind
import com.chalaiden.app.ussd.Operator
import com.chalaiden.app.ussd.Sim
import com.chalaiden.app.ussd.SimNumbers
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch

/**
 * The number to recharge: a SIM's own number, one from Contacts, or typed. The operator is the number's
 * (by its first digits). A SIM's own number isn't known to Android here, so its chip asks for it once in a
 * drawer and keeps it; after that a tap fills it in and a long press opens the drawer to change it.
 */
@Composable
fun RechargeNumberScreen(
    sims: List<Sim>,
    simNumber: (subscriptionId: Int) -> String?,
    onSaveSimNumber: (subscriptionId: Int, number: String?) -> Unit,
    onContinue: (number: String, operator: Operator, postpaid: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val t = tokens
    val context = LocalContext.current
    var number by rememberSaveable { mutableStateOf("") }
    var postpaid by rememberSaveable { mutableStateOf(false) }
    // The SIM whose number the drawer is asking for, if it's open.
    var asking by rememberSaveable { mutableStateOf<Int?>(null) }
    // Bumped after a save here or a number found by asking the operator, so the chips read the numbers again.
    var saves by remember { mutableIntStateOf(0) }
    val found by SimNumbers.found.collectAsState()
    val finding by SimNumbers.pending.collectAsState()
    // Asked here, not at launch: a recharge takes a while to reach the dial, so the quick ask never meets bKash's.
    LaunchedEffect(Unit) { SimNumbers.findMissing(context) }

    fun simName(sim: Sim) = if (sims.size > 1) "SIM ${sim.slot + 1}" else "My number"
    // For the drawer's title: "SIM 1's number", or with one SIM "your number" (not "My number's number").
    fun whoseNumber(sim: Sim) = if (sims.size > 1) "${simName(sim)}'s number" else "your number"
    val operator = Operator.forNumber(number)
    val valid = NumberExtractor.isValid(number)

    val contact = rememberLauncherForActivityResult(PickPhone()) { picked ->
        picked?.let { phoneFromContactUri(context, Uri.parse(it)) }
            ?.let { NumberExtractor.find(it).firstOrNull() }
            ?.let { number = it }
    }

    Column(Modifier.fillMaxSize().background(t.bg).systemBarsPadding()) {
        TopBar("Mobile recharge", onBack)
        Column(Modifier.weight(1f).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(24.dp))
            // Which operator the digits say, so a slip in the first ones shows before bKash's menu does.
            Text(
                if (valid && operator != null) "${operator.label} number" else "Number to recharge",
                style = Type.label, color = t.inkSoft,
            )
            Spacer(Modifier.height(8.dp))
            NumberRail(number, groups = PhoneGroups, cursor = number.length < 11)
            if (!valid && number.length == 11) {
                Spacer(Modifier.height(10.dp))
                Text("That isn't a mobile number. It should start with 013 to 019.", style = Type.label, color = t.error)
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sims.forEach { s ->
                    val own = (saves + found).let { simNumber(s.subscriptionId) }
                    Chip(
                        simName(s),
                        leading = { SimMark(s, t.ink, Modifier.size(18.dp)) },
                        longClick = ("Change ${whoseNumber(s)}" to { asking = s.subscriptionId }).takeIf { own != null },
                    ) {
                        if (own != null) number = own else asking = s.subscriptionId
                    }
                }
                Chip(AppIcons.Person, "Contacts") { contact.launch(Unit) }
            }
            // Long-press is otherwise invisible: said whenever a SIM has a number to change.
            if (sims.any { s -> (saves + found).let { simNumber(s.subscriptionId) } != null }) {
                Text(
                    if (sims.size > 1) "Hold a SIM to change its number" else "Hold My number to change it",
                    style = Type.label, color = t.inkSoft, modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            PlanToggle(postpaid) { postpaid = it }
            Keypad(
                onKey = { if (number.length < 11) number += it },
                onBackspace = { number = number.dropLast(1) },
                modifier = Modifier.weight(1f).padding(top = 12.dp),
            )
        }
        PrimaryButton("Continue", enabled = valid && operator != null, modifier = Modifier.padding(20.dp)) {
            onContinue(number, operator ?: return@PrimaryButton, postpaid)
        }
    }

    asking?.let { id ->
        val sim = sims.firstOrNull { it.subscriptionId == id }
        if (sim == null) { asking = null; return@let }
        // Read once as the drawer opens: a number found while it's open fills the field but keeps "Save" to you.
        val current = remember(id) { simNumber(id) }
        SimNumberSheet(
            whose = whoseNumber(sim),
            current = current,
            found = (saves + found).let { simNumber(id) }.takeIf { current == null },
            finding = id in finding,
            onSave = {
                onSaveSimNumber(id, it); saves++; asking = null
                number = it
            },
            onForget = {
                onSaveSimNumber(id, null); saves++; asking = null
                if (number == current) number = ""
            },
            onDismiss = { asking = null },
        )
    }
}

/** Prepaid or postpaid: bKash asks it right after the operator. */
@Composable
private fun PlanToggle(postpaid: Boolean, onChange: (Boolean) -> Unit) {
    val t = tokens
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(t.surface).padding(4.dp).selectableGroup()) {
        listOf(false to "Prepaid", true to "Postpaid").forEach { (value, label) ->
            val on = postpaid == value
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(50))
                    .background(if (on) t.ink else t.surface)
                    .selectable(selected = on, role = Role.RadioButton) { onChange(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Type.label.copy(fontWeight = FontWeight.Medium), color = if (on) t.bg else t.inkSoft)
            }
        }
    }
}

/** Asks for a SIM's own number, or changes it. Typed on the phone's keyboard: the screen's keypad sits behind. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimNumberSheet(
    /** "SIM 1's number", or "your number" with one SIM. */
    whose: String,
    current: String?,
    found: String?,
    finding: Boolean,
    onSave: (String) -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val t = tokens
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // The cursor after a saved number, ready to fix its last digits.
    var field by remember { mutableStateOf(TextFieldValue(current.orEmpty(), TextRange(current.orEmpty().length))) }
    val typed = field.text
    val valid = NumberExtractor.isValid(typed)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(found) {
        if (found != null && field.text.isEmpty()) field = TextFieldValue(found, TextRange(found.length))
    }
    fun close(then: () -> Unit) {
        scope.launch { sheet.hide() }.invokeOnCompletion { then() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = t.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 8.dp)) {
            Text(
                if (current == null) whose.replaceFirstChar(Char::uppercase) else "Change $whose",
                style = Type.display.copy(fontSize = 26.sp, lineHeight = 31.sp), color = t.ink,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Your phone doesn't tell apps this SIM's number. Type it once and Chalaiden keeps it on this phone.",
                style = Type.body, color = t.inkSoft,
            )
            Spacer(Modifier.height(16.dp))
            BasicTextField(
                value = field,
                onValueChange = { v ->
                    val digits = v.text.filter(Char::isDigit).take(11)
                    field = if (digits == v.text) v else TextFieldValue(digits, TextRange(digits.length))
                },
                singleLine = true,
                textStyle = Type.title.copy(color = t.ink, letterSpacing = 1.sp),
                cursorBrush = SolidColor(t.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) close { onSave(typed) } }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = whose.replaceFirstChar(Char::uppercase) }
                    .clip(RoundedCornerShape(16.dp)).background(t.raised).padding(16.dp),
                decorationBox = { inner ->
                    if (typed.isEmpty()) Text("01XXXXXXXXX", style = Type.title, color = t.inkSoft)
                    inner()
                },
            )
            if (finding && typed.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Asking your operator for it…", style = Type.label, color = t.inkSoft)
            }
            if (!valid && typed.length == 11) {
                Spacer(Modifier.height(8.dp))
                Text("That isn't a mobile number. It should start with 013 to 019.", style = Type.label, color = t.error)
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Save", enabled = valid) { close { onSave(typed) } }
            if (current != null) {
                TextAction("Forget this number", Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp), color = t.inkSoft) {
                    close(onForget)
                }
            }
        }
    }
}

/** The line over the number: "To shop", "To agent", "To Grameenphone prepaid", or "To". */
internal fun recipientLabel(kind: FlowKind, operator: Operator? = null, postpaid: Boolean = false) = when (kind) {
    FlowKind.Payment -> "To shop"
    FlowKind.CashOut -> "To agent"
    FlowKind.Recharge -> operator?.let { "To ${it.label} ${if (postpaid) "postpaid" else "prepaid"}" } ?: "To"
    else -> "To"
}
