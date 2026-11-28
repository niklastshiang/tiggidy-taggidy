package ng.tshia.tiggidytaggidy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.core.version as coreVersion

/** The only screen on Day 1: shows that the app and its Rust core run, and their versions. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                DayOne(release = BuildConfig.VERSION_NAME.toInt(), core = coreVersion().toInt())
            }
        }
    }
}

@Composable
fun DayOne(release: Int, core: Int) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.day_one, release, core))
        }
    }
}
