package ng.tshia.tiggidytaggidy.shell.wrapup

const val WRAP_UP_RECORDS_TAG = "wrap-up-records"

/** Where the middle of a record is and how large it is, in the measure of the field. */
internal data class RecordPlace(val x: Float, val y: Float, val side: Float)

/** Places for [songs] records in a field, all of one size. */
internal fun recordPlaces(songs: Int, wide: Float, high: Float): List<RecordPlace> =
    if (songs == 0) listOf(RecordPlace(wide / 2, high / 2, minOf(wide, high))) else emptyList()
