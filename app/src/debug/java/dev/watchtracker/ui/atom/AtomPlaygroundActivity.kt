package dev.watchtracker.ui.atom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Debug builds only: every expression, motion and colour of the atom, for visual QA. */
class AtomPlaygroundActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Playground() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Playground() {
    var motion by remember { mutableStateOf(AtomMotion.IDLE) }
    var hero by remember { mutableStateOf(AtomExpression.HAPPY) }
    val controller = rememberAtomController()
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F0F))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Box(Modifier.padding(top = 40.dp, bottom = 16.dp).align(Alignment.CenterHorizontally)) {
            Atom(size = 160.dp, expression = hero, motion = motion, controller = controller)
        }
        Label("Expression")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AtomExpression.entries.forEach { e -> Chip(e.name, e == hero) { hero = e } }
        }
        Label("Motion")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AtomMotion.entries.forEach { m -> Chip(m.name, m == motion) { motion = m } }
        }
        Label("React (controller)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(AtomMotion.NOD, AtomMotion.SHAKE, AtomMotion.BOUNCE, AtomMotion.CELEBRATE).forEach { m ->
                Chip(m.name, false) { controller.react(m) }
            }
        }
        Label("All expressions · 64dp")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
            AtomExpression.entries.forEachIndexed { i, e ->
                Atom(size = 64.dp, color = AtomColor.entries[i % AtomColor.entries.size], expression = e)
            }
        }
        Label("States · 48dp")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
            AtomState.entries.forEach { Atom(it) }
        }
        Label("Sizes")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.Bottom) {
            listOf(16, 24, 32, 48, 72, 96).forEach { Atom(size = it.dp, expression = AtomExpression.HAPPY) }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun Label(text: String) {
    Text(text, Modifier.padding(top = 22.dp, bottom = 10.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text.lowercase(),
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color(0xFFF5F5F5) else Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        color = if (selected) Color(0xFF0A0A0A) else Color.White.copy(alpha = 0.85f),
        fontSize = 12.sp,
    )
    Spacer(Modifier.width(0.dp))
}
