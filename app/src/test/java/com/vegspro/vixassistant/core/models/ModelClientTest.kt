package com.vegspro.vixassistant.core.models

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelClientTest {
    @Test fun extractsReplyFromIncompletePlannerJson() {
        assertEquals("Привет", ModelClient.extractPartialReply("""{"reply":"Привет"""))
    }

    @Test fun decodesJsonEscapesInStreamedReply() {
        assertEquals("Первая строка\nВторая \"цитата\"", ModelClient.extractPartialReply("""{"reply":"Первая строка\\nВторая \\"цитата\\""""))
    }

    @Test fun ignoresPlannerJsonUntilReplyFieldBegins() {
        assertEquals("", ModelClient.extractPartialReply("""{"actions":[{"toolId":"android.local_command"}]"""))
    }
}
