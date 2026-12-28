package com.lityum.ai

import com.lityum.ai.ai.CallLoopGuard
import com.lityum.ai.ai.LoopGuardDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLoopGuardTest {

    @Test
    fun canonicalizesObjectKeysRegardlessOfOrder() {
        val a = CallLoopGuard.canonicalizeArgs("""{"b": 2, "a": {"y": true, "x": 1}}""")
        val b = CallLoopGuard.canonicalizeArgs("""{"a":{"x":1,"y":true},"b":2}""")
        assertEquals(a, b)
    }

    @Test
    fun warnsOnSecondRepeatAndPausesOnThirdThenAllowsOnce() {
        val guard = CallLoopGuard(warnAtCount = 2, pauseAtCount = 3)
        val first = guard.recordAndCheck("workspace_tool", """{"path":"a.kt","action":"read_lines"}""")
        assertTrue(first is LoopGuardDecision.Allow)

        val second = guard.recordAndCheck("workspace_tool", """{"action":"read_lines","path":"a.kt"}""")
        assertTrue(second is LoopGuardDecision.WarnModel)
        assertEquals(2, (second as LoopGuardDecision.WarnModel).repeatCount)

        val third = guard.recordAndCheck("workspace_tool", """{"action":"read_lines","path":"a.kt"}""")
        assertTrue(third is LoopGuardDecision.PauseForUser)
        val fp = (third as LoopGuardDecision.PauseForUser).fingerprint

        guard.allowOnce(fp)
        val afterApprove = guard.recordAndCheck("workspace_tool", """{"action":"read_lines","path":"a.kt"}""")
        assertTrue(afterApprove is LoopGuardDecision.Allow)
    }
}
