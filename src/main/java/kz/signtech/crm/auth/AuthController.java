package kz.signtech.crm.auth;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kz.signtech.crm.auth.AuthDtos.ChangePasswordRequest;
import kz.signtech.crm.auth.AuthDtos.LoginRequest;
import kz.signtech.crm.auth.AuthDtos.LoginResponse;
import kz.signtech.crm.manager.ManagerDtos.ManagerDto;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Авторизация")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        return service.login(req.login(), req.password());
    }

    @GetMapping("/me")
    public ManagerDto me(CurrentUser user) {
        return service.me(user.id());
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest req, CurrentUser user) {
        service.changePassword(user.id(), req.currentPassword(), req.newPassword());
    }

    @ExceptionHandler(BadCredentialsException.class)
    ProblemDetail badCredentials(BadCredentialsException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
        pd.setProperty("code", "bad_credentials");
        return pd;
    }
}
