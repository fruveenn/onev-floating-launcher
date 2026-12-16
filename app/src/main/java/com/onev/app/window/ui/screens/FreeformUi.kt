package com.onev.app.window.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.onev.app.window.R
import com.onev.app.window.floating.FreeformCapability
import com.onev.app.window.floating.FreeformReport

@Composable
fun freeformHeadline(report: FreeformReport): String = stringResource(
    when (report.capability) {
        FreeformCapability.SUPPORTED -> R.string.freeform_headline_supported
        FreeformCapability.NOT_REPORTED -> R.string.freeform_headline_not_reported
        FreeformCapability.LOW_RAM -> R.string.freeform_headline_low_ram
    },
)

@Composable
fun freeformExplanation(report: FreeformReport): String = stringResource(
    when (report.capability) {
        FreeformCapability.SUPPORTED -> R.string.freeform_expl_supported
        FreeformCapability.NOT_REPORTED -> R.string.freeform_expl_not_reported
        FreeformCapability.LOW_RAM -> R.string.freeform_expl_low_ram
    },
)
