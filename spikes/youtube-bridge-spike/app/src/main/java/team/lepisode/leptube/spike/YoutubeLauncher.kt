package team.lepisode.leptube.spike

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

const val YOUTUBE_PACKAGE = "com.google.android.youtube"

object YoutubeLauncher {
    /** 영상 ID로 공식 유튜브 앱을 연다. 백그라운드에서 막히는지는 실기기 시험(T2, T3)으로 확인한다. */
    fun launch(context: Context, videoId: String) {
        val primary = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$videoId"))
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId"))
        for (intent in listOf(primary, fallback)) {
            intent.setPackage(YOUTUBE_PACKAGE)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                SpikeLog.log("유튜브 앱 열기 요청: $videoId (${intent.data})")
                return
            } catch (e: ActivityNotFoundException) {
                SpikeLog.log("유튜브 앱 열기 실패(${intent.data}): ${e.message}")
            } catch (e: SecurityException) {
                SpikeLog.log("유튜브 앱 열기 거부(${intent.data}): ${e.message}")
            }
        }
    }
}
