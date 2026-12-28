package com.serhat.bankingtransactionapi;

import com.serhat.bankingtransactionapi.dto.LoginRequest;
import com.serhat.bankingtransactionapi.dto.RegisterRequest;
import com.serhat.bankingtransactionapi.entity.User;
import com.serhat.bankingtransactionapi.exception.BadRequestException;
import com.serhat.bankingtransactionapi.exception.InvalidCredentialsException;
import com.serhat.bankingtransactionapi.repository.UserRepository;
import com.serhat.bankingtransactionapi.service.AuthService;
import com.serhat.bankingtransactionapi.service.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    private LoginRequest loginRequest(String username, String password) {
        LoginRequest request = new LoginRequest();
        request.setUsername(username);
        request.setPassword(password);
        return request;
    }

    @Test
    void login_ShouldReturnToken_WhenCredentialsAreCorrect() {
        when(userRepository.findByUsername("serhat")).thenReturn(Optional.of(new User("serhat", "hashed")));
        when(passwordEncoder.matches("Password123", "hashed")).thenReturn(true);
        when(jwtService.generateToken("serhat")).thenReturn("jwt-token");

        assertEquals("jwt-token", authService.login(loginRequest("serhat", "Password123")));
    }

    @Test
    void login_ShouldGiveSameError_ForUnknownUserAndWrongPassword() {
        when(userRepository.findByUsername("nobody")).thenReturn(Optional.empty());
        when(userRepository.findByUsername("serhat")).thenReturn(Optional.of(new User("serhat", "hashed")));
        when(passwordEncoder.matches("wrong-password", "hashed")).thenReturn(false);

        InvalidCredentialsException unknownUser = assertThrows(InvalidCredentialsException.class,
                () -> authService.login(loginRequest("nobody", "whatever1")));
        InvalidCredentialsException wrongPassword = assertThrows(InvalidCredentialsException.class,
                () -> authService.login(loginRequest("serhat", "wrong-password")));

        // An attacker must not be able to tell the two cases apart
        assertEquals(unknownUser.getMessage(), wrongPassword.getMessage());
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void register_ShouldThrowBadRequest_WhenUsernameAlreadyExists() {
        RegisterRequest request = new RegisterRequest();
        request.setUsername("serhat");
        request.setPassword("Password123");

        when(userRepository.findByUsername("serhat")).thenReturn(Optional.of(new User("serhat", "hashed")));

        assertThrows(BadRequestException.class, () -> authService.register(request));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void register_ShouldSaveHashedPassword_WhenUsernameIsFree() {
        RegisterRequest request = new RegisterRequest();
        request.setUsername("serhat");
        request.setPassword("Password123");

        when(userRepository.findByUsername("serhat")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("Password123")).thenReturn("hashed");

        authService.register(request);

        verify(userRepository).save(argThat(user -> "hashed".equals(user.getPassword())));
    }
}
