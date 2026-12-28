package com.notakari.tsukuri.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Narrower than this, a screen shows one side at a time and its buttons go under the title.
val NarrowWidth = 700.dp

// True on a phone held upright, and in a very narrow window on a computer.
val LocalNarrow = staticCompositionLocalOf { false }

// Lets a row of buttons scroll sideways where it would not fit.
@Composable
fun Modifier.sideScroll(): Modifier = if (LocalNarrow.current) horizontalScroll(rememberScrollState()) else this

// Two sides of one screen: beside each other where there is room, else as two tabs.
@Composable
fun Sides(
    first: String,
    second: String,
    at: Int,
    pick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    firstWidth: Dp? = null,
    firstWeight: Float = 1f,
    secondWeight: Float = 1f,
    gap: Dp? = null,
    firstSide: @Composable (Modifier) -> Unit,
    secondSide: @Composable (Modifier) -> Unit,
) {
    // Both sides keep what they hold when the room for them changes.
    val firstNow by rememberUpdatedState(firstSide)
    val secondNow by rememberUpdatedState(secondSide)
    val left = remember { movableContentOf<Modifier> { firstNow(it) } }
    val right = remember { movableContentOf<Modifier> { secondNow(it) } }
    if (!LocalNarrow.current) {
        Row(modifier.fillMaxSize()) {
            left((if (firstWidth != null) Modifier.width(firstWidth) else Modifier.weight(firstWeight)).fillMaxHeight())
            if (gap != null) Spacer(Modifier.width(gap)) else Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.Line))
            right(Modifier.weight(secondWeight).fillMaxHeight())
        }
        return
    }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth()) {
            listOf(first, second).forEachIndexed { i, name ->
                val on = i == at
                Column(Modifier.weight(1f).clickable { pick(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(name, Modifier.padding(vertical = 10.dp), style = Ink.small.copy(color = if (on) Ink.Text1 else Ink.Text3), maxLines = 1)
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) Ink.Accent else Color.Transparent))
                }
            }
        }
        HLine()
        if (gap != null) Spacer(Modifier.height(8.dp))
        val side = Modifier.weight(1f).fillMaxWidth()
        if (at == 0) left(side) else right(side)
    }
}

// A field with its buttons beside it, or under it where there is no room.
@Composable
fun WithButtons(modifier: Modifier = Modifier, field: @Composable (Modifier) -> Unit, rest: @Composable RowScope.() -> Unit) {
    if (LocalNarrow.current) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            field(Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = rest)
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            field(Modifier.weight(1f))
            rest()
        }
    }
}
