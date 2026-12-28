package com.serhat.bankingtransactionapi.service;

import com.serhat.bankingtransactionapi.dto.LoginRequest;
import com.serhat.bankingtransactionapi.dto.RegisterRequest;
import com.serhat.bankingtransactionapi.entity.User;
import com.serhat.bankingtransactionapi.exception.BadRequestException;
import com.serhat.bankingtransactionapi.exception.InvalidCredentialsException;
import com.serhat.bankingtransactionapi.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    // Same message for unknown user and wrong password, so attackers cannot find out which usernames exist
    private static final String INVALID_CREDENTIALS = "Invalid username or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public String register(RegisterRequest request) {

        if (userRepository.findByUsername(request.getUsername()).isPresent()) {
            throw new BadRequestException("Username already exists");
        }

        User user = new User();
        user.setUsername(request.getUsername());
        user.setPassword(passwordEncoder.encode(request.getPassword()));

        userRepository.save(user);

        return "User registered successfully";
    }

    public String login(LoginRequest request) {

        User user = userRepository.findByUsername(request.getUsername())
                .orElseThrow(() -> new InvalidCredentialsException(INVALID_CREDENTIALS));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new InvalidCredentialsException(INVALID_CREDENTIALS);
        }

        // 🔥 JWT TOKEN üret
        return jwtService.generateToken(user.getUsername());
    }
}