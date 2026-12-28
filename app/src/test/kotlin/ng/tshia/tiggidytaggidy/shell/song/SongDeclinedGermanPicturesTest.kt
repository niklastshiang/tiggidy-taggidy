package ng.tshia.tiggidytaggidy.shell.song

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pictures of the card "Declined by you", in German. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h4000dp-xhdpi")
class SongDeclinedGermanPicturesTest : SongDeclinedPictures("de")
