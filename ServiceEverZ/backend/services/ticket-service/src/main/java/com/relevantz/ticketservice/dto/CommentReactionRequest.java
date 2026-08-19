package com.relevantz.ticketservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class CommentReactionRequest {

    @NotNull(message = "UserId is required")
    private String userId;

    /**
     * Must be one of the supported values: LIKE, ACKNOWLEDGED, THANKS
     */
    @NotBlank(message = "Emoji is required")
    private String emoji;

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getEmoji() { return emoji; }
    public void setEmoji(String emoji) { this.emoji = emoji; }
}
