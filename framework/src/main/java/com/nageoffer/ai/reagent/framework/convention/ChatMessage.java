package com.nageoffer.ai.reagent.framework.convention;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Chat message entity.
 *
 * <p>
 * A vendor-neutral abstraction for one turn in an LLM conversation:
 * <ul>
 *   <li>{@link Role#SYSTEM} — system prompt that sets behavior and rules</li>
 *   <li>{@link Role#USER} — end-user input</li>
 *   <li>{@link Role#ASSISTANT} — model (assistant) reply</li>
 * </ul>
 * Keep this shape shared across providers so routing / memory / persistence
 * do not depend on a single vendor SDK type.
 * </p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessage {

    /**
     * Message role in the conversation.
     */
    public enum Role {
        /**
         * System role: rules, persona, style constraints, etc.
         */
        SYSTEM,

        /**
         * User role: the human's question or input.
         */
        USER,

        /**
         * Assistant role: content returned by the model.
         */
        ASSISTANT;

        /**
         * Resolve a role from a string (case-insensitive).
         *
         * @param value role name
         * @return matching {@link Role}
         * @throws IllegalArgumentException if {@code value} matches no role
         */
        public static Role fromString(String value) {
            for (Role role : Role.values()) {
                if (role.name().equalsIgnoreCase(value)) {
                    return role;
                }
            }
            throw new IllegalArgumentException("Invalid role type: " + value);
        }
    }

    /**
     * How the message finished (useful for streaming / cancellation / moderation).
     */
    public enum MessageStatus {
        /**
         * Completed normally
         */
        NORMAL,
        /**
         * Stream or generation was interrupted / cancelled
         */
        INTERRUPTED,
        /**
         * Rejected by safety / policy checks
         */
        REJECTED
    }

    /**
     * Role of this message (system / user / assistant).
     */
    private Role role;

    /**
     * Visible text content of the message.
     */
    private String content;

    /**
     * Deep-thinking / chain-of-thought text (typically only for {@link Role#ASSISTANT}).
     */
    private String thinkingContent;

    /**
     * Deep-thinking duration in seconds (typically only for {@link Role#ASSISTANT}).
     */
    private Integer thinkingDuration;

    private List<SourceRef> sources;

    private List<GroundingChunk> retrievedChunks;

    private String replyToMessageId;

    private MessageStatus messageStatus = MessageStatus.NORMAL;

    public ChatMessage(Role role, String content) {
        this.role = role;
        this.content = content;
    }

    public ChatMessage(Role role, String content, MessageStatus messageStatus) {
        this.role = role;
        this.content = content;
        this.messageStatus = messageStatus;
    }

    public static ChatMessage system(String content) {
        return new ChatMessage(Role.SYSTEM, content);
    }

    public static ChatMessage user(String content) {
        return new ChatMessage(Role.USER, content);
    }

    public static ChatMessage assistant(String content) {
        return new ChatMessage(Role.ASSISTANT, content);
    }

    public static ChatMessage assistant(String content, String thinkingContent) {
        return assistant(content, thinkingContent, null);
    }

    public static ChatMessage assistant(String content, String thinkingContent,
                                        Integer thinkingDuration) {
        ChatMessage message = new ChatMessage(Role.ASSISTANT, content);
        message.setThinkingContent(thinkingContent);
        message.setThinkingDuration(thinkingDuration);
        return message;
    }


}
