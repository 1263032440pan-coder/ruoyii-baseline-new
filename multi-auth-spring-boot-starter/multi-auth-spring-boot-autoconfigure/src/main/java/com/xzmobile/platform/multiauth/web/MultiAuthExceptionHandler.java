package com.xzmobile.platform.multiauth.web;

import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Aspect 5: Scoped exception handler strictly confined to {@link MultiAuthController}
 * so host application controller advice is never hijacked.
 */
@RestControllerAdvice(basePackageClasses = MultiAuthController.class)
public class MultiAuthExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(MultiAuthExceptionHandler.class);

    @ExceptionHandler(MultiAuthException.class)
    public ResponseEntity<MultiAuthErrorResponse> handleMultiAuthException(MultiAuthException ex) {
        log.debug("multi-auth exception code={} status={} message={}",
                ex.getCode(), ex.getHttpStatus(), ex.getMessage());
        return ResponseEntity
                .status(ex.getHttpStatus())
                .body(MultiAuthErrorResponse.of(ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<MultiAuthErrorResponse> handleBadRequest(Exception ex) {
        return ResponseEntity
                .status(AuthErrorCode.BAD_REQUEST.getDefaultHttpStatus())
                .body(MultiAuthErrorResponse.of(AuthErrorCode.BAD_REQUEST.getCode(), ex.getMessage()));
    }
}
