package com.nageoffer.ai.reagent.framework.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Shared question constraint for RAG and Agent chat entry points.
 * The 500-character cap is sized for GET query strings.
 */
@Documented
@NotBlank(message = "Question cannot be blank")
@Size(max = ChatQuestion.MAX_LENGTH, message = "Question is too long, max " + ChatQuestion.MAX_LENGTH + " characters")
@Constraint(validatedBy = {})
@Target({ElementType.PARAMETER, ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
public @interface ChatQuestion {
    int MAX_LENGTH = 500;

    String message() default "Question parameter illegal";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
