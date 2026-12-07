package team.lepisode.leptube.spike

import android.app.Service
import android.content.Intent
import android.os.IBinder

class SpikeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
