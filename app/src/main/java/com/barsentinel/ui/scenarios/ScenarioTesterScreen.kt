package com.barsentinel.ui.scenarios
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.compiler.ScenarioOutcome
import com.barsentinel.domain.compiler.ScenarioSuite
import com.barsentinel.ui.scenarioCaseLabel
import com.barsentinel.ui.scenarioProblemLabel
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted

/**
 * Scenario tester (spec §11, §17, Gate G1). Runs the same 33-case suite the
 * unit tests run — same definitions, same ruleset — and shows pass/fail per
 * case. A failing case blocks release; this screen exists so the suite can
 * be run on the device, in front of a marker, without a laptop.
 */
@Composable
fun ScenarioTesterScreen(onBack: () -> Unit) {
    var runId by remember { mutableIntStateOf(0) }
    val outcomes = remember(runId) { ScenarioSuite.runAll() }
    val passed = outcomes.count { it.passed }
    val compileOutcomes = outcomes.take(ScenarioSuite.compileCases.size)
    val invalidationOutcomes = outcomes.drop(ScenarioSuite.compileCases.size)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of this
                // Column measures a full screen tall, so the bottom ~48dp of
                // the case list (below the back button) could never be
                // scrolled into view.
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.more_scenarios),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.scenario_intro, EngagementCompiler.RULESET_VERSION),
                color = TextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            val allPassed = passed == outcomes.size
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = if (allPassed) BentoTeal else BentoBrick,
                contentColor = BentoOnTile
            ) {
                Text(
                    stringResource(R.string.scenario_passed, passed, outcomes.size),
                    color = BentoOnTile,
                    fontSize = 28.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    if (allPassed) {
                        stringResource(R.string.scenario_gate_holds)
                    } else {
                        stringResource(R.string.scenario_gate_fails)
                    },
                    color = BentoOnTileMuted,
                    fontSize = 14.sp,
                    lineHeight = 19.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                BentoButton(
                    text = stringResource(R.string.scenario_run_again),
                    onClick = { runId++ },
                    containerColor = BentoSurface,
                    contentColor = BentoInk
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            CaseGroup(title = stringResource(R.string.scenario_compile), outcomes = compileOutcomes)
            Spacer(modifier = Modifier.height(20.dp))
            CaseGroup(title = stringResource(R.string.scenario_invalidation), outcomes = invalidationOutcomes)
        }
    }
}

@Composable
private fun CaseGroup(title: String, outcomes: List<ScenarioOutcome>) {
    Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(10.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        outcomes.forEach { outcome ->
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoPill(
                        text = outcome.id,
                        containerColor = if (outcome.passed) BentoTealSoft else BentoBrickSoft,
                        contentColor = if (outcome.passed) BentoTeal else BentoBrick,
                        showDot = false
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    BentoPill(
                        text = if (outcome.passed) stringResource(R.string.scenario_pass) else stringResource(R.string.scenario_fail),
                        containerColor = if (outcome.passed) BentoTeal else BentoBrick,
                        contentColor = BentoOnTile
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(scenarioCaseLabel(outcome.id, outcome.label), color = TextPrimary, fontSize = 14.sp, lineHeight = 19.sp)
                if (!outcome.passed) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val problemLabels = ArrayList<String>(outcome.problems.size)
                    for (problem in outcome.problems) {
                        problemLabels.add(scenarioProblemLabel(problem))
                    }
                    Text(
                        problemLabels.joinToString("; "),
                        color = Danger,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}
