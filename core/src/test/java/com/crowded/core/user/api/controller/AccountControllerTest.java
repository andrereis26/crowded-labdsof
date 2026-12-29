package com.crowded.core.user.api.controller;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crowded.core.shared.api.controller.SessionCookies;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.infrastructure.config.SecurityConfiguration;
import com.crowded.core.user.api.mapper.AccountApiMapperImpl;
import com.crowded.core.user.application.dto.AccountOverview;
import com.crowded.core.user.application.dto.DeleteAccountCommand;
import com.crowded.core.user.application.service.AccountDeletionService;
import com.crowded.core.user.application.service.AccountService;
import com.crowded.core.user.domain.model.Role;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(
    controllers = AccountController.class,
    properties = "JWT_PUBLIC_KEY_LOCATION=file:unused.pem")
@Import({SecurityConfiguration.class, AccountApiMapperImpl.class, SessionCookies.class})
class AccountControllerTest {

  private static final UUID USER = UUID.randomUUID();

  @Autowired private MockMvc mockMvc;
  @MockitoBean private AccountService service;
  @MockitoBean private AccountDeletionService accountDeletion;
  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private Clock clock;

  @Test
  void saysWhetherTheParticipantGaveLocationConsent() throws Exception {
    when(service.current(USER))
        .thenReturn(
            new AccountOverview(
                USER, "ana@crowded.test", null, Role.PARTICIPANT, null, null, true));

    mockMvc
        .perform(asUser(get("/me")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value("PARTICIPANT"))
        .andExpect(jsonPath("$.locationConsentGranted").value(true));
  }

  @Test
  void namesTheMemberAndTheirOrganization() throws Exception {
    when(service.current(USER))
        .thenReturn(
            new AccountOverview(
                USER,
                "rita@ribeira.pt",
                "Rita",
                Role.ORGANIZATION_MEMBER,
                UUID.randomUUID(),
                "Ribeira Live",
                null));

    mockMvc
        .perform(asUser(get("/me")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Rita"))
        .andExpect(jsonPath("$.organizationName").value("Ribeira Live"));
  }

  @Test
  void grantsOrWithdrawsLocationConsent() throws Exception {
    when(service.changeLocationConsent(USER, false)).thenReturn(false);

    mockMvc
        .perform(asUser(consent("{\"granted\":false}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.granted").value(false));
    mockMvc.perform(asUser(consent("{}"))).andExpect(status().isBadRequest());
  }

  private static MockHttpServletRequestBuilder consent(String body) {
    return put("/me/location-consent").contentType(MediaType.APPLICATION_JSON).content(body);
  }

  private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request) {
    return request.with(jwt().jwt(token -> token.subject(USER.toString())));
  }

  @Test
  void deletesTheAccountAndClearsTheBrowsersCookies() throws Exception {
    mockMvc
        .perform(asUser(deletion("{\"password\":\"certa\"}"))) // ggignore
        .andExpect(status().isNoContent())
        .andExpect(
            header()
                .stringValues(
                    "Set-Cookie",
                    contains(
                        allOf(startsWith("crowded_access=;"), containsString("Max-Age=0")),
                        allOf(startsWith("crowded_refresh=;"), containsString("Max-Age=0")))));

    verify(accountDeletion).delete(new DeleteAccountCommand(USER, "certa")); // ggignore
  }

  @Test
  void keepsTheSessionWhenThePasswordIsWrongOrMissing() throws Exception {
    doThrow(new NotAllowedException("WRONG_PASSWORD", "The password is wrong."))
        .when(accountDeletion)
        .delete(new DeleteAccountCommand(USER, "errada")); // ggignore

    mockMvc
        .perform(asUser(deletion("{\"password\":\"errada\"}"))) // ggignore
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"))
        .andExpect(header().doesNotExist("Set-Cookie"));
    mockMvc.perform(asUser(deletion("{}"))).andExpect(status().isBadRequest());
  }

  private static MockHttpServletRequestBuilder deletion(String body) {
    return delete("/me").contentType(MediaType.APPLICATION_JSON).content(body);
  }
}
