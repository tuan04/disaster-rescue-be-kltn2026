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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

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

        return saveUser;
    }

    @Override
    @Transactional
    public Boolean verifyOtp(OtpVerificationRequest request) {
        boolean isValidOtp = otpRedisService.verifyOtp("opt:" + request.getId(), request.getOtp());
        if (!isValidOtp) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Invalid OTP");
        }
        User existingUser = userRepository.findById(request.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "User not found"));
        existingUser.setValidated(true);
        userRepository.save(existingUser);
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
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Invalid phone number or password");
        }
        boolean isPasswordMatch = passwordEncoder.matches(request.getPassword(), user.getPassword());

        if (!isPasswordMatch) {
            loginAttemptRedisService.recordFailure(phone);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Invalid phone number or password");
        }
        loginAttemptRedisService.reset(phone);

        return toUserInfo(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserInfoResponse getUserInfoForRefresh(UUID userId) {
        User user = userRepository.findById(userId)
                .filter(existing -> !existing.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "User not found"));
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
        System.out.println("Forgot password request for phone: " + phone);
        User user = userRepository.findByPhone(phone);
        if (user == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Phone number not found");
        }

        otpRateLimitService.acquireForgotPasswordPermit(user.getPhone());

        generateAndSendOtp(user.getId(), user.getPhone());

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
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "User not found"));
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Password and confirm password do not match");
        }
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        userRepository.save(user);
        return true;
    }

    private void validateRegister(CitizenRegisterRequest request) {
        boolean existsByPhone = userRepository.existsByPhone(request.getPhone());
        if (existsByPhone) {
            throw new BusinessException(ErrorCode.CONFLICT, "Phone number already exists");
        }
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Password and confirm password do not match");
        }
    }



    private void generateAndSendOtp(UUID userId, String phone) {
        String key = "opt:" + userId;
        String otp = otpRedisService.generateAndSaveOtp(key);
        smsService.sendOtp(phone, otp);
    }
}
