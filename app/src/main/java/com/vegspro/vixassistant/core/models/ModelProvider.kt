package com.vegspro.vixassistant.core.models

enum class ModelProvider(val displayName: String, val defaultBaseUrl: String, val compatibleWithOpenAi: Boolean) {
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", true),
    OPENAI("OpenAI", "https://api.openai.com/v1", true),
    GROK("Grok", "https://api.x.ai/v1", true),
    OLLAMA("Локальная модель (Ollama)", "http://127.0.0.1:11434/v1", true),
    CUSTOM_SERVER("Облачный сервер / свой API", "", true),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta", false)
}

data class ModelConfiguration(
    val provider: ModelProvider,
    val model: String,
    val baseUrl: String = provider.defaultBaseUrl,
    val apiKey: String = "",
    val temperature: Double = 0.4,
    val maxOutputTokens: Int = 2048
) {
    init {
        require(model.isNotBlank())
        require(temperature in 0.0..2.0)
        require(maxOutputTokens in 128..32_768)
    }
}
