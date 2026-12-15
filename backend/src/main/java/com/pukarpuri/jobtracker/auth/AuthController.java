package com.pukarpuri.jobtracker.auth;

import com.pukarpuri.jobtracker.auth.AuthDtos.LoginRequest;
import com.pukarpuri.jobtracker.auth.AuthDtos.RegisterRequest;
import com.pukarpuri.jobtracker.auth.AuthDtos.SessionResponse;
import com.pukarpuri.jobtracker.auth.AuthDtos.UserResponse;
import com.pukarpuri.jobtracker.user.AppUserDetailsService;
import com.pukarpuri.jobtracker.user.AppUserPrincipal;
import com.pukarpuri.jobtracker.user.User;
import com.pukarpuri.jobtracker.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Session-based sign-in. The session lives in an HttpOnly cookie, which scripts cannot read,
 * and every state-changing request must carry a CSRF token (see SecurityConfig).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final LoginRateLimiter rateLimiter;
    private final MeterRegistry metrics;

    public AuthController(UserRepository users, PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager, SecurityContextRepository securityContextRepository,
            LoginRateLimiter rateLimiter, MeterRegistry metrics) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.rateLimiter = rateLimiter;
        this.metrics = metrics;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public UserResponse register(@Valid @RequestBody RegisterRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        rateLimiter.check(request.getRemoteAddr(), null);
        String email = AppUserDetailsService.normalizeEmail(body.email());
        if (users.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }
        users.save(new User(email, passwordEncoder.encode(body.password()), body.displayName().trim()));
        // Sign the new user straight in.
        return signIn(email, body.password(), request, response);
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        String email = AppUserDetailsService.normalizeEmail(body.email());
        rateLimiter.check(request.getRemoteAddr(), email);   // before BCrypt, which is deliberately slow
        try {
            UserResponse user = signIn(email, body.password(), request, response);
            metrics.counter("auth.attempts", "outcome", "success").increment();
            return user;
        } catch (AuthenticationException e) {
            metrics.counter("auth.attempts", "outcome", "failure").increment();
            throw e;
        }
    }

    @GetMapping("/me")
    public SessionResponse me(@AuthenticationPrincipal AppUserPrincipal principal) {
        return principal == null
                ? new SessionResponse(false, null)
                : new SessionResponse(true, UserResponse.from(principal));
    }

    private UserResponse signIn(String email, String password,
            HttpServletRequest request, HttpServletResponse response) {
        // Throws BadCredentialsException (-> 401) if the email or password is wrong.
        Authentication auth = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(email, password));

        // New session id on sign-in, so a session id set before login cannot be reused (session fixation).
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        return UserResponse.from((AppUserPrincipal) auth.getPrincipal());
    }
}
