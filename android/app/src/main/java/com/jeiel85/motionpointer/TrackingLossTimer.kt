package com.jeiel85.motionpointer

/**
 * 마커 추적 손실을 프레임 수가 아니라 시간으로 판정한다.
 * 카메라 FPS가 기기·조명에 따라 15~30으로 바뀌어도 손실 안내와 버튼 해제가 같은 시간에 일어나게 한다.
 *
 * 처음에는 "찾는 중"이다. 상태가 바뀔 때만 [Event.FOUND]·[Event.LOST]를 돌려주므로,
 * 호출하는 쪽은 매 프레임 UI를 갱신하지 않아도 된다.
 */
class TrackingLossTimer(private val timeoutNanos: Long = DEFAULT_TIMEOUT_NANOS) {
    enum class Event { NONE, FOUND, LOST }

    private var lastSeenNanos = 0L
    private var tracking = false

    /** 카메라 프레임 하나를 처리한 결과. [found]는 마커 네 개와 호모그래피를 얻었는지. */
    fun onFrame(found: Boolean, nowNanos: Long): Event {
        if (found) {
            lastSeenNanos = nowNanos
            if (tracking) return Event.NONE
            tracking = true
            return Event.FOUND
        }

        if (!tracking || nowNanos - lastSeenNanos < timeoutNanos) return Event.NONE
        tracking = false
        return Event.LOST
    }

    companion object {
        /** 30fps의 약 7프레임, 15fps의 약 4프레임. 짧은 손가락 가림이나 한두 프레임 오검출은 넘긴다. */
        const val DEFAULT_TIMEOUT_NANOS = 250_000_000L
    }
}
