package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind

/**
 * The card under the bar when another name is known for the song (SPEC-names 8; drawing
 * `release5/Main.dc.html`): the question, why it is asked, "Keep" and "Use".
 */
@Composable
internal fun NameCard(suggestion: Suggestion, onKeep: () -> Unit, onUse: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp)
            .fillMaxWidth()
            .background(colors.tertiaryContainer, RoundedCornerShape(32.dp))
            .padding(start = 20.dp, top = 18.dp, end = 16.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(R.string.song_name_kicker),
            color = colors.onTertiaryContainer,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight(650),
        )
        Text(
            stringResource(R.string.song_name_question, suggestion.title, suggestion.artist),
            Modifier.semantics { heading() },
            color = colors.onTertiaryContainer,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight(720),
        )
        Text(
            stringResource(suggestion.kind.why),
            color = colors.onTertiaryContainer,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextButton(
                onKeep,
                Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer),
            ) {
                Text(stringResource(R.string.song_name_keep), fontWeight = FontWeight(650))
            }
            Button(
                onUse,
                Modifier.heightIn(min = 48.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.tertiary,
                        contentColor = colors.onTertiary,
                    ),
            ) {
                Text(stringResource(R.string.song_name_use), fontWeight = FontWeight(650))
            }
        }
    }
}

private val SuggestionKind.why: Int
    get() =
        when (this) {
            SuggestionKind.MISSPELT -> R.string.song_name_why_misspelt
            SuggestionKind.SWAPPED -> R.string.song_name_why_swapped
            SuggestionKind.HEARD -> R.string.song_name_why_heard
        }
