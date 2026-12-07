package team.lepisode.leptube.spike

import android.service.notification.NotificationListenerService

// 알림 내용은 쓰지 않는다. 이 서비스가 허용돼 있어야 다른 앱의 미디어 세션을 읽을 수 있다.
class YoutubeListenerService : NotificationListenerService()
