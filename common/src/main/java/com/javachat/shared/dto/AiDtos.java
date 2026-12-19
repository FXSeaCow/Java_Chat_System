package com.javachat.shared.dto;

public final class AiDtos {
    private AiDtos() {
    }

    public enum Action { SUGGEST, REWRITE, SUMMARIZE }

    public record ChatRequest(Long conversationId, String prompt, Action action) {
    }

    public record ChatResponse(
            long requestId,
            String response,
            String model,
            int inputTokens,
            int outputTokens) {
    }
}
