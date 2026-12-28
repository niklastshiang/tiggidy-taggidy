package ng.tshia.tiggidytaggidy.shell.parts

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.settings.LARGE

/** The top of the settings and the screens below them: the way back and the [title]. */
@Composable
fun ScreenTop(title: String, onBack: () -> Unit, steps: List<TextUnit> = HeroSteps) {
    Row(
        Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onClick = onBack, Modifier.size(56.dp)) {
            Icon(
                painterResource(R.drawable.ic_back),
                contentDescription = stringResource(R.string.song_back),
            )
        }
        HeroText(title, Modifier.weight(1f), steps)
    }
}

/** The heading of a section. */
@Composable
fun Section(@StringRes title: Int, modifier: Modifier) {
    Text(
        stringResource(title),
        modifier.padding(horizontal = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight(720),
    )
}

/** What a section is about, below its heading. */
@Composable
fun SectionHint(@StringRes text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

/** A [name] with a small [line] below it, when there is one. */
@Composable
fun NameAndLine(name: String, line: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            name,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 17.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight(550),
        )
        if (line == null) return@Column
        Text(
            line,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}

/** [name] and [line] with a [button] at the end, or under them where the letters are large. */
@Composable
internal fun RowScope.TextAndButton(name: String, line: String?, button: @Composable () -> Unit) {
    if (LocalDensity.current.fontScale > LARGE) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            NameAndLine(name, line)
            button()
        }
    } else {
        NameAndLine(name, line, Modifier.weight(1f))
        button()
    }
}

/**
 * A row that opens another screen: [name] and [line], and an arrow to the right. With [outside] it
 * opens a web page, which another sign says.
 */
@Composable
fun LinkRow(
    name: String,
    line: String,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outside: Boolean = false,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(start = 18.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NameAndLine(name, line, Modifier.weight(1f))
        Icon(
            painterResource(if (outside) R.drawable.ic_open_page else R.drawable.ic_chevron_right),
            contentDescription = null,
            Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
