package com.healthtrackai.app.feature.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.healthtrackai.app.R
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun overviewNumber(value: BigDecimal): String = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).apply {
    maximumFractionDigits = 2
}.format(value)

@Composable
fun ActivityOverview.cardValue(): String = when (status) {
    OverviewSummaryStatus.LOADING -> stringResource(R.string.overview_loading)
    OverviewSummaryStatus.SIGN_IN_REQUIRED -> stringResource(R.string.overview_sign_in)
    OverviewSummaryStatus.AVAILABLE -> when {
        minutes != null -> stringResource(R.string.overview_minutes, overviewNumber(minutes))
        sessions != null -> stringResource(R.string.overview_sessions, overviewNumber(sessions))
        else -> stringResource(R.string.overview_partial)
    }
    OverviewSummaryStatus.NO_DATA -> stringResource(R.string.overview_no_activity)
    OverviewSummaryStatus.PARTIAL -> stringResource(R.string.overview_partial)
    else -> stringResource(R.string.overview_load_failed)
}

@Composable
fun ActivityOverview.cardSubtitle(): String = when (status) {
    OverviewSummaryStatus.SIGN_IN_REQUIRED -> stringResource(R.string.overview_activity_sign_in)
    OverviewSummaryStatus.AVAILABLE -> listOfNotNull(
        sessions?.let { stringResource(R.string.overview_sessions, overviewNumber(it)) },
        stringResource(R.string.polish_manual_source),
    ).joinToString(" · ")
    OverviewSummaryStatus.NO_DATA -> stringResource(R.string.overview_record_activity)
    OverviewSummaryStatus.UNAVAILABLE -> error ?: stringResource(R.string.overview_load_failed)
    else -> stringResource(R.string.overview_activity_today)
}

@Composable
fun SleepOverview.cardValue(): String = when (status) {
    OverviewSummaryStatus.LOADING -> stringResource(R.string.overview_loading)
    OverviewSummaryStatus.SIGN_IN_REQUIRED -> stringResource(R.string.overview_sign_in)
    OverviewSummaryStatus.AVAILABLE -> minutes?.let {
        val total = it.toInt()
        val h = total / 60
        val m = total % 60
        when {
            h > 0 && m > 0 -> "${h}g ${m}p"
            h > 0 -> "${h}g"
            else -> stringResource(R.string.overview_minutes, overviewNumber(it))
        }
    } ?: stringResource(R.string.overview_partial)
    OverviewSummaryStatus.NO_DATA -> stringResource(R.string.overview_sleep_no_data)
    OverviewSummaryStatus.PARTIAL -> stringResource(R.string.overview_partial)
    OverviewSummaryStatus.NOT_SYNCED -> stringResource(R.string.overview_not_synced)
    OverviewSummaryStatus.CHOOSE_SOURCE -> stringResource(R.string.overview_select_source)
    OverviewSummaryStatus.UNAVAILABLE -> stringResource(R.string.overview_load_failed)
}

@Composable
fun SleepOverview.cardSubtitle(source: OverviewSleepSource?): String = when (status) {
    OverviewSummaryStatus.SIGN_IN_REQUIRED -> stringResource(R.string.overview_sleep_sign_in)
    OverviewSummaryStatus.NOT_SYNCED -> stringResource(R.string.overview_connect_sleep)
    OverviewSummaryStatus.CHOOSE_SOURCE -> stringResource(R.string.overview_sleep_range)
    OverviewSummaryStatus.AVAILABLE -> {
        val displayDate = runCatching { LocalDate.parse(date).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrDefault(date.orEmpty())
        val srcLabel = source?.sourceApp?.takeIf(String::isNotBlank) ?: stringResource(R.string.polish_manual_source)
        stringResource(R.string.overview_sleep_day, displayDate, srcLabel)
    }
    OverviewSummaryStatus.NO_DATA -> stringResource(R.string.overview_sleep_no_recent)
    OverviewSummaryStatus.UNAVAILABLE -> error ?: stringResource(R.string.overview_load_failed)
    else -> source?.sourceApp ?: stringResource(R.string.overview_sleep_range)
}
