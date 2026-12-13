package in.resolve;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

@RestControllerAdvice
public class ApiErrors extends RequestBodyAdviceAdapter {
    public static final int REQUEST_BODY_LIMIT = 32 * 1024;

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage message, MethodParameter parameter, Type targetType,
                                           Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
        // Request bodies are JSON DTOs. Multipart uploads are handled by the servlet container.
        byte[] body = message.getBody().readNBytes(REQUEST_BODY_LIMIT + 1);
        if (body.length > REQUEST_BODY_LIMIT) throw new Failure(HttpStatus.CONTENT_TOO_LARGE, "request_too_large");
        return new HttpInputMessage() {
            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(body);
            }

            @Override
            public HttpHeaders getHeaders() {
                return message.getHeaders();
            }
        };
    }

    public static class Failure extends RuntimeException {
        private final HttpStatus status;
        private final String code;

        public Failure(HttpStatus status, String code) {
            this.status = status;
            this.code = code;
        }
    }

    @ExceptionHandler(Failure.class)
    ProblemDetail failure(Failure failure) {
        return problem(failure.status, failure.code);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail invalidBody(HttpMessageNotReadableException exception) {
        return exception.contains(tools.jackson.core.exc.StreamConstraintsException.class)
                ? problem(HttpStatus.CONTENT_TOO_LARGE, "request_too_large") : malformed();
    }

    @ExceptionHandler({ServletRequestBindingException.class,
            MethodArgumentTypeMismatchException.class})
    ProblemDetail malformed() {
        return problem(HttpStatus.BAD_REQUEST, "invalid_request");
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ProblemDetail oversizedAttachment() {
        return problem(HttpStatus.CONTENT_TOO_LARGE, "attachment_too_large");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException exception) {
        var problem = problem(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_fields");
        problem.setProperty("fieldErrors", exception.getFieldErrors().stream()
                .map(error -> error.getField()).distinct().toList());
        return problem;
    }

    static ProblemDetail problem(HttpStatus status, String code) {
        var result = ProblemDetail.forStatus(status);
        result.setProperty("code", code);
        return result;
    }
}
