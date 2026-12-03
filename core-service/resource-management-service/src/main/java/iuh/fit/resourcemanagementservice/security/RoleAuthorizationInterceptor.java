package iuh.fit.resourcemanagementservice.security;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class RoleAuthorizationInterceptor implements HandlerInterceptor {

    private static final String HEADER_USER_ID = "X-User-Id";
    private static final String HEADER_USER_ROLE = "X-User-Role";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        RequireRoles annotation = handlerMethod.getMethodAnnotation(RequireRoles.class);
        if (annotation == null) {
            annotation = handlerMethod.getBeanType().getAnnotation(RequireRoles.class);
        }
        if (annotation == null) {
            return true;
        }

        String userId = request.getHeader(HEADER_USER_ID);
        String rawRole = request.getHeader(HEADER_USER_ROLE);
        if (userId == null || userId.isBlank() || rawRole == null || rawRole.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Vui lòng đăng nhập để thực hiện thao tác này");
        }

        String normalizedRole = rawRole.trim().toUpperCase(Locale.ROOT);
        if (normalizedRole.startsWith("ROLE_")) {
            normalizedRole = normalizedRole.substring("ROLE_".length());
        }

        String[] allowedRoles = annotation.value();
        if (allowedRoles.length > 0) {
            Set<String> allowedSet = Arrays.stream(allowedRoles)
                    .map(r -> r.trim().toUpperCase(Locale.ROOT))
                    .collect(Collectors.toSet());
            if (!allowedSet.contains(normalizedRole)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
            }
        }

        return true;
    }
}
