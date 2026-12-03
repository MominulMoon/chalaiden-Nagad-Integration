package com.chalaiden.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.chalaiden.app.ui.beam.BeamColors
import com.chalaiden.app.ui.beam.BeamLook
import com.chalaiden.app.ui.beam.BeamStyle
import com.chalaiden.app.ui.beam.BeamType
import com.chalaiden.app.ui.beam.BorderBeam
import com.chalaiden.app.ui.components.TopBar
import com.chalaiden.app.ui.theme.Type
import com.chalaiden.app.ui.theme.tokens

/**
 * Debug builds: every border-beam style round a mock run screen, to pick one. The phone's own dark mode
 * switches the theme. Off fades the beam out, as the end of a run does.
 */
@Composable
fun BeamLabScreen(onBack: () -> Unit) {
    val t = tokens
    var rotate by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf(false) }
    var look by remember { mutableStateOf(BeamLook.Glow) }
    var colors by remember { mutableStateOf(BeamColors.Colorful) }
    var on by remember { mutableStateOf(true) }
    val type = when {
        !rotate -> BeamType.PulseInner
        line -> BeamType.Line
        else -> BeamType.Rotate
    }
    Box(Modifier.fillMaxSize().background(t.bg)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            TopBar("Beam lab", onBack)
            Column(Modifier.weight(1f).padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text("Checking balance", style = Type.title, color = t.inkSoft)
                Spacer(Modifier.height(24.dp))
                listOf("Opened bKash menu" to true, "Choosing My bKash" to true, "Choosing Check Balance" to false).forEach { (step, done) ->
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (done) t.accent else t.raised))
                        Spacer(Modifier.size(14.dp))
                        Text(step, style = Type.body, color = if (done) t.ink else t.inkSoft)
                    }
                }
            }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Group("Family") {
                    LabChip("Rotate", rotate) { rotate = true }
                    LabChip("Pulse", !rotate) { rotate = false }
                }
                Group("Type") {
                    if (rotate) {
                        LabChip("Large", !line) { line = false }
                        LabChip("Line", line) { line = true }
                    } else {
                        LabChip("Inner", true) {}
                    }
                }
                Group("Look") {
                    BeamLook.entries.forEach { LabChip(it.name, look == it) { look = it } }
                }
                Group("Color") {
                    BeamColors.entries.forEach { LabChip(it.name, colors == it) { colors = it } }
                }
                Group("Beam") {
                    LabChip("On", on) { on = true }
                    LabChip("Off", !on) { on = false }
                }
            }
        }
        BorderBeam(active = on, style = BeamStyle(type, look, colors), modifier = Modifier.matchParentSize())
    }
}

@Composable
private fun Group(title: String, chips: @Composable () -> Unit) {
    Column {
        Text(title, style = Type.label, color = tokens.inkSoft)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}

@Composable
private fun LabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val t = tokens
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.heightIn(min = 40.dp).clip(shape).background(t.raised)
            .border(BorderStroke(1.5.dp, if (selected) t.ink else Color.Transparent), shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.label, color = if (selected) t.ink else t.inkSoft)
    }
}
