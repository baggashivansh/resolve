package in.resolve;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Map;

@Controller
class StaticPagesController {
    private final JdbcClient jdbc;

    StaticPagesController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/")
    String home() {
        return "forward:/index.html";
    }

    @GetMapping({"/cases/", "/case/", "/evidence/", "/demo/"})
    String page(jakarta.servlet.http.HttpServletRequest request) {
        return "forward:" + request.getRequestURI() + "index.html";
    }

    @GetMapping("/health")
    @ResponseBody
    Map<String, String> health() {
        try {
            jdbc.sql("select 1").query(Integer.class).single();
            return Map.of("status", "UP");
        } catch (DataAccessException exception) {
            throw new ApiErrors.Failure(HttpStatus.SERVICE_UNAVAILABLE, "unavailable");
        }
    }
}
