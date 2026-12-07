package team.lepisode.leptube.spike

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** logcat(태그 LEPTUBE_SPIKE)과 시험 화면에 같은 로그를 남긴다. */
object SpikeLog {
    private const val TAG = "LEPTUBE_SPIKE"
    private const val MAX_LINES = 300
    private val buffer = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.KOREA)

    val lines: List<String>
        get() = synchronized(buffer) { buffer.toList() }

    fun log(message: String) {
        Log.i(TAG, message)
        synchronized(buffer) {
            buffer.addLast("${timeFormat.format(Date())} $message")
            while (buffer.size > MAX_LINES) buffer.removeFirst()
        }
    }
}
