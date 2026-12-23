package com.krikbuzz.ai.client;

import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;

/**
 * Vendor-independent contract for LLM text generation providers.
 */
public interface AIProviderClient {

    String providerName();

    boolean isAvailable();

    AIResponse generate(String prompt, AICallOptions options);
}
