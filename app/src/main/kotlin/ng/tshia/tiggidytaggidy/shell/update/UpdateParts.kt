package ng.tshia.tiggidytaggidy.shell.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.list.OfferCard
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateWork

/** The two answers to the card above the songs. */
class UpdateOffer(val onYes: () -> Unit, val onNo: () -> Unit)

/** The card above the songs that asks once whether the app updates itself (SPEC-auto-update 2). */
@Composable
internal fun UpdateOfferCard(offer: UpdateOffer) =
    OfferCard(
        R.drawable.ic_setup_models,
        stringResource(R.string.updates_offer_title),
        stringResource(R.string.updates_offer_text),
        no = stringResource(R.string.updates_offer_no),
        yes = stringResource(R.string.updates_offer_yes),
        onNo = offer.onNo,
        onYes = offer.onYes,
    )

/**
 * The version that was found, at the top of the page "About": what becomes of it and the button for
 * who does not want to wait, or the one that leads to Android's permission. Nothing without one.
 */
@Composable
internal fun UpdateCard(state: UpdateState, onInstall: () -> Unit, onAllow: () -> Unit) {
    val found = state.found ?: return
    val colors = MaterialTheme.colorScheme
    val lines = cardLines(state)
    Column(
        Modifier.padding(top = 14.dp)
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(26.dp))
            .padding(18.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.updates_found, "${found.number}"),
            Modifier.semantics { heading() },
            color = colors.onPrimaryContainer,
            fontSize = 19.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight(720),
        )
        for (line in lines) {
            Text(line, color = colors.onPrimaryContainer, fontSize = 14.sp, lineHeight = 20.sp)
        }
        if (state.work == null) {
            Button(
                onClick = if (state.allowed) onInstall else onAllow,
                Modifier.padding(top = 4.dp).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Text(
                    stringResource(
                        if (state.allowed) R.string.updates_install else R.string.updates_allow,
                    ),
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}

/** What the card says below its title. */
@Composable
private fun cardLines(state: UpdateState): List<String> {
    val context = LocalContext.current
    val bytes = state.found?.bytes ?: 0L
    val size = Formatter.formatShortFileSize(context, bytes)
    val work =
        when (val work = state.work) {
            null -> null
            UpdateWork.Queued -> stringResource(R.string.updates_queued)
            is UpdateWork.Downloading ->
                stringResource(
                    R.string.settings_model_partial,
                    Formatter.formatShortFileSize(context, work.done),
                    size,
                )
            UpdateWork.WaitsForSong -> stringResource(R.string.updates_waits_song)
            UpdateWork.Installing -> stringResource(R.string.updates_installing)
        }
    if (work != null) return listOf(work)
    val problem =
        when (state.problem) {
            // The row below says it: this version was found before.
            null,
            UpdateProblem.NO_ANSWER -> null
            UpdateProblem.DOWNLOAD -> R.string.updates_problem_download
            UpdateProblem.NO_SPACE -> R.string.updates_problem_space
            UpdateProblem.NOT_OURS -> R.string.updates_problem_not_ours
            UpdateProblem.INSTALL -> R.string.updates_problem_install
        }
    return listOfNotNull(
        problem?.let { stringResource(it) },
        stringResource(
            if (state.comesByItself) R.string.updates_by_itself else R.string.updates_size,
            size,
        ),
        if (state.allowed) null else stringResource(R.string.updates_allow_why),
    )
}

/** How the last look at GitHub ended, under "Look for updates now". */
@Composable
internal fun lookLine(state: UpdateState): String {
    val checkedAt = state.checkedAt
    return when {
        state.looking -> stringResource(R.string.updates_looking)
        state.problem == UpdateProblem.NO_ANSWER -> stringResource(R.string.updates_no_answer)
        state.found != null -> stringResource(R.string.updates_found, "${state.found.number}")
        checkedAt == null -> stringResource(R.string.updates_never)
        else ->
            stringResource(
                R.string.updates_current,
                BuildConfig.VERSION_NAME,
                DateUtils.formatDateTime(
                    LocalContext.current,
                    checkedAt,
                    DateUtils.FORMAT_SHOW_DATE or
                        DateUtils.FORMAT_SHOW_TIME or
                        DateUtils.FORMAT_ABBREV_MONTH or
                        DateUtils.FORMAT_NO_YEAR,
                ),
            )
    }
}

/** A row that does something here: [name] and, read out when it changes, how it stands. */
@Composable
internal fun ActionRow(
    name: String,
    line: String,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NameAndLine(
        name,
        line,
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 60.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

/**
 * What a turn of the switch does: [change] keeps it, and when it is turned on without Android's
 * permission ([allowed]) the page for that opens (SPEC-auto-update 7).
 */
internal fun updateSwitch(
    context: Context,
    allowed: Boolean,
    change: (Boolean) -> Unit,
): (Boolean) -> Unit = { on ->
    change(on)
    if (on && !allowed) openInstallPermission(context)
}

/** Android's page "Install unknown apps" for this app. */
internal fun openInstallPermission(context: Context) {
    val page =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri(),
        )
    try {
        context.startActivity(page)
    } catch (e: ActivityNotFoundException) {
        // The row "Allow installing" stays, so the page says what is missing.
        Log.w("TiggidyUpdates", "this phone has no page for the permission: $e")
    }
}
