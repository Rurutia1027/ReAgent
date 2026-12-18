package com.nageoffer.ai.reagent.framework.web;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotRoleException;
import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.StrUtil;
import com.nageoffer.ai.reagent.framework.convention.Result;
import com.nageoffer.ai.reagent.framework.errorcode.BaseErrorCode;
import com.nageoffer.ai.reagent.framework.exception.AbstractException;
import com.nageoffer.ai.reagent.framework.exception.ClientException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.fileupload.impl.FileSizeLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Optional;

/**
 * Global exception handler
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    @Value("${spring.servlet.multipart.max-file-size:50MB}")
    private String maxFileSize;

    @Value("${spring.servlet.multipart.max-request-size:100MB}")
    private String maxRequestSize;

    @SneakyThrows
    @ExceptionHandler(value = MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> validExceptionHandler(HttpServletRequest request,
                                                              HttpServletResponse response,
                                                              MethodArgumentNotValidException ex) {
        BindingResult bindingResult = ex.getBindingResult();
        FieldError firstFieldError = CollectionUtil.getFirst(bindingResult.getFieldErrors());
        String exceptionStr = Optional.of(firstFieldError)
                .map(FieldError::getDefaultMessage)
                .orElse(StrUtil.EMPTY);
        log.error("[{}] {} [ex] {}", request.getMethod(), getUrl(request), exceptionStr);
        return jsonError(response, Results.failure(BaseErrorCode.CLIENT_ERROR.code(), exceptionStr));
    }

    @ExceptionHandler(value = HandlerMethodValidationException.class)
    public ResponseEntity<Result<Void>> methodValidationExceptionHandler(HttpServletRequest request,
                                                                         HttpServletResponse response,
                                                                         HandlerMethodValidationException ex) {
        String message = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream())
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(StrUtil::isNotBlank)
                .findFirst()
                .orElse("Request parameter(s) illegal");
        log.warn("[{}] {} [ex] {}", request.getMethod(), getUrl(request), message);
        return jsonError(response, Results.failure(BaseErrorCode.CLIENT_ERROR.code(), message));
    }


    @ExceptionHandler(value = {AbstractException.class})
    public ResponseEntity<Result<Void>> abstractException(HttpServletRequest request,
                                                          HttpServletResponse response,
                                                          AbstractException ex) {
        if (ex.getCause() != null) {
            log.error("[{}] {} [ex] {}", request.getMethod(), getUrl(request), ex, ex.getCause());
            return jsonError(response, Results.failure(ex));
        }

        if (ex instanceof ClientException) {
            log.warn("[{}] {} [client] code={} msg={}", request.getMethod(), getUrl(request), ex.getErrorCode(), ex.getErrorMessage());
            return jsonError(response, Results.failure(ex));
        }
        StringBuilder stackTraceBuilder = new StringBuilder();
        stackTraceBuilder.append(ex.getClass().getName()).append(": ").append(ex.getErrorMessage()).append("\n");
        StackTraceElement[] stackTrace = ex.getStackTrace();
        for (int i = 0; i < Math.min(5, stackTrace.length); i++) {
            stackTraceBuilder.append("\tat ").append(stackTrace[i]).append("\n");
        }
        log.error("[{}] {} [ex] {} \n\n{}", request.getMethod(), getUrl(request), ex, stackTraceBuilder);
        return jsonError(response, Results.failure(ex));
    }

    @ExceptionHandler(value = NotLoginException.class)
    public ResponseEntity<Result<Void>> notLoginException(HttpServletRequest request,
                                                          HttpServletResponse response,
                                                          NotLoginException ex) {
        log.warn("[{}] {} [auth] not-login: {}", request.getMethod(), getUrl(request), ex.getMessage());
        return jsonError(response, Results.failure(BaseErrorCode.CLIENT_ERROR.code(),
                "User not login or login timeout"));
    }

    @ExceptionHandler(value = NotRoleException.class)
    public ResponseEntity<Result<Void>> notRoleException(HttpServletRequest request,
                                                         HttpServletResponse response,
                                                         NotRoleException ex) {
        log.warn("[{}] {} [auth] no-role: {}", request.getMethod(), getUrl(request), ex.getMessage());
        return jsonError(response, Results.failure(BaseErrorCode.CLIENT_ERROR.code(),
                "Permission not allowed"));
    }

    @ExceptionHandler(value = MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Void>> maxUploadSizeExceededException(HttpServletRequest request,
                                                                       HttpServletResponse response,
                                                                       MaxUploadSizeExceededException ex) {
        log.warn("[{}] {} [upload] file size exceeded length {}", request.getMethod(),
                getUrl(request), ex.getMessage());
        String message;
        if (ex.getCause() instanceof IllegalStateException
                && ex.getCause().getCause() instanceof FileSizeLimitExceededException) {
            message =
                    "Upload file exceeds maximum length, single file " +
                            "maximum size: " + maxFileSize;
        } else {
            message =
                    "Upload file exceeds limitation, single request " +
                            "maximum size allowed: " + maxRequestSize;
        }
        return jsonError(response, Results.failure(BaseErrorCode.CLIENT_ERROR.code(), message));
    }


    @ExceptionHandler(value = Throwable.class)
    public ResponseEntity<Result<Void>> defaultErrorHandler(HttpServletRequest request,
                                                            HttpServletResponse response,
                                                            Throwable throwable) {
        log.error("[{}] {} ", request.getMethod(), getUrl(request), throwable);
        return jsonError(response, Results.failure());
    }

    private ResponseEntity<Result<Void>> jsonError(HttpServletResponse response, Result<Void> result) {
        if (response.isCommitted()) {
            return null;
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result);
    }

    private String getUrl(HttpServletRequest request) {
        return request.getRequestURL().toString();
    }
}
