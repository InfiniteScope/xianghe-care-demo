package cn.xianghe.auth;

import cn.xianghe.common.BizException;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
public class ApiAccess implements WebMvcConfigurer {
    private final SessionService sessions;
    private volatile boolean ready;

    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void onReady() { ready=true; }

    public ApiAccess(SessionService sessions) { this.sessions = sessions; }

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                response.setHeader("Cache-Control", "no-store");
                if (!ready) throw new BizException(503,"系统正在准备资料，请稍后重试");
                // 同源应用，所有写请求要求专用请求头，不开放跨域。
                if (!request.getMethod().equals("GET") && !"1".equals(request.getHeader("X-Xianghe"))) {
                    throw BizException.denied();
                }
                if (!java.util.Set.of("/api/login","/api/activate").contains(request.getRequestURI())) {
                    request.setAttribute("actor", sessions.current(request));
                }
                return true;
            }
        }).addPathPatterns("/api/**");
    }
}
