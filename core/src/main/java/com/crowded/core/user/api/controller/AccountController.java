package com.crowded.core.user.api.controller;

import com.crowded.core.shared.api.controller.CurrentUser;
import com.crowded.core.shared.api.controller.SessionCookies;
import com.crowded.core.user.api.dto.AccountResponse;
import com.crowded.core.user.api.dto.ChangeLocationConsentRequest;
import com.crowded.core.user.api.dto.DeleteAccountRequest;
import com.crowded.core.user.api.dto.LocationConsentResponse;
import com.crowded.core.user.api.mapper.AccountApiMapper;
import com.crowded.core.user.application.dto.DeleteAccountCommand;
import com.crowded.core.user.application.service.AccountDeletionService;
import com.crowded.core.user.application.service.AccountService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user, which each app reads at start-up to know which pages to show (ADR 0021). */
@RestController
public class AccountController {

  private final AccountService service;
  private final AccountDeletionService deletion;
  private final AccountApiMapper mapper;
  private final SessionCookies cookies;

  AccountController(
      AccountService service,
      AccountDeletionService deletion,
      AccountApiMapper mapper,
      SessionCookies cookies) {
    this.service = service;
    this.deletion = deletion;
    this.mapper = mapper;
    this.cookies = cookies;
  }

  /** 200 with the signed-in user; 401 when no one is. */
  @GetMapping("/me")
  public AccountResponse current(@AuthenticationPrincipal Jwt token) {
    return mapper.toResponse(service.current(CurrentUser.id(token)));
  }

  /** Grants or withdraws the participant's location consent (SR-009). */
  @PutMapping("/me/location-consent")
  public LocationConsentResponse changeLocationConsent(
      @Valid @RequestBody ChangeLocationConsentRequest request,
      @AuthenticationPrincipal Jwt token) {
    return new LocationConsentResponse(
        service.changeLocationConsent(CurrentUser.id(token), request.granted()));
  }

  /** Deletes the participant's account for good and signs them out. */
  @DeleteMapping("/me")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(
      @Valid @RequestBody DeleteAccountRequest request,
      @AuthenticationPrincipal Jwt token,
      HttpServletResponse response) {
    deletion.delete(new DeleteAccountCommand(CurrentUser.id(token), request.password()));
    cookies.clear(response);
  }
}
