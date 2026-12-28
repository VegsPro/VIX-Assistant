package com.vegspro.vixassistant.core.models

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelClientTest {
    @Test fun extractsReplyFromIncompletePlannerJson() {
        assertEquals("Привет", ModelClient.extractPartialReply("""{"reply":"Привет"""))
    }

    @Test fun decodesNewlineInStreamedReply() {
        assertEquals("Первая строка\nВторая", ModelClient.extractPartialReply("""{"reply":"Первая строка\nВторая"""))
    }

    @Test fun decodesEscapedQuotesInStreamedReply() {
        assertEquals("Скажи \"привет\"", ModelClient.extractPartialReply("{\\"reply\\":\\"Скажи \\\\"привет\\\\""))
    }

    @Test fun ignoresPlannerJsonUntilReplyFieldBegins() {
        assertEquals("", ModelClient.extractPartialReply("""{"actions":[{"toolId":"android.local_command"}]"""))
    }
}
