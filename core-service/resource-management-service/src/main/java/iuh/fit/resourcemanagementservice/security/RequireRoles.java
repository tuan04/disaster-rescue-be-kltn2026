package iuh.fit.resourcemanagementservice.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Ràng buộc xác thực và phân quyền theo vai trò (dựa trên header X-User-Id / X-User-Role
 * đã được API Gateway xác thực JWT và gắn lại).
 * - Nếu value() rỗng: chỉ yêu cầu đã đăng nhập (bất kỳ vai trò hợp lệ nào).
 * - Nếu value() có danh sách vai trò: yêu cầu vai trò người gọi thuộc danh sách đó.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRoles {
    String[] value() default {};
}
