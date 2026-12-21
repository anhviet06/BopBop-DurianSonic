package com.bopbop.app.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import com.bopbop.app.ui.Pal
import com.bopbop.app.ui.Type
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bopbop.app.R
import com.bopbop.app.domain.MeasureSource

/** DEBUG BUILDS ONLY: pick which fake result the next measurement returns. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugHomePanel(source: MeasureSource) {
    val fake = source as? FakeMeasureSource ?: return
    var selected by remember { mutableStateOf(fake.next) }
    val options = listOf<Pair<FakeScenario?, Int>>(
        null to R.string.debug_round_robin,
        FakeScenario.UNRIPE to R.string.result_unripe,
        FakeScenario.RIPE to R.string.result_ripe,
        FakeScenario.OVERRIPE to R.string.result_overripe,
        FakeScenario.UNCERTAIN to R.string.result_uncertain,
        FakeScenario.NOISY to R.string.debug_noisy,
        FakeScenario.TIMEOUT to R.string.debug_timeout,
    )
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(stringResource(R.string.debug_panel_title), style = Type.Small)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (scenario, label) ->
                val on = selected == scenario
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (on) Pal.Durian else Pal.Card)
                        .border(BorderStroke(2.dp, Pal.Earth), RoundedCornerShape(14.dp))
                        .selectable(selected = on, role = Role.RadioButton, onClick = { selected = scenario; fake.next = scenario })
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(label), style = Type.Button.copy(fontSize = 15.sp)) }
            }
        }
    }
}
