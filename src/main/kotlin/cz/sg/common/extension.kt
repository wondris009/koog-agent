package cz.sg.cz.sg.common

fun Long.toTimestampString(): String {
    val hours = this / 3_600_000
    val minutes = (this % 3_600_000) / 60_000
    val seconds = (this % 60_000) / 1_000
    val millis = this % 1_000
    return "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, millis)
}
