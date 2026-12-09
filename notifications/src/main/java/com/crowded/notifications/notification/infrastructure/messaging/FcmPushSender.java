package com.crowded.notifications.notification.infrastructure.messaging;

import com.crowded.notifications.notification.domain.model.PushMessage;
import com.crowded.notifications.notification.domain.model.PushResult;
import com.crowded.notifications.notification.domain.repository.PushSender;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Sends pushes through the FCM HTTP v1 API (ADR 0010), authenticated with a Google service account
 * kept as a secret. Without one, push is off: every push reports {@link PushResult#UNAVAILABLE},
 * and the notification center still has the notification.
 */
@Component
class FcmPushSender implements PushSender {

  private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);

  static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  /** An access token is renewed this long before it expires, so none expires on its way. */
  private static final Duration RENEW_BEFORE = Duration.ofMinutes(5);

  private final ServiceAccount account;
  private final RestClient http;
  private final ObjectMapper json;
  private final Clock clock;
  private String accessToken;
  private Instant accessTokenExpiresAt = Instant.MIN;

  FcmPushSender(
      @Value("${crowded.push.fcm.service-account:}") String serviceAccount,
      @Value("${crowded.push.fcm.url}") URI fcmUrl,
      ObjectMapper json,
      Clock clock) {
    this.json = json;
    this.clock = clock;
    this.account = serviceAccount.isBlank() ? null : ServiceAccount.parse(serviceAccount, json);
    JdkClientHttpRequestFactory requests =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
    requests.setReadTimeout(TIMEOUT);
    this.http = RestClient.builder().baseUrl(fcmUrl.toString()).requestFactory(requests).build();
    if (account == null) {
      log.warn("Push is off: no FCM service account is configured");
    } else {
      log.info("Push goes through FCM project {}", account.projectId());
    }
  }

  @Override
  public PushResult send(PushMessage message) {
    if (account == null) {
      return PushResult.UNAVAILABLE;
    }
    try {
      String bearer = accessToken();
      http.post()
          .uri("/v1/projects/{project}/messages:send", account.projectId())
          .headers(headers -> headers.setBearerAuth(bearer))
          .contentType(MediaType.APPLICATION_JSON)
          .body(Map.of("message", body(message)))
          .retrieve()
          .toBodilessEntity();
      return PushResult.SENT;
    } catch (RestClientResponseException e) {
      return refused(e);
    } catch (RestClientException | JOSEException e) {
      log.warn("FCM could not be reached: {}", e.getMessage());
      return PushResult.UNAVAILABLE;
    }
  }

  /** The FCM message: shown by the phone's system, with the data the app opens it from. */
  private static Map<String, Object> body(PushMessage message) {
    return Map.of(
        // The Firebase Installation ID; FCM deprecated the registration token.
        "fid", message.to().value(),
        "notification", Map.of("title", message.title(), "body", message.body()),
        "data", message.data(),
        // Delivered at once, also to a phone that saves battery. The collapse key makes a push
        // sent twice, after an attempt that never reported back, replace the first on the phone.
        "android", Map.of("priority", "HIGH", "collapse_key", message.collapseKey()),
        "apns",
            Map.of(
                "headers",
                Map.of("apns-priority", "10", "apns-collapse-id", message.collapseKey())));
  }

  /**
   * FCM answers 404 UNREGISTERED for an app instance that was uninstalled or unregistered, and 400
   * for a target that was never valid; anything else may pass, so it is retried.
   */
  private PushResult refused(RestClientResponseException e) {
    String answer = e.getResponseBodyAsString();
    int status = e.getStatusCode().value();
    if ((status == 404 && answer.contains("UNREGISTERED"))
        || (status == 400
            && (answer.contains("registration token") || answer.contains("Installation ID")))) {
      return PushResult.TOKEN_INVALID;
    }
    if (status == 401) {
      forgetAccessToken();
    }
    log.warn("FCM refused a push with HTTP {}", status);
    return PushResult.UNAVAILABLE;
  }

  /** A cached OAuth access token for FCM, or a new one from Google's token endpoint. */
  private synchronized String accessToken() throws JOSEException {
    Instant now = clock.instant();
    if (accessToken != null && now.isBefore(accessTokenExpiresAt.minus(RENEW_BEFORE))) {
      return accessToken;
    }
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
    form.add("assertion", assertion(now));
    String answer =
        http.post()
            .uri(account.tokenUri())
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(String.class);
    try {
      JsonNode token = json.readTree(answer == null ? "" : answer);
      accessToken = token.required("access_token").asString();
      accessTokenExpiresAt = now.plusSeconds(token.path("expires_in").asLong(3600));
    } catch (JacksonException e) {
      throw new RestClientException("Google's token endpoint answered no access token", e);
    }
    return accessToken;
  }

  private synchronized void forgetAccessToken() {
    accessToken = null;
  }

  /** The service account's signed request for an access token (OAuth 2.0 JWT bearer grant). */
  private String assertion(Instant now) throws JOSEException {
    JWTClaimsSet claims =
        new JWTClaimsSet.Builder()
            .issuer(account.clientEmail())
            .audience(account.tokenUri().toString())
            .claim("scope", SCOPE)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(Duration.ofHours(1))))
            .build();
    SignedJWT jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT)
                .keyID(account.privateKeyId())
                .build(),
            claims);
    jwt.sign(new RSASSASigner(account.privateKey()));
    return jwt.serialize();
  }

  /** The fields of a Google service account key file that FCM needs. */
  record ServiceAccount(
      String projectId,
      String clientEmail,
      String privateKeyId,
      PrivateKey privateKey,
      URI tokenUri) {

    /**
     * @throws IllegalStateException when {@code file} is not a service account key, so a wrong
     *     secret stops the service at startup
     */
    static ServiceAccount parse(String file, ObjectMapper json) {
      try {
        JsonNode key = json.readTree(file);
        String pem =
            key.required("private_key")
                .asString()
                .replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        PrivateKey privateKey =
            KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
        return new ServiceAccount(
            key.required("project_id").asString(),
            key.required("client_email").asString(),
            key.path("private_key_id").asString(null),
            privateKey,
            URI.create(key.required("token_uri").asString()));
      } catch (JacksonException | GeneralSecurityException | IllegalArgumentException e) {
        throw new IllegalStateException("The FCM service account is not a valid key file", e);
      }
    }
  }
}
