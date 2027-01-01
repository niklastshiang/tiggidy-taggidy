package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.LinkRow
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.openPage
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.update.ActionRow
import ng.tshia.tiggidytaggidy.shell.update.UpdateCard
import ng.tshia.tiggidytaggidy.shell.update.UpdateState
import ng.tshia.tiggidytaggidy.shell.update.lookLine

private const val SOURCE = "https://github.com/niklastshiang/tiggidy-taggidy"

/** A row of the page that opens a web page. */
internal enum class AboutLink(
    @param:StringRes val title: Int,
    @param:StringRes val line: Int,
    val url: String,
) {
    REPORT(R.string.about_report, R.string.about_report_sub, "$SOURCE/issues/new"),
    /** Its address is [textsUrl]'s: it holds the language and the version. */
    TEXTS(R.string.settings_report_title, R.string.settings_report_sub, "$SOURCE/issues/new"),
    CODE(R.string.about_source, R.string.about_source_sub, SOURCE),
    TELEGRAM(R.string.about_telegram, R.string.about_telegram_sub, "https://t.me/tshia_ng"),
    MUSICBRAINZ(R.string.about_mb, R.string.about_mb_sub, "https://musicbrainz.org"),
    COVERS(R.string.about_caa, R.string.about_caa_sub, "https://coverartarchive.org"),
    LRCLIB(R.string.about_lrclib, R.string.about_lrclib_sub, "https://lrclib.net"),
    ACOUSTID(R.string.about_acoustid, R.string.about_acoustid_sub, "https://acoustid.org"),
}

private val JoinIn = listOf(AboutLink.REPORT, AboutLink.TEXTS, AboutLink.CODE, AboutLink.TELEGRAM)
private val Thanks = AboutLink.entries - JoinIn.toSet()

/**
 * The page "About" (SPEC-lively-look 8 to 11): the app's own updates, the news, the ways to join
 * in, the sources the app thanks, what the AI used, and the licences.
 */
@Composable
internal fun AboutPage(scope: SettingScope) {
    val actions = scope.actions
    val context = LocalContext.current
    val updates = scope.state.updates
    if (updates != null) {
        Updates(updates, scope)
        Section(R.string.about_news, SectionRoom)
    }
    Column(
        Modifier.padding(top = if (updates == null) 14.dp else 0.dp),
        Arrangement.spacedBy(3.dp),
    ) {
        LinkRow(
            stringResource(R.string.news_settings_open),
            stringResource(R.string.news_settings_open_sub),
            segmentedShape(0, 2),
            actions.whatIsNew,
            Modifier.ringedAs(R.string.news_settings_open, segmentedShape(0, 2)),
        )
        PageSwitch(aboutSetting(R.string.news_settings_switch), scope, shape = segmentedShape(1, 2))
    }
    Section(R.string.about_join, SectionRoom)
    Links(JoinIn, context)
    Section(R.string.about_thanks, SectionRoom)
    Links(Thanks, context)
    Section(R.string.about_ai, SectionRoom)
    Tokens()
    LinkRow(
        stringResource(R.string.licences_title),
        stringResource(R.string.settings_licences_sub),
        segmentedShape(0, 1),
        actions.licences,
        Modifier.padding(top = 24.dp).ringedAs(R.string.licences_title, segmentedShape(0, 1)),
    )
}

private fun aboutSetting(@StringRes name: Int) =
    settingsOn(SettingsPlace.ABOUT).first { it.name == name }

/**
 * The app's own updates (SPEC-auto-update): the version that was found, the switch, the look at
 * GitHub, and the way to Android's permission where the switch is on without it.
 */
@Composable
private fun Updates(updates: UpdateState, scope: SettingScope) {
    val actions = scope.actions
    UpdateCard(updates, actions.installUpdate, actions.allowUpdates)
    Section(R.string.updates_section, SectionRoom)
    // The card has the same button when there is one.
    val allow = updates.wanted && !updates.allowed && updates.found == null
    val rows = if (allow) 3 else 2
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        PageSwitch(aboutSetting(R.string.updates_switch), scope, shape = segmentedShape(0, rows))
        if (allow) {
            LinkRow(
                stringResource(R.string.updates_allow),
                stringResource(R.string.updates_allow_why),
                segmentedShape(1, rows),
                actions.allowUpdates,
                outside = true,
            )
        }
        ActionRow(
            stringResource(R.string.updates_look),
            lookLine(updates),
            segmentedShape(rows - 1, rows),
            actions.lookForUpdates,
            Modifier.ringedAs(R.string.updates_look, segmentedShape(rows - 1, rows)),
        )
    }
}

private val SectionRoom = Modifier.padding(top = 24.dp, bottom = 8.dp)

@Composable
private fun Links(links: List<AboutLink>, context: Context) {
    val facts =
        stringResource(
            R.string.about_report_text,
            BuildConfig.VERSION_NAME,
            "${Build.MANUFACTURER} ${Build.MODEL}",
            Build.VERSION.RELEASE,
        )
    val language = screenLocale.language
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        links.forEachIndexed { index, link ->
            val shape = segmentedShape(index, links.size)
            LinkRow(
                stringResource(link.title),
                stringResource(link.line),
                shape,
                onClick = {
                    val url =
                        when (link) {
                            AboutLink.REPORT -> reportUrl(link.url, facts)
                            AboutLink.TEXTS -> textsUrl(language, BuildConfig.VERSION_NAME)
                            else -> link.url
                        }
                    val _ = openPage(context, url)
                },
                Modifier.ringedAs(link.title, shape),
                outside = true,
            )
        }
    }
}

/** GitHub's form for a bug at [form] with [facts] below the place to write. */
internal fun reportUrl(form: String, facts: String): String =
    "$form?body=" + Uri.encode("\n\n\n---\n$facts")

/**
 * GitHub's form for a mistake in the texts (`.github/ISSUE_TEMPLATE/translation.yml`), with what
 * the app knows filled in. Nothing is sent before the owner sends the form there.
 */
internal fun textsUrl(language: String, version: String): String =
    "$SOURCE/issues/new?template=translation.yml&language=$language&version=$version"

@Composable
private fun Tokens() {
    val colors = MaterialTheme.colorScheme
    val locale = screenLocale
    val billions =
        NumberFormat.getNumberInstance(locale)
            .apply {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }
            .format(AiUsage.TOKENS / 1e9)
    val cached = (AiUsage.FROM_CACHE * 100.0 / AiUsage.TOKENS).roundToInt()
    val day =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(AiUsage.UNTIL)
    Column(
        Modifier.fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(26.dp))
            .padding(18.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.about_tokens, billions),
            color = colors.onPrimaryContainer,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        for (text in
            listOf(
                stringResource(R.string.about_tokens_what, AiUsage.LAST_RELEASE, cached),
                stringResource(R.string.about_tokens_until, day),
            )) {
            Text(
                text,
                color = colors.onPrimaryContainer,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
    }
}
