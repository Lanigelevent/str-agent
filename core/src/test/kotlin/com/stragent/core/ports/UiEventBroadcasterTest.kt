package com.stragent.core.ports

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * T-258：单例状态隔离钩子——测试结束后可清空订阅者，避免跨用例串台。
 */
class UiEventBroadcasterTest {

    @AfterTest
    fun cleanUp() = UiEventBroadcaster.resetForTests()

    @Test
    fun `订阅后可观测 重置后清空`() {
        val received = mutableListOf<String>()
        UiEventBroadcaster.subscribe("t-258") { received.add(it) }
        assertTrue(UiEventBroadcaster.hasSubscribers(), "订阅后应有订阅者")
        received.clear() // subscribe 会立即回一帧 connected
        UiEventBroadcaster.resetForTests()
        assertFalse(UiEventBroadcaster.hasSubscribers(), "重置后应无订阅者")
        UiEventBroadcaster.broadcast("after-reset", "t-258")
        assertTrue(received.isEmpty(), "重置后广播不应再送达旧订阅：$received")
    }
}
