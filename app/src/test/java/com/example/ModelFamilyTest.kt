package com.example

import com.example.domain.ai.ModelManager
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelFamilyTest {
    @Test fun `file names pick the prompt template`() {
        assertEquals(ModelManager.Family.CHATML, ModelManager.familyOf("Qwen2.5-1.5B-Instruct_q8.task"))
        assertEquals(ModelManager.Family.CHATML, ModelManager.familyOf("phi-3-mini.task"))
        assertEquals(ModelManager.Family.GEMMA, ModelManager.familyOf("gemma3-1b-it-int4.task"))
        assertEquals(ModelManager.Family.GEMMA, ModelManager.familyOf("model.task"))
    }
}
