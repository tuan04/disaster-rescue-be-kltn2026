package iuh.fit.userservice.service.impl;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import iuh.fit.userservice.dto.request.*;
import iuh.fit.userservice.dto.response.UserInfoResponse;
import iuh.fit.userservice.entity.User;
import iuh.fit.userservice.enums.RoleEnum;
import iuh.fit.userservice.redis.LoginAttemptRedisService;
import iuh.fit.userservice.redis.OtpRateLimitService;
import iuh.fit.userservice.redis.OtpRedisService;
import iuh.fit.userservice.repository.UserRepository;
import iuh.fit.userservice.service.AuthService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import iuh.fit.common.logging.BusinessLog;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@AllArgsConstructor
@Service
public class AuthServiceImpl implements AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpRedisService otpRedisService;
    private final LoginAttemptRedisService loginAttemptRedisService;
    private final OtpRateLimitService otpRateLimitService;
    private final SmsService smsService;


    @Override
    @Transactional
    public User registerCitizen(CitizenRegisterRequest request) {
        validateRegister(request);

        User user = User.builder()
                .phone(request.getPhone())
                .fullName(request.getFullName())
                .password(passwordEncoder.encode(request.getPassword()))
                .birthDate(request.getBirthDate())
                .sex(request.getSex())
                .isValidated(false)
                .role(RoleEnum.CITIZEN)
                .isDeleted(false)
                .build();
        User saveUser = userRepository.saveAndFlush(user);

        otpRateLimitService.acquireForgotPasswordPermit(user.getPhone());

        generateAndSendOtp(saveUser.getId(), saveUser.getPhone());

        BusinessLog.afterCommit(log, "event=citizen_registered service=user-service userId={}", saveUser.getId());
        return saveUser;
    }

    @Override
    @Transactional
    public Boolean verifyOtp(OtpVerificationRequest request) {
        boolean isValidOtp = otpRedisService.verifyOtp("opt:" + request.getId(), request.getOtp());
        if (!isValidOtp) {
            log.warn("event=registration_otp_rejected service=user-service reason=invalid_otp");
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Mã OTP không hợp lệ hoặc đã hết hạn");
        }
        User existingUser = userRepository.findById(request.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy người dùng"));
        existingUser.setValidated(true);
        userRepository.save(existingUser);
        BusinessLog.afterCommit(log, "event=registration_verified service=user-service userId={}", existingUser.getId());
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public UserInfoResponse login(LoginRequest request) {
        String phone = request.getPhoneNumber();

        loginAttemptRedisService.checkAllowed(phone);

        User user = userRepository.findByPhone(request.getPhoneNumber());
        if (user == null) {
            loginAttemptRedisService.recordFailure(phone);
            log.warn("event=login_rejected service=user-service reason=invalid_credentials");
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Số điện thoại hoặc mật khẩu không chính xác");
        }
        boolean isPasswordMatch = passwordEncoder.matches(request.getPassword(), user.getPassword());

        if (!isPasswordMatch) {
            loginAttemptRedisService.recordFailure(phone);
            log.warn("event=login_rejected service=user-service reason=invalid_credentials");
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Số điện thoại hoặc mật khẩu không chính xác");
        }
        loginAttemptRedisService.reset(phone);
        log.info("event=credentials_verified service=user-service userId={}", user.getId());

        return toUserInfo(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserInfoResponse getUserInfoForRefresh(UUID userId) {
        User user = userRepository.findById(userId)
                .filter(existing -> !existing.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "Không tìm thấy người dùng"));
        return toUserInfo(user);
    }

    private UserInfoResponse toUserInfo(User user) {
        return UserInfoResponse.builder()
                .id(user.getId())
                .teamId(user.getVolunteerProfile() != null ? user.getVolunteerProfile().getTeamId() : null)
                .fullName(user.getFullName())
                .role(user.getEffectiveRole())
                .phone(user.getPhone())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public UserInfoResponse forgotPasswordRequest(String phone) {
        User user = userRepository.findByPhone(phone);
        if (user == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy số điện thoại trong hệ thống");
        }

        otpRateLimitService.acquireForgotPasswordPermit(user.getPhone());

        generateAndSendOtp(user.getId(), user.getPhone());
        log.info("event=password_reset_otp_requested service=user-service userId={}", user.getId());

        return UserInfoResponse.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .role(user.getEffectiveRole())
                .phone(user.getPhone())
                .build();
    }

    @Override
    @Transactional
    public Boolean resetPassword(UUID id, ResetPasswordRequest request) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy người dùng"));
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Mật khẩu và xác nhận mật khẩu không khớp");
        }
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        userRepository.save(user);
        BusinessLog.afterCommit(log, "event=password_reset service=user-service userId={}", user.getId());
        return true;
    }

    private void validateRegister(CitizenRegisterRequest request) {
        boolean existsByPhone = userRepository.existsByPhone(request.getPhone());
        if (existsByPhone) {
            throw new BusinessException(ErrorCode.CONFLICT, "Số điện thoại đã được đăng ký");
        }
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Mật khẩu và xác nhận mật khẩu không khớp");
        }
    }



    private void generateAndSendOtp(UUID userId, String phone) {
        String key = "opt:" + userId;
        String otp = otpRedisService.generateAndSaveOtp(key);
        smsService.sendOtp(phone, otp);
    }
}
