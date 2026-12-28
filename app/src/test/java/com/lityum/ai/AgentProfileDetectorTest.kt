package com.lityum.ai

import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.AgentProfileDetector
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentProfileDetectorTest {

    @Test
    fun respectsExplicitProfileSelection() {
        assertEquals(AgentProfile.CODING, AgentProfileDetector.detect("araştır haberleri", AgentProfile.CODING))
        assertEquals(AgentProfile.LOGIC, AgentProfileDetector.detect("html yaz", AgentProfile.LOGIC))
    }

    @Test
    fun autoDetectsCodingResearchAndLogicPrompts() {
        assertEquals(
            AgentProfile.CODING,
            AgentProfileDetector.detect("index.html dosyasına patch uygula ve css bug düzelt", AgentProfile.AUTO)
        )
        assertEquals(
            AgentProfile.RESEARCH,
            AgentProfileDetector.detect("güncel benchmark sonuçlarını araştır ve karşılaştır", AgentProfile.AUTO)
        )
        assertEquals(
            AgentProfile.LOGIC,
            AgentProfileDetector.detect("bu algoritma karmaşıklığını matematik olarak ispatla ve doğrula", AgentProfile.AUTO)
        )
    }
}
