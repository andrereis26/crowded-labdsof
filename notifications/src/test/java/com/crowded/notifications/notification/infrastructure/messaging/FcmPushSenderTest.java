package com.crowded.notifications.notification.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.notifications.TestFcm;
import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.PushMessage;
import com.crowded.notifications.notification.domain.model.PushResult;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class FcmPushSenderTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final TestFcm fcm = TestFcm.start();
  private final FcmPushSender sender =
      new FcmPushSender(fcm.serviceAccount(), fcm.url(), JSON, Clock.fixed(NOW, ZoneOffset.UTC));
  private final PushMessage message =
      new PushMessage(
          new DeviceToken("device-token"),
          "n-1",
          "Cancelado",
          "A organização cancelou o evento.",
          Map.of("id", "n-1", "eventId", "e-1", "type", "OFFICIAL_CHANGE"));

  @AfterEach
  void stop() {
    fcm.close();
  }

  @Test
  void sendsTheNotificationWithItsDataAtHighPriority() {
    assertThat(sender.send(message)).isEqualTo(PushResult.SENT);

    JsonNode push = fcm.pushes().get(0);
    assertThat(push.path("fid").asString()).isEqualTo("device-token");
    assertThat(push.has("token")).isFalse();
    assertThat(push.path("notification").path("title").asString()).isEqualTo("Cancelado");
    assertThat(push.path("notification").path("body").asString())
        .isEqualTo("A organização cancelou o evento.");
    assertThat(push.path("data").path("eventId").asString()).isEqualTo("e-1");
    assertThat(push.path("data").path("type").asString()).isEqualTo("OFFICIAL_CHANGE");
    assertThat(push.path("android").path("priority").asString()).isEqualTo("HIGH");
    assertThat(push.path("apns").path("headers").path("apns-priority").asString()).isEqualTo("10");
    assertThat(push.path("android").path("collapse_key").asString()).isEqualTo("n-1");
    assertThat(push.path("apns").path("headers").path("apns-collapse-id").asString())
        .isEqualTo("n-1");
  }

  @Test
  void signsInAsTheServiceAccountOnceForManyPushes() throws Exception {
    sender.send(message);
    sender.send(message);

    assertThat(fcm.assertions()).hasSize(1);
    SignedJWT assertion = SignedJWT.parse(fcm.assertions().get(0));
    assertThat(assertion.verify(new RSASSAVerifier(fcm.publicKey()))).isTrue();
    assertThat(assertion.getHeader().getKeyID()).isEqualTo("test-key");
    assertThat(assertion.getJWTClaimsSet().getIssuer())
        .isEqualTo("push@crowded-test.iam.gserviceaccount.com");
    assertThat(assertion.getJWTClaimsSet().getAudience()).containsExactly(fcm.url() + "/token");
    assertThat(assertion.getJWTClaimsSet().getStringClaim("scope")).isEqualTo(FcmPushSender.SCOPE);
    assertThat(assertion.getJWTClaimsSet().getIssueTime().toInstant()).isEqualTo(NOW);
  }

  @Test
  void anUnregisteredTokenIsInvalid() {
    fcm.answerNext(
        404,
        "{\"error\":{\"code\":404,\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}");

    assertThat(sender.send(message)).isEqualTo(PushResult.TOKEN_INVALID);
  }

  @Test
  void aTokenThatWasNeverValidIsInvalid() {
    fcm.answerNext(
        400,
        "{\"error\":{\"code\":400,\"message\":\"The registration token is not a valid FCM"
            + " registration token\",\"status\":\"INVALID_ARGUMENT\"}}");

    assertThat(sender.send(message)).isEqualTo(PushResult.TOKEN_INVALID);
  }

  @Test
  void anyOtherRefusalIsRetriedLater() {
    fcm.answerNext(503, "{\"error\":{\"status\":\"UNAVAILABLE\"}}");
    fcm.answerNext(404, "{\"error\":{\"status\":\"NOT_FOUND\"}}");
    fcm.answerNext(429, "{}");

    assertThat(sender.send(message)).isEqualTo(PushResult.UNAVAILABLE);
    assertThat(sender.send(message)).isEqualTo(PushResult.UNAVAILABLE);
    assertThat(sender.send(message)).isEqualTo(PushResult.UNAVAILABLE);
    assertThat(sender.send(message)).isEqualTo(PushResult.SENT);
  }

  @Test
  void aRefusedAccessTokenIsRenewed() {
    sender.send(message);
    fcm.answerNext(401, "{}");

    assertThat(sender.send(message)).isEqualTo(PushResult.UNAVAILABLE);
    assertThat(sender.send(message)).isEqualTo(PushResult.SENT);
    assertThat(fcm.assertions()).hasSize(2);
  }

  @Test
  void anUnreachableProviderIsUnavailable() {
    fcm.close();

    assertThat(sender.send(message)).isEqualTo(PushResult.UNAVAILABLE);
  }

  @Test
  void withoutAServiceAccountPushIsOff() {
    FcmPushSender off = new FcmPushSender("", fcm.url(), JSON, Clock.fixed(NOW, ZoneOffset.UTC));

    assertThat(off.send(message)).isEqualTo(PushResult.UNAVAILABLE);
    assertThat(fcm.pushes()).isEmpty();
  }

  @Test
  void aServiceAccountThatIsNotAKeyFileStopsTheService() {
    URI url = fcm.url();
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    assertThatThrownBy(() -> new FcmPushSender("{\"project_id\":\"x\"}", url, JSON, clock))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new FcmPushSender("not json", url, JSON, clock))
        .isInstanceOf(IllegalStateException.class);
  }
}
