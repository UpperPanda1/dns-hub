package org.rafee_m.dnshub.ui.components

import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import org.rafee_m.dnshub.ui.motion.LocalReduceAnimations

/**
 * Material's loading sign with the changing shapes; with *Reduce animations* one of the shapes, standing still. Slowing it down isn't
 * enough: it takes the next shape every 650 ms whatever the animation speed, and would then jump.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingSign(modifier: Modifier = Modifier) {
    if (LocalReduceAnimations.current) {
        ContainedLoadingIndicator(
            progress = { 1f },
            // For a screen reader it is still "in progress", not "100 percent".
            modifier = modifier.clearAndSetSemantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        )
    } else {
        ContainedLoadingIndicator(modifier)
    }
}
