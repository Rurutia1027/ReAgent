package com.nageoffer.ai.reagent.framework.errorcode;

/**
 * Base error-code enum.
 *
 * <p>
 * Defines common standard error codes following Alibaba's error-code convention:
 * <ul>
 *   <li>Type A: client-side errors (Client Error)</li>
 *   <li>Type B: system execution errors (Service Error)</li>
 *   <li>Type C: third-party / remote service errors (Remote Error)</li>
 * </ul>
 * Shared via the framework package so services do not redefine the same codes.
 * </p>
 */
public enum BaseErrorCode implements IErrorCode {

    // ========== Type A: client-side errors ==========

    /**
     * Level-1 macro code: client error
     */
    CLIENT_ERROR("A000001", "Client error"),

    // ========== A01 user registration errors ==========

    /**
     * Level-2 macro code: user registration error
     */
    USER_REGISTER_ERROR("A000100", "User registration error"),

    /**
     * Username validation failed
     */
    USER_NAME_VERIFY_ERROR("A000110", "Username validation failed"),

    /**
     * Username already exists
     */
    USER_NAME_EXIST_ERROR("A000111", "Username already exists"),

    /**
     * Username contains sensitive words
     */
    USER_NAME_SENSITIVE_ERROR("A000112", "Username contains sensitive words"),

    /**
     * Username contains special characters
     */
    USER_NAME_SPECIAL_CHARACTER_ERROR("A000113", "Username contains special characters"),

    /**
     * Password validation failed
     */
    PASSWORD_VERIFY_ERROR("A000120", "Password validation failed"),

    /**
     * Password is too short
     */
    PASSWORD_SHORT_ERROR("A000121", "Password is too short"),

    /**
     * Phone number format validation failed
     */
    PHONE_VERIFY_ERROR("A000151", "Phone number format validation failed"),

    // ========== A02 idempotency errors ==========

    /**
     * Idempotent token is empty
     */
    IDEMPOTENT_TOKEN_NULL_ERROR("A000200", "Idempotent token is empty"),

    /**
     * Idempotent token has already been used or is invalid
     */
    IDEMPOTENT_TOKEN_DELETE_ERROR("A000201", "Idempotent token has already been used or is invalid"),

    // ========== A03 query parameter errors ==========

    /**
     * Query result size exceeds the maximum limit
     */
    SEARCH_AMOUNT_EXCEEDS_LIMIT("A000300", "Query result size exceeds the maximum limit"),

    // ========== Type B: system execution errors ==========

    /**
     * Level-1 macro code: system execution error
     */
    SERVICE_ERROR("B000001", "System execution error"),

    /**
     * Level-2 macro code: system execution timeout
     */
    SERVICE_TIMEOUT_ERROR("B000100", "System execution timeout"),

    // ========== Type C: third-party service errors ==========

    /**
     * Level-1 macro code: error when invoking third-party service(s)
     */
    REMOTE_ERROR("C000001", "Error invoking third-party service");

    /**
     * Error code
     */
    private final String code;

    /**
     * Error message
     */
    private final String message;

    /**
     * @param code    error code
     * @param message error message
     */
    BaseErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
