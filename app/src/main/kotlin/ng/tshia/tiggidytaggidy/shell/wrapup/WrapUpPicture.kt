package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R

/** The tag of a picture in the choice of shapes, for tests; the shape's name follows. */
const val WRAP_UP_PICTURE_TAG = "wrap-up-picture-"

/** One page of [up] with what it needs to be drawn as a picture. */
class PicturePage(
    val up: WrapUp,
    val page: WrapPage,
    val stops: List<TourStop>,
    val moodWord: @Composable (String) -> String,
)

/**
 * [page] at rest as a picture of [shape], drawn in its real size whatever the phone, recorded into
 * [layer] and shown as small as there is room.
 */
@Composable
internal fun PagePicture(
    page: PicturePage,
    shape: PictureShape,
    layer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    val clock = remember { StoryClock(moves = false) }
    val look = lookOf(page.page)
    Box(
        modifier
            .aspectRatio(shape.width.toFloat() / shape.height)
            .clearAndSetSemantics {}
            .layout { content, room ->
                val drawn = content.measure(Constraints.fixed(shape.width, shape.height))
                layout(room.maxWidth, room.maxHeight) {
                    drawn.placeWithLayer(0, 0) {
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = room.maxWidth.toFloat() / shape.width
                        scaleY = room.maxHeight.toFloat() / shape.height
                    }
                }
            }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
            .wrapGround(look, clock),
    ) {
        // A dp is a pixel here, so that a picture is the same from every phone.
        CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
            Box(Modifier.fillMaxSize().padding(vertical = shape.clear.dp)) {
                PictureSize(PICTURE_TALL, largest = Float.MAX_VALUE, widest = shape.width) {
                    val scene = WrapScene(clock, rememberWrapWords(), look, still = true)
                    Page(page.page, page.up, page.stops, scene, WrapUpTaps(), page.moodWord)
                    // The first and the last page have a place of their own for it.
                    if (page.page != WrapPage.FINALE && page.page != WrapPage.OPENING) {
                        Signature(
                            page.up,
                            look,
                            Modifier.align(Alignment.BottomStart)
                                .padding(horizontal = 28.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Both pictures of [page] to choose from; a tap on one gives its shape and its drawing. */
@Composable
internal fun PictureChoice(
    page: PicturePage,
    onChoose: (PictureShape, GraphicsLayer) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Text(
            stringResource(R.string.wrap_share_what),
            Modifier.padding(bottom = 16.dp).semantics { heading() },
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight(800),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (shape in PictureShape.entries) {
                val layer = rememberGraphicsLayer()
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .testTag(WRAP_UP_PICTURE_TAG + shape.name)
                        .clickable(role = Role.Button) { onChoose(shape, layer) }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(PREVIEW_HEIGHT), contentAlignment = Alignment.Center) {
                        PagePicture(page, shape, layer, Modifier.clip(RoundedCornerShape(16.dp)))
                    }
                    Text(
                        stringResource(shape.title),
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight(700),
                    )
                    Text(
                        stringResource(shape.goesTo),
                        Modifier.fillMaxWidth().padding(top = 2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

private val PictureShape.title: Int
    get() =
        when (this) {
            PictureShape.STORY -> R.string.wrap_share_story
            PictureShape.POST -> R.string.wrap_share_post
        }

private val PictureShape.goesTo: Int
    get() =
        when (this) {
            PictureShape.STORY -> R.string.wrap_share_story_for
            PictureShape.POST -> R.string.wrap_share_post_for
        }

/** A picture needs no room for the buttons, so its page may be drawn larger. */
private const val PICTURE_TALL = 720f
private val PREVIEW_HEIGHT = 240.dp
