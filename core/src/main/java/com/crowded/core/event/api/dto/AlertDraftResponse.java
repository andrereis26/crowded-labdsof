package com.crowded.core.event.api.dto;

/**
 * Response of {@code POST /events/{eventId}/alerts/draft}: a message written by AI, which the
 * member reviews, edits and sends as an alert, and the facts the AI was given.
 */
public record AlertDraftResponse(String message, AlertFactsResponse facts) {}
