package com.jeiel85.motionpointer

/**
 * 보고서 전송 성공·실패를 세어, 연속 실패가 [threshold]번 쌓였을 때와 그 뒤 다시 성공했을 때만 알린다.
 * 한두 번의 일시적 실패로 안내가 깜빡이지 않게 하고, 매 보고(최대 100Hz)마다 UI를 갱신하지 않게 한다.
 */
class DeliveryMonitor(private val threshold: Int = DEFAULT_THRESHOLD) {
    enum class Change { NONE, FAILING, RECOVERED }

    private var consecutiveFailures = 0
    private var failing = false

    fun record(delivered: Boolean): Change {
        if (delivered) {
            consecutiveFailures = 0
            if (!failing) return Change.NONE
            failing = false
            return Change.RECOVERED
        }

        consecutiveFailures++
        if (failing || consecutiveFailures < threshold) return Change.NONE
        failing = true
        return Change.FAILING
    }

    companion object {
        const val DEFAULT_THRESHOLD = 5
    }
}
