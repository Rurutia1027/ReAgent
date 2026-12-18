package com.nageoffer.ai.reagent.framework.validation;

import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.lang.annotation.Documented;

@Documented
@NotBlank(message = "Question cannot be blank")
@Size(max = ChatQuestion.MAX_LENGTH)
public @interface ChatQuestion {
    int MAX_LENGTH = 500;

    String message() default "Question parameter illegal";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload();
}
