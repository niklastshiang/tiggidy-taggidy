package ng.tshia.tiggidytaggidy.shell

import android.graphics.Insets
import android.view.WindowInsets

/** A phone on its side with the camera at the left, [wide] pixels of the screen. */
fun cameraOnTheLeft(wide: Int): WindowInsets =
    WindowInsets.Builder()
        .setInsets(WindowInsets.Type.displayCutout(), Insets.of(wide, 0, 0, 0))
        .build()
