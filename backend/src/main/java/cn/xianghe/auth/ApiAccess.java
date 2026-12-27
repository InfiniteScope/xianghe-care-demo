package cn.xianghe.auth;

import cn.xianghe.common.BizException;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
public class ApiAccess implements WebMvcConfigurer {
    private final SessionService sessions;
    public ApiAccess(SessionService sessions) { this.sessions = sessions; }

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                response.setHeader("Cache-Control", "no-store");
                // 同源应用，所有写请求要求专用请求头，不开放跨域。
                if (!request.getMethod().equals("GET") && !"1".equals(request.getHeader("X-Xianghe"))) {
                    throw BizException.denied();
                }
                if (!request.getRequestURI().equals("/api/login")) {
                    request.setAttribute("actor", sessions.current(request));
                }
                return true;
            }
        }).addPathPatterns("/api/**");
    }
}
